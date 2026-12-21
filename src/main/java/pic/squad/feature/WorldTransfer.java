package pic.squad.feature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.util.ProblemReporter;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;

import pic.squad.SurvivalSquad;

/**
 * Moving to a new world:
 *   old world: /bag save  → your inventory, armor, offhand, ender chest and levels go into a bag file and leave you
 *   new world: /bag load  → everything comes back to you, the bag is used up
 *
 * Bags live in the game folder (survivalsquad_bags), not inside a world, so every world
 * opened from the same game folder / server folder can read them.
 */
public final class WorldTransfer {
	private static final Path BAGS = FabricLoader.getInstance().getGameDir().resolve("survivalsquad_bags");

	private WorldTransfer() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("bag")
						.then(Commands.literal("save").executes(ctx -> run(ctx.getSource(), true)))
						.then(Commands.literal("load").executes(ctx -> run(ctx.getSource(), false)))
						.executes(ctx -> {
							ctx.getSource().sendSuccess(() -> Component.translatable("message.survivalsquad.bag.help"), false);
							return 1;
						})));
	}

	private static int run(CommandSourceStack source, boolean save) {
		if (!SurvivalSquad.CONFIG.worldTransfer) {
			source.sendFailure(Component.translatable("message.survivalsquad.disabled"));
			return 0;
		}
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Players only"));
			return 0;
		}
		try {
			return save ? save(player) : load(player);
		} catch (IOException e) {
			SurvivalSquad.LOGGER.error("Bag {} failed for {}", save ? "save" : "load", player.getGameProfile().name(), e);
			player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.error").withStyle(ChatFormatting.RED));
			return 0;
		}
	}

	private static Path bagFile(ServerPlayer player) {
		return BAGS.resolve(player.getUUID() + ".dat");
	}

	private static int save(ServerPlayer player) throws IOException {
		Path file = bagFile(player);
		if (Files.exists(file)) {
			player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.exists").withStyle(ChatFormatting.RED));
			return 0;
		}

		Inventory inventory = player.getInventory();
		PlayerEnderChestContainer ender = player.getEnderChestInventory();

		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
		output.putString("owner", player.getGameProfile().name());
		output.putLong("saved_at", System.currentTimeMillis());
		output.putInt("levels", player.experienceLevel);
		output.putFloat("progress", player.experienceProgress);

		var invList = output.list("inventory", ItemStackWithSlot.CODEC);
		int itemCount = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty()) {
				invList.add(new ItemStackWithSlot(i, stack.copy()));
				itemCount++;
			}
		}
		var enderList = output.list("ender", ItemStackWithSlot.CODEC);
		for (int i = 0; i < ender.getContainerSize(); i++) {
			ItemStack stack = ender.getItem(i);
			if (!stack.isEmpty()) {
				enderList.add(new ItemStackWithSlot(i, stack.copy()));
				itemCount++;
			}
		}

		if (itemCount == 0 && player.experienceLevel == 0) {
			player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.nothing").withStyle(ChatFormatting.YELLOW));
			return 0;
		}

		CompoundTag tag = output.buildResult();
		Files.createDirectories(BAGS);
		// Write to a temp file first, so a crash never leaves a half-written bag.
		Path temp = BAGS.resolve(player.getUUID() + ".tmp");
		NbtIo.writeCompressed(tag, temp);
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

		// Only empty the player once the bag is safely on disk.
		inventory.clearContent();
		ender.clearContent();
		int levels = player.experienceLevel;
		player.experienceLevel = 0;
		player.experienceProgress = 0.0F;
		player.totalExperience = 0;
		player.giveExperiencePoints(0); // sends the XP bar update
		player.inventoryMenu.broadcastChanges();

		player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.saved", itemCount, levels).withStyle(ChatFormatting.GREEN));
		return 1;
	}

	private static int load(ServerPlayer player) throws IOException {
		Path file = bagFile(player);
		if (!Files.exists(file)) {
			player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.none").withStyle(ChatFormatting.RED));
			return 0;
		}

		// Move the bag out first: if anything below fails, it can't be loaded twice,
		// and a copy stays in survivalsquad_bags/used as a backup.
		Path used = BAGS.resolve("used");
		Files.createDirectories(used);
		Path backup = used.resolve(player.getUUID() + "-" + System.currentTimeMillis() + ".dat");
		Files.move(file, backup, StandardCopyOption.ATOMIC_MOVE);

		CompoundTag tag = NbtIo.readCompressed(backup, NbtAccounter.unlimitedHeap());
		ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, player.level().registryAccess(), tag);

		Inventory inventory = player.getInventory();
		PlayerEnderChestContainer ender = player.getEnderChestInventory();
		int itemCount = 0;

		for (ItemStackWithSlot entry : input.listOrEmpty("inventory", ItemStackWithSlot.CODEC)) {
			ItemStack stack = entry.stack();
			if (stack.isEmpty()) {
				continue;
			}
			itemCount++;
			int slot = entry.slot();
			if (slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) {
				inventory.setItem(slot, stack);
			} else {
				inventory.placeItemBackInInventory(stack); // drops at your feet if full
			}
		}

		for (ItemStackWithSlot entry : input.listOrEmpty("ender", ItemStackWithSlot.CODEC)) {
			ItemStack stack = entry.stack();
			if (stack.isEmpty()) {
				continue;
			}
			itemCount++;
			int slot = entry.slot();
			if (slot >= 0 && slot < ender.getContainerSize() && ender.getItem(slot).isEmpty()) {
				ender.setItem(slot, stack);
			} else {
				ItemStack rest = ender.addItem(stack);
				if (!rest.isEmpty()) {
					inventory.placeItemBackInInventory(rest);
				}
			}
		}

		int levels = input.getIntOr("levels", 0);
		if (levels > 0) {
			player.giveExperienceLevels(levels);
		}
		player.inventoryMenu.broadcastChanges();

		player.sendSystemMessage(Component.translatable("message.survivalsquad.bag.loaded", itemCount, levels).withStyle(ChatFormatting.GREEN));
		return 1;
	}
}
