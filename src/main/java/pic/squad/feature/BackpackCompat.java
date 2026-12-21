package pic.squad.feature;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import net.fabricmc.loader.api.FabricLoader;

import pic.squad.WorldBag;

/**
 * Packed Up backpacks keep their contents in files inside the world folder; the backpack item
 * only holds a number (packedup inventory id). So a bag carries those contents itself, and in
 * the new world gives each backpack a fresh inventory with the same items.
 *
 * Packed Up is reached by reflection, so World Bag works with or without it installed.
 */
public final class BackpackCompat {
	private static boolean ready;
	private static DataComponentType<Integer> inventoryId;
	private static Class<?> backpackItemClass;
	private static Field typeField;
	private static Method getInventory;
	private static Method createInventoryIndex;
	private static Method getStacks;
	private static Method setStackInSlot;
	private static Method markDirty;

	static {
		if (FabricLoader.getInstance().isModLoaded("packedup")) {
			try {
				backpackItemClass = Class.forName("com.supermartijn642.packedup.BackpackItem");
				Class<?> manager = Class.forName("com.supermartijn642.packedup.storage.BackpackStorageManager");
				Class<?> inventory = Class.forName("com.supermartijn642.packedup.storage.BackpackInventory");
				Class<?> type = Class.forName("com.supermartijn642.packedup.BackpackType");
				@SuppressWarnings("unchecked")
				DataComponentType<Integer> id = (DataComponentType<Integer>) backpackItemClass.getField("INVENTORY_ID").get(null);
				inventoryId = id;
				typeField = backpackItemClass.getField("type");
				getInventory = manager.getMethod("getInventory", int.class);
				createInventoryIndex = manager.getMethod("createInventoryIndex", type);
				getStacks = inventory.getMethod("getStacks");
				setStackInSlot = inventory.getMethod("setStackInSlot", int.class, ItemStack.class);
				markDirty = inventory.getMethod("markDirty");
				ready = true;
				WorldBag.LOGGER.info("Packed Up found: backpack contents will travel in bags");
			} catch (Throwable t) {
				WorldBag.LOGGER.error("Packed Up found but could not hook into it; backpacks will arrive empty", t);
			}
		}
	}

	private BackpackCompat() {
	}

	public static boolean active() {
		return ready;
	}

	// ------------------------------------------------------------------ save

	/**
	 * Finds every backpack in these stacks (also inside shulker boxes and inside other backpacks)
	 * and copies its contents into {@code out}: old inventory id → slots.
	 */
	public static void collect(Iterable<ItemStack> stacks, Map<Integer, List<ItemStack>> out) {
		if (!ready) {
			return;
		}
		for (ItemStack stack : stacks) {
			collectOne(stack, out, 0);
		}
	}

	private static void collectOne(ItemStack stack, Map<Integer, List<ItemStack>> out, int depth) {
		if (stack.isEmpty() || depth > 16) {
			return;
		}
		Integer id = stack.get(inventoryId);
		if (id != null && !out.containsKey(id)) {
			try {
				Object inv = getInventory.invoke(null, id.intValue());
				List<ItemStack> copy = new ArrayList<>();
				if (inv != null) {
					@SuppressWarnings("unchecked")
					List<ItemStack> live = (List<ItemStack>) getStacks.invoke(inv);
					for (ItemStack s : live) {
						copy.add(s.copy());
					}
				}
				out.put(id, copy);
				for (ItemStack inner : copy) {
					collectOne(inner, out, depth + 1);
				}
			} catch (Throwable t) {
				WorldBag.LOGGER.error("Could not read backpack {}", id, t);
			}
		}
		ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
		if (contents != null) {
			contents.nonEmptyItemCopyStream().forEach(inner -> collectOne(inner, out, depth + 1));
		}
	}

	// ------------------------------------------------------------------ load

	/** Restores saved backpacks in the new world and points every backpack item at its new inventory. */
	public static final class Restorer {
		private final Map<Integer, List<ItemStack>> saved;
		private final Map<Integer, Integer> newIds = new HashMap<>();

		public Restorer(Map<Integer, List<ItemStack>> saved) {
			this.saved = saved;
		}

		/** Returns the stack with every backpack in it (also nested) pointing at a new-world inventory. */
		public ItemStack fix(ItemStack stack) {
			return this.fix(stack, 0);
		}

		private ItemStack fix(ItemStack stack, int depth) {
			if (stack.isEmpty() || depth > 16) {
				return stack;
			}
			if (ready) {
				Integer oldId = stack.get(inventoryId);
				if (oldId != null) {
					Integer newId = this.restore(stack, oldId, depth);
					if (newId != null) {
						stack.set(inventoryId, newId);
					} else {
						// No saved contents: never point at some other inventory of the new world.
						stack.remove(inventoryId);
					}
				}
			}
			ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
			if (contents != null && contents != ItemContainerContents.EMPTY) {
				List<ItemStack> items = new ArrayList<>();
				contents.allItemsCopyStream().forEach(inner -> items.add(this.fix(inner, depth + 1)));
				stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
			}
			return stack;
		}

		private Integer restore(ItemStack backpack, int oldId, int depth) {
			Integer done = this.newIds.get(oldId);
			if (done != null) {
				return done;
			}
			List<ItemStack> items = this.saved.get(oldId);
			if (items == null || !backpackItemClass.isInstance(backpack.getItem())) {
				return null;
			}
			try {
				Object type = typeField.get(backpack.getItem());
				int newId = (Integer) createInventoryIndex.invoke(null, type);
				this.newIds.put(oldId, newId);
				Object inv = getInventory.invoke(null, newId);
				@SuppressWarnings("unchecked")
				int size = ((List<ItemStack>) getStacks.invoke(inv)).size();
				for (int i = 0; i < items.size(); i++) {
					ItemStack inner = this.fix(items.get(i).copy(), depth + 1);
					if (inner.isEmpty()) {
						continue;
					}
					if (i < size) {
						setStackInSlot.invoke(inv, i, inner);
					} else {
						this.overflow.add(inner);
					}
				}
				markDirty.invoke(inv);
				return newId;
			} catch (Throwable t) {
				WorldBag.LOGGER.error("Could not restore backpack {}", oldId, t);
				return null;
			}
		}

		/** Items that didn't fit a backpack (its size changed in the config); given to the player. */
		public final List<ItemStack> overflow = new ArrayList<>();

		public int restoredCount() {
			return this.newIds.size();
		}
	}
}
