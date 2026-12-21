package pic.squad.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;

import pic.squad.SurvivalSquad;

/** Creepers still explode and hurt, but don't break blocks. */
@Mixin(Creeper.class)
public abstract class CreeperMixin {
	@ModifyArg(
			method = "explodeCreeper",
			at = @At(
					value = "INVOKE",
					target = "explode(Lnet/minecraft/world/entity/Entity;DDDFLnet/minecraft/world/level/Level$ExplosionInteraction;)V"
			),
			index = 5
	)
	private Level.ExplosionInteraction survivalsquad$noBlockDamage(Level.ExplosionInteraction original) {
		return SurvivalSquad.CONFIG.creeperSafeBuilds ? Level.ExplosionInteraction.NONE : original;
	}
}
