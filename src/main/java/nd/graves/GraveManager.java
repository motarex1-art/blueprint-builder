package nd.graves;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import nd.graves.block.GraveBlock;
import nd.graves.block.GraveBlockEntity;

public final class GraveManager {
	private static final int SEARCH_RADIUS = 5;

	private GraveManager() {
	}

	/**
	 * Called on death (keepInventory off). Moves the whole inventory and the
	 * player's levels minus {@link NDGraves#LEVELS_LOST} into a new grave.
	 *
	 * @return false if no spot was found; then nothing is touched and vanilla drops happen.
	 */
	public static boolean createGrave(ServerPlayer player, ServerLevel level) {
		Inventory inventory = player.getInventory();
		int keptLevels = Math.max(0, player.experienceLevel - NDGraves.LEVELS_LOST);

		boolean hasItems = false;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (!inventory.getItem(i).isEmpty()) {
				hasItems = true;
				break;
			}
		}

		if (!hasItems && keptLevels == 0) {
			// Nothing worth a grave: just take the levels (no XP orbs drop).
			clearExperience(player);
			return true;
		}

		BlockPos pos = findGravePos(level, player.blockPosition());
		if (pos == null) {
			return false;
		}

		NonNullList<ItemStack> items = NonNullList.withSize(GraveBlockEntity.SIZE, ItemStack.EMPTY);
		int slots = Math.min(inventory.getContainerSize(), GraveBlockEntity.SIZE);
		for (int i = 0; i < slots; i++) {
			items.set(i, inventory.removeItemNoUpdate(i));
		}

		Direction front = player.getDirection().getOpposite();
		BlockState state = NDGraves.GRAVE.defaultBlockState().setValue(GraveBlock.FACING, front);
		level.setBlock(pos, state, Block.UPDATE_ALL);

		if (level.getBlockEntity(pos) instanceof GraveBlockEntity grave) {
			grave.fill(
					items,
					player.getUUID(),
					player.getGameProfile().name(),
					ResolvableProfile.createResolved(player.getGameProfile()),
					System.currentTimeMillis(),
					keptLevels
			);
		} else {
			// Should never happen; put everything back so vanilla drops it.
			for (int i = 0; i < slots; i++) {
				inventory.setItem(i, items.get(i));
			}
			return false;
		}

		clearExperience(player);

		player.sendSystemMessage(Component.translatable(
				"message.ndgraves.grave_location",
				pos.getX(), pos.getY(), pos.getZ()
		).withStyle(ChatFormatting.GOLD));
		return true;
	}

	/** Right click on a grave. */
	public static void onGraveClicked(ServerPlayer player, GraveBlockEntity grave) {
		UUID owner = grave.getOwnerId();
		boolean isOwner = owner != null && owner.equals(player.getUUID());

		if (!isOwner && !player.isCreative()) {
			player.sendSystemMessage(Component.translatable(
					"message.ndgraves.died_on",
					grave.getOwnerName(),
					formatDate(grave.getDeathTime())
			));
			return;
		}

		Inventory inventory = player.getInventory();
		NonNullList<ItemStack> items = grave.getItems();
		for (int i = 0; i < items.size(); i++) {
			ItemStack stack = items.get(i);
			if (stack.isEmpty()) {
				continue;
			}
			// Same slot if it is free (armor goes back on), otherwise anywhere; drops if full.
			if (i < inventory.getContainerSize() && inventory.getItem(i).isEmpty()) {
				inventory.setItem(i, stack);
			} else {
				inventory.placeItemBackInInventory(stack);
			}
		}

		int levels = grave.getXpLevels();
		if (levels > 0) {
			player.giveExperienceLevels(levels);
		}

		grave.clearContents();
		BlockPos pos = grave.getBlockPos();
		ServerLevel level = player.level();
		level.removeBlock(pos, false);
		level.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);

		player.sendSystemMessage(Component.translatable("message.ndgraves.recovered", levels)
				.withStyle(ChatFormatting.GREEN));
	}

	private static void clearExperience(ServerPlayer player) {
		player.experienceLevel = 0;
		player.experienceProgress = 0.0F;
		player.totalExperience = 0;
	}

	private static @Nullable BlockPos findGravePos(ServerLevel level, BlockPos deathPos) {
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		BlockPos start = new BlockPos(deathPos.getX(), Math.clamp(deathPos.getY(), minY, maxY), deathPos.getZ());

		if (canPlace(level, start)) {
			return start;
		}

		// Look for the nearest free spot, closest first; prefer going up over down.
		for (int r = 1; r <= SEARCH_RADIUS; r++) {
			for (int dy = 0; dy <= r; dy++) {
				for (int sign : new int[] {1, -1}) {
					if (dy == 0 && sign == -1) {
						continue;
					}
					for (int dx = -r; dx <= r; dx++) {
						for (int dz = -r; dz <= r; dz++) {
							if (Math.max(Math.abs(dx), Math.max(dy, Math.abs(dz))) != r) {
								continue;
							}
							BlockPos pos = start.offset(dx, dy * sign, dz);
							if (canPlace(level, pos)) {
								return pos;
							}
						}
					}
				}
			}
		}
		return null;
	}

	private static boolean canPlace(ServerLevel level, BlockPos pos) {
		if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		return state.canBeReplaced() && level.getBlockEntity(pos) == null;
	}

	private static String formatDate(long millis) {
		return new SimpleDateFormat("yyyy/MM/dd HH:mm:ss").format(new Date(millis));
	}
}
