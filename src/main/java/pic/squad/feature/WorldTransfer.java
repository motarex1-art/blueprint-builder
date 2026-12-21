package pic.squad.feature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.brigadier.arguments.IntegerArgumentType;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;

import pic.squad.WorldBag;

/**
 * Moving to a new world:
 *   /bag mark       look at a chest (barrel, shulker box...) and mark it; /bag unmark, /bag list, /bag clear
 *   /bag save       inventory, armor, offhand, ender chest and levels go into your bag
 *   /bag save all   the same + everything inside the chests you marked
 *   /bag load       in the new world: everything comes back; saved chests are placed around you
 *
 * Bags live in the game folder (worldbag_bags), not inside a world, so any world opened
 * from the same game folder / server folder can read them.
 */
public final class WorldTransfer {
	private static final Path BAGS = FabricLoader.getInstance().getGameDir().resolve("worldbag_bags");
	private static final int CHEST_SIZE = 27;
	private static final double REACH = 6.0;

	private WorldTransfer() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("bag")
						.executes(ctx -> help(ctx.getSource()))
						.then(Commands.literal("save")
								.executes(ctx -> run(ctx.getSource(), Action.SAVE))
								.then(Commands.literal("all").executes(ctx -> run(ctx.getSource(), Action.SAVE_ALL))))
						.then(Commands.literal("load").executes(ctx -> run(ctx.getSource(), Action.LOAD)))
						.then(Commands.literal("mark").executes(ctx -> run(ctx.getSource(), Action.MARK)))
						.then(Commands.literal("markarea")
								.executes(ctx -> markArea(ctx.getSource(), 8))
								.then(Commands.argument("radius", IntegerArgumentType.integer(1, 32))
										.executes(ctx -> markArea(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius")))))
						.then(Commands.literal("unmark").executes(ctx -> run(ctx.getSource(), Action.UNMARK)))
						.then(Commands.literal("list").executes(ctx -> run(ctx.getSource(), Action.LIST)))
						.then(Commands.literal("clear").executes(ctx -> run(ctx.getSource(), Action.CLEAR)))));
	}

	private enum Action { SAVE, SAVE_ALL, LOAD, MARK, UNMARK, LIST, CLEAR }

	private static int help(CommandSourceStack source) {
		source.sendSuccess(() -> Component.translatable("message.worldbag.bag.help"), false);
		return 1;
	}

	private static int run(CommandSourceStack source, Action action) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Players only"));
			return 0;
		}
		try {
			return switch (action) {
				case SAVE -> save(player, false);
				case SAVE_ALL -> save(player, true);
				case LOAD -> load(player);
				case MARK -> mark(player, true);
				case UNMARK -> mark(player, false);
				case LIST -> list(player);
				case CLEAR -> {
					ChestMarks.get(player.level().getServer()).clear(player.getUUID());
					say(player, Component.translatable("message.worldbag.mark.cleared"), ChatFormatting.YELLOW);
					yield 1;
				}
			};
		} catch (IOException e) {
			WorldBag.LOGGER.error("Bag {} failed for {}", action, player.getGameProfile().name(), e);
			say(player, Component.translatable("message.worldbag.bag.error"), ChatFormatting.RED);
			return 0;
		}
	}

	private static void say(ServerPlayer player, Component text, ChatFormatting color) {
		player.sendSystemMessage(text.copy().withStyle(color));
	}

	// ---------------------------------------------------------------- marking

	private static int mark(ServerPlayer player, boolean add) {
		HitResult hit = player.pick(REACH, 1.0F, false);
		if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
			say(player, Component.translatable("message.worldbag.mark.look"), ChatFormatting.RED);
			return 0;
		}
		BlockPos pos = blockHit.getBlockPos();
		ServerLevel level = player.level();
		if (!(level.getBlockEntity(pos) instanceof Container)) {
			say(player, Component.translatable("message.worldbag.mark.not_container"), ChatFormatting.RED);
			return 0;
		}

		ChestMarks marks = ChestMarks.get(level.getServer());
		GlobalPos target = GlobalPos.of(level.dimension(), pos);
		GlobalPos other = otherHalf(level, pos);

		if (add) {
			// A double chest is marked once (either half counts).
			if (marks.of(player.getUUID()).contains(target)
					|| (other != null && marks.of(player.getUUID()).contains(other))) {
				say(player, Component.translatable("message.worldbag.mark.already"), ChatFormatting.YELLOW);
				return 0;
			}
			marks.add(player.getUUID(), target);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.0);
			say(player, Component.translatable("message.worldbag.mark.added",
					pos.getX(), pos.getY(), pos.getZ(), marks.of(player.getUUID()).size()), ChatFormatting.GREEN);
		} else {
			boolean removed = marks.remove(player.getUUID(), target);
			if (other != null) {
				removed |= marks.remove(player.getUUID(), other);
			}
			say(player, Component.translatable(removed ? "message.worldbag.mark.removed" : "message.worldbag.mark.not_marked"),
					removed ? ChatFormatting.YELLOW : ChatFormatting.RED);
		}
		return 1;
	}

	/** Marks every chest, barrel and shulker box within the radius around you (double chests count once). */
	private static int markArea(CommandSourceStack source, int radius) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Players only"));
			return 0;
		}
		ServerLevel level = player.level();
		ChestMarks marks = ChestMarks.get(level.getServer());
		Set<GlobalPos> mine = marks.of(player.getUUID());
		BlockPos center = player.blockPosition();
		int added = 0;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
			if (!(level.getBlockEntity(pos) instanceof Container)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			boolean storage = state.getBlock() instanceof ChestBlock
					|| state.is(Blocks.BARREL)
					|| state.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock;
			if (!storage) {
				continue; // skip furnaces, hoppers, etc.
			}
			GlobalPos target = GlobalPos.of(level.dimension(), pos.immutable());
			GlobalPos other = otherHalf(level, pos);
			if (mine.contains(target) || (other != null && mine.contains(other))) {
				continue;
			}
			marks.add(player.getUUID(), target);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.0);
			added++;
		}
		say(player, Component.translatable("message.worldbag.mark.area", added, radius, mine.size()),
				added > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
		return added;
	}

	private static int list(ServerPlayer player) {
		Set<GlobalPos> marked = ChestMarks.get(player.level().getServer()).of(player.getUUID());
		if (marked.isEmpty()) {
			say(player, Component.translatable("message.worldbag.mark.none"), ChatFormatting.YELLOW);
			return 0;
		}
		say(player, Component.translatable("message.worldbag.mark.list", marked.size()), ChatFormatting.GOLD);
		for (GlobalPos g : marked) {
			player.sendSystemMessage(Component.literal(" • " + g.pos().getX() + " " + g.pos().getY() + " " + g.pos().getZ()
					+ "  (" + g.dimension().identifier().getPath() + ")").withStyle(ChatFormatting.GRAY));
		}
		return 1;
	}

	/** The other half of a double chest, or null. */
	private static GlobalPos otherHalf(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			return GlobalPos.of(level.dimension(), pos.relative(ChestBlock.getConnectedDirection(state)));
		}
		return null;
	}

	// ---------------------------------------------------------------- save

	private static Path bagFile(ServerPlayer player) {
		return BAGS.resolve(player.getUUID() + ".dat");
	}

	private record Found(Container container, BlockEntity blockEntity) {
	}

	private static int save(ServerPlayer player, boolean withChests) throws IOException {
		Path file = bagFile(player);
		if (Files.exists(file)) {
			say(player, Component.translatable("message.worldbag.bag.exists"), ChatFormatting.RED);
			return 0;
		}

		Inventory inventory = player.getInventory();
		PlayerEnderChestContainer ender = player.getEnderChestInventory();

		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
		output.putString("owner", player.getGameProfile().name());
		output.putLong("saved_at", System.currentTimeMillis());
		output.putInt("levels", player.experienceLevel);

		int itemCount = writeItems(output.list("inventory", ItemStackWithSlot.CODEC), inventory);
		itemCount += writeItems(output.list("ender", ItemStackWithSlot.CODEC), ender);

		// Marked chests: both halves of double chests, each block once.
		List<Found> found = new ArrayList<>();
		int missing = 0;
		if (withChests) {
			Set<GlobalPos> targets = new LinkedHashSet<>();
			for (GlobalPos g : ChestMarks.get(player.level().getServer()).of(player.getUUID())) {
				targets.add(g);
				ServerLevel level = player.level().getServer().getLevel(g.dimension());
				if (level != null) {
					GlobalPos other = otherHalf(level, g.pos());
					if (other != null) {
						targets.add(other);
					}
				}
			}
			Set<Container> seen = new HashSet<>();
			ValueOutput.ValueOutputList chests = output.childrenList("chests");
			for (GlobalPos g : targets) {
				ServerLevel level = player.level().getServer().getLevel(g.dimension());
				BlockEntity be = level == null ? null : level.getBlockEntity(g.pos());
				if (!(be instanceof Container container)) {
					missing++;
					continue;
				}
				if (!seen.add(container) || container.isEmpty()) {
					continue;
				}
				ValueOutput chest = chests.addChild();
				chest.putInt("size", container.getContainerSize());
				itemCount += writeItems(chest.list("items", ItemStackWithSlot.CODEC), container);
				found.add(new Found(container, be));
			}
		}

		// Packed Up backpacks: their contents live in the old world's files, so copy them into the bag.
		Map<Integer, List<ItemStack>> backpacks = new HashMap<>();
		BackpackCompat.collect(stacksOf(inventory), backpacks);
		BackpackCompat.collect(stacksOf(ender), backpacks);
		for (Found f : found) {
			BackpackCompat.collect(stacksOf(f.container()), backpacks);
		}
		ValueOutput.ValueOutputList backpackList = output.childrenList("backpacks");
		for (Map.Entry<Integer, List<ItemStack>> e : backpacks.entrySet()) {
			ValueOutput bp = backpackList.addChild();
			bp.putInt("id", e.getKey());
			var items = bp.list("items", ItemStackWithSlot.CODEC);
			List<ItemStack> list = e.getValue();
			for (int i = 0; i < list.size(); i++) {
				if (!list.get(i).isEmpty()) {
					items.add(new ItemStackWithSlot(i, list.get(i)));
				}
			}
		}

		if (itemCount == 0 && player.experienceLevel == 0) {
			say(player, Component.translatable("message.worldbag.bag.nothing"), ChatFormatting.YELLOW);
			return 0;
		}

		CompoundTag tag = output.buildResult();
		Files.createDirectories(BAGS);
		// Write to a temp file first, so a crash never leaves a half-written bag.
		Path temp = BAGS.resolve(player.getUUID() + ".tmp");
		NbtIo.writeCompressed(tag, temp);
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

		// Only empty things once the bag is safely on disk.
		inventory.clearContent();
		ender.clearContent();
		for (Found f : found) {
			f.container().clearContent();
			f.blockEntity().setChanged();
		}
		if (withChests) {
			ChestMarks.get(player.level().getServer()).clear(player.getUUID());
		}
		int levels = player.experienceLevel;
		player.experienceLevel = 0;
		player.experienceProgress = 0.0F;
		player.totalExperience = 0;
		player.giveExperiencePoints(0); // sends the XP bar update
		player.inventoryMenu.broadcastChanges();

		say(player, Component.translatable("message.worldbag.bag.saved", itemCount, found.size(), levels), ChatFormatting.GREEN);
		if (missing > 0) {
			say(player, Component.translatable("message.worldbag.bag.missing", missing), ChatFormatting.YELLOW);
		}
		return 1;
	}

	private static List<ItemStack> stacksOf(Container container) {
		List<ItemStack> list = new ArrayList<>();
		for (int i = 0; i < container.getContainerSize(); i++) {
			list.add(container.getItem(i));
		}
		return list;
	}

	private static int writeItems(ValueOutput.TypedOutputList<ItemStackWithSlot> list, Container container) {
		int count = 0;
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (!stack.isEmpty()) {
				list.add(new ItemStackWithSlot(i, stack.copy()));
				count++;
			}
		}
		return count;
	}

	// ---------------------------------------------------------------- load

	private static int load(ServerPlayer player) throws IOException {
		Path file = bagFile(player);
		if (!Files.exists(file)) {
			say(player, Component.translatable("message.worldbag.bag.none"), ChatFormatting.RED);
			return 0;
		}

		// Move the bag out first: it can't be loaded twice, and a copy stays in worldbag_bags/used as a backup.
		Path used = BAGS.resolve("used");
		Files.createDirectories(used);
		Path backup = used.resolve(player.getUUID() + "-" + System.currentTimeMillis() + ".dat");
		Files.move(file, backup, StandardCopyOption.ATOMIC_MOVE);

		CompoundTag tag = NbtIo.readCompressed(backup, NbtAccounter.unlimitedHeap());
		ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, player.level().registryAccess(), tag);

		Inventory inventory = player.getInventory();
		PlayerEnderChestContainer ender = player.getEnderChestInventory();
		int itemCount = 0;

		// Backpack contents carried from the old world (Packed Up).
		Map<Integer, List<ItemStack>> savedBackpacks = new HashMap<>();
		for (ValueInput bp : input.childrenListOrEmpty("backpacks")) {
			List<ItemStack> slots = new ArrayList<>();
			for (ItemStackWithSlot entry : bp.listOrEmpty("items", ItemStackWithSlot.CODEC)) {
				int slot = Math.max(0, Math.min(entry.slot(), 1023));
				while (slots.size() <= slot) {
					slots.add(ItemStack.EMPTY);
				}
				slots.set(slot, entry.stack());
			}
			savedBackpacks.put(bp.getIntOr("id", -1), slots);
		}
		BackpackCompat.Restorer backpacks = new BackpackCompat.Restorer(savedBackpacks);

		for (ItemStackWithSlot entry : input.listOrEmpty("inventory", ItemStackWithSlot.CODEC)) {
			ItemStack stack = backpacks.fix(entry.stack());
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
			ItemStack stack = backpacks.fix(entry.stack());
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

		// Saved chests: big containers (double chests) are split into chests of 27.
		ChestPlacer placer = new ChestPlacer(player);
		for (ValueInput chest : input.childrenListOrEmpty("chests")) {
			List<List<ItemStackWithSlot>> parts = new ArrayList<>();
			for (ItemStackWithSlot entry : chest.listOrEmpty("items", ItemStackWithSlot.CODEC)) {
				if (entry.stack().isEmpty()) {
					continue;
				}
				itemCount++;
				int part = Math.max(0, entry.slot()) / CHEST_SIZE;
				while (parts.size() <= part) {
					parts.add(new ArrayList<>());
				}
				parts.get(part).add(new ItemStackWithSlot(Math.max(0, entry.slot()) % CHEST_SIZE, backpacks.fix(entry.stack())));
			}
			for (List<ItemStackWithSlot> part : parts) {
				if (!part.isEmpty()) {
					placer.place(part);
				}
			}
		}

		for (ItemStack extra : backpacks.overflow) {
			inventory.placeItemBackInInventory(extra);
		}

		int levels = input.getIntOr("levels", 0);
		if (levels > 0) {
			player.giveExperienceLevels(levels);
		}
		player.inventoryMenu.broadcastChanges();
		if (backpacks.restoredCount() > 0) {
			say(player, Component.translatable("message.worldbag.bag.backpacks", backpacks.restoredCount()), ChatFormatting.GREEN);
		}

		say(player, Component.translatable("message.worldbag.bag.loaded", itemCount, placer.placed, levels), ChatFormatting.GREEN);
		if (placer.dropped > 0) {
			say(player, Component.translatable("message.worldbag.bag.no_space", placer.dropped), ChatFormatting.YELLOW);
		}
		return 1;
	}

	/** Places loaded chests in free spots around the player, one block apart so they never join. */
	private static final class ChestPlacer {
		private static final int RADIUS = 10;

		private final ServerPlayer player;
		private final ServerLevel level;
		private final BlockPos center;
		private final Set<BlockPos> placedPositions = new HashSet<>();
		private final Direction facing;
		int placed;
		int dropped;

		ChestPlacer(ServerPlayer player) {
			this.player = player;
			this.level = player.level();
			this.center = player.blockPosition();
			this.facing = player.getDirection().getOpposite();
		}

		void place(List<ItemStackWithSlot> items) {
			BlockPos pos = this.findSpot();
			if (pos != null) {
				this.level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, this.facing), 3);
				if (this.level.getBlockEntity(pos) instanceof Container container) {
					for (ItemStackWithSlot entry : items) {
						container.setItem(entry.slot(), entry.stack());
					}
					container.setChanged();
					this.placedPositions.add(pos);
					this.placed++;
					return;
				}
			}
			// No room: hand the items over instead (they drop at your feet if your inventory is full).
			this.dropped++;
			for (ItemStackWithSlot entry : items) {
				this.player.getInventory().placeItemBackInInventory(entry.stack());
			}
		}

		private BlockPos findSpot() {
			for (int r = 2; r <= RADIUS; r++) {
				for (int dy = 0; dy <= 2; dy++) {
					for (int dx = -r; dx <= r; dx++) {
						for (int dz = -r; dz <= r; dz++) {
							if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
								continue;
							}
							BlockPos pos = this.center.offset(dx, dy, dz);
							if (this.isFree(pos)) {
								return pos;
							}
						}
					}
				}
			}
			return null;
		}

		private boolean isFree(BlockPos pos) {
			if (this.level.isOutsideBuildHeight(pos) || !this.level.getBlockState(pos).canBeReplaced()
					|| !this.level.getFluidState(pos).isEmpty()) {
				return false;
			}
			// Needs something to stand on, and no chest right next to it.
			if (this.level.getBlockState(pos.below()).canBeReplaced()) {
				return false;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = pos.relative(d);
				if (this.placedPositions.contains(n) || this.level.getBlockState(n).getBlock() instanceof ChestBlock) {
					return false;
				}
			}
			return true;
		}
	}
}
