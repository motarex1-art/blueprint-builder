package pic.squad.feature;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;

import pic.squad.SurvivalSquad;

/**
 * Sneak + mine an ore with the right tool = the whole connected vein breaks.
 * Every block goes through the normal break logic: Fortune/Silk Touch, tool
 * durability and hunger all apply, and the tool is never broken on purpose.
 */
public final class VeinMiner {
	private static final ThreadLocal<Boolean> MINING = ThreadLocal.withInitial(() -> false);

	private VeinMiner() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!SurvivalSquad.CONFIG.veinMiner
					|| MINING.get()
					|| !(player instanceof ServerPlayer serverPlayer)
					|| !serverPlayer.isShiftKeyDown()
					|| serverPlayer.isCreative()
					|| !state.is(ConventionalBlockTags.ORES)
					|| !serverPlayer.hasCorrectToolForDrops(state)) {
				return;
			}
			mineVein(serverPlayer, pos, state.getBlock());
		});
	}

	private static void mineVein(ServerPlayer player, BlockPos origin, Block ore) {
		ItemStack tool = player.getMainHandItem();
		Item toolItem = tool.getItem();
		int limit = SurvivalSquad.CONFIG.veinMinerMaxBlocks - 1; // the first block is already broken

		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		queue.add(origin);
		seen.add(origin);
		int mined = 0;

		MINING.set(true);
		try {
			while (!queue.isEmpty() && mined < limit) {
				BlockPos current = queue.poll();
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						for (int dz = -1; dz <= 1; dz++) {
							if (mined >= limit) {
								return;
							}
							BlockPos next = current.offset(dx, dy, dz);
							if (!seen.add(next)) {
								continue;
							}
							BlockState nextState = player.level().getBlockState(next);
							if (!nextState.is(ore)) {
								continue;
							}
							ItemStack held = player.getMainHandItem();
							// Stop if the tool changed or is about to break.
							if (held.isEmpty() || held.getItem() != toolItem) {
								return;
							}
							if (held.isDamageableItem() && held.getDamageValue() >= held.getMaxDamage() - 1) {
								return;
							}
							if (player.gameMode.destroyBlock(next)) {
								mined++;
								queue.add(next);
							}
						}
					}
				}
			}
		} finally {
			MINING.set(false);
		}
	}
}
