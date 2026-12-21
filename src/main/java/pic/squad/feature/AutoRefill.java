package pic.squad.feature;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import pic.squad.SurvivalSquad;

/**
 * When the stack in your hand runs out (last block placed, last food eaten,
 * tool broke), the same item is pulled in from your backpack slots.
 */
public final class AutoRefill {
	private static final int OFFHAND_SLOT = 40;

	private static final Map<UUID, Snapshot[]> LAST = new HashMap<>();

	private AutoRefill() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!SurvivalSquad.CONFIG.autoRefill) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.getPlayer().getUUID()));
	}

	private static void tick(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		Snapshot[] last = LAST.computeIfAbsent(player.getUUID(), id -> new Snapshot[2]);
		int[] slots = {inventory.getSelectedSlot(), OFFHAND_SLOT};

		boolean canRefill = !player.isCreative()
				&& !player.isSpectator()
				&& player.isAlive()
				&& player.containerMenu == player.inventoryMenu;

		for (int i = 0; i < 2; i++) {
			int slot = slots[i];
			ItemStack current = inventory.getItem(slot);
			Snapshot before = last[i];

			if (canRefill && before != null && before.slot == slot && current.isEmpty() && before.usedUp()) {
				int from = findSame(inventory, before.item);
				if (from >= 0) {
					inventory.setItem(slot, inventory.getItem(from));
					inventory.setItem(from, ItemStack.EMPTY);
					current = inventory.getItem(slot);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
							SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.3F, 1.4F);
				}
			}

			last[i] = current.isEmpty() ? null : new Snapshot(
					slot,
					current.getItem(),
					current.getCount(),
					current.isDamageableItem(),
					current.getDamageValue(),
					current.getMaxDamage()
			);
		}
	}

	/** Backpack slots only (9–35), so the hotbar layout is never shuffled. */
	private static int findSame(Inventory inventory, Item item) {
		for (int i = 9; i < 36; i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && stack.getItem() == item) {
				return i;
			}
		}
		return -1;
	}

	private record Snapshot(int slot, Item item, int count, boolean damageable, int damage, int maxDamage) {
		/** True if the stack ran out by use, not by being moved away whole. */
		boolean usedUp() {
			if (this.damageable) {
				return this.damage >= this.maxDamage - 3; // tool was about to break
			}
			return this.count <= 2;
		}
	}
}
