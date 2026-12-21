package pic.squad.feature;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

import pic.squad.SurvivalSquad;

/** /teamchest (or /tc): one big chest shared by everyone, opened from anywhere, saved with the world. */
public final class TeamChest {
	public static final int SIZE = 54;

	private TeamChest() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			for (String name : new String[] {"teamchest", "tc"}) {
				dispatcher.register(Commands.literal(name).executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					if (!SurvivalSquad.CONFIG.teamChest) {
						context.getSource().sendFailure(Component.translatable("message.survivalsquad.disabled"));
						return 0;
					}
					open(player);
					return 1;
				}));
			}
		});
	}

	public static void open(ServerPlayer player) {
		Data data = Data.get(player.level().getServer());
		player.openMenu(new SimpleMenuProvider(
				(id, inventory, p) -> ChestMenu.sixRows(id, inventory, data.container),
				Component.translatable("container.survivalsquad.team_chest")
		));
	}

	/** World-saved contents of the team chest. */
	public static class Data extends SavedData {
		private static final Codec<Data> CODEC = ItemStackWithSlot.CODEC.listOf().xmap(Data::new, Data::toList);

		private static final SavedDataType<Data> TYPE = new SavedDataType<>(
				SurvivalSquad.id("team_chest"),
				Data::new,
				CODEC,
				null
		);

		final SimpleContainer container = new SimpleContainer(SIZE) {
			@Override
			public void setChanged() {
				super.setChanged();
				Data.this.setDirty();
			}
		};

		public Data() {
		}

		private Data(List<ItemStackWithSlot> items) {
			for (ItemStackWithSlot item : items) {
				if (item.slot() >= 0 && item.slot() < SIZE) {
					this.container.getItems().set(item.slot(), item.stack());
				}
			}
		}

		private List<ItemStackWithSlot> toList() {
			List<ItemStackWithSlot> list = new ArrayList<>();
			for (int i = 0; i < SIZE; i++) {
				ItemStack stack = this.container.getItem(i);
				if (!stack.isEmpty()) {
					list.add(new ItemStackWithSlot(i, stack));
				}
			}
			return list;
		}

		public static Data get(MinecraftServer server) {
			return server.getDataStorage().computeIfAbsent(TYPE);
		}
	}
}
