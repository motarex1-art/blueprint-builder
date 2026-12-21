package pic.squad.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;

import pic.squad.SurvivalSquad;

/** Jumping on farmland no longer turns it into dirt (players and mobs). */
@Mixin(FarmlandBlock.class)
public abstract class FarmlandBlockMixin {
	@WrapOperation(
			method = "fallOn",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/level/block/FarmlandBlock;turnToDirt(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"
			)
	)
	private void survivalsquad$noTrample(@Nullable Entity entity, BlockState state, Level level, BlockPos pos, Operation<Void> original) {
		if (!SurvivalSquad.CONFIG.noFarmlandTrample) {
			original.call(entity, state, level, pos);
		}
	}
}
