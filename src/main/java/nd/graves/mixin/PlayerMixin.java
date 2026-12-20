package nd.graves.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import nd.graves.GraveManager;

/**
 * Vanilla calls inventory.dropAll() on death only when keepInventory is off
 * (and after Curse of Vanishing items are destroyed). We replace that drop
 * with a grave; if no grave can be placed, items drop normally.
 */
@Mixin(Player.class)
public abstract class PlayerMixin {
	@WrapOperation(
			method = "dropEquipment",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;dropAll()V")
	)
	private void ndgraves$storeInGrave(Inventory inventory, Operation<Void> original) {
		if ((Object) this instanceof ServerPlayer player) {
			ServerLevel level = player.level();
			GraveManager.createGrave(player, level);
		}
		// Anything the grave could not take (or everything, if no spot was found) drops like vanilla.
		original.call(inventory);
	}
}
