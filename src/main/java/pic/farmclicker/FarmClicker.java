package pic.farmclicker;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Farm Clicker: hits the mob under the crosshair every time the weapon's
 * attack cooldown is full. Made for XP / mob farms.
 */
public class FarmClicker implements ClientModInitializer {
	/** Stop before the held tool breaks. */
	private static final int MIN_DURABILITY = 10;

	private static KeyMapping toggleKey;
	private static boolean enabled = false;

	@Override
	public void onInitializeClient() {
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.farmclicker.toggle",
				InputConstants.KEY_R,
				KeyMapping.Category.MISC));

		ClientTickEvents.END_CLIENT_TICK.register(FarmClicker::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;

		while (toggleKey.consumeClick()) {
			if (player == null) {
				continue;
			}
			setEnabled(player, !enabled);
		}

		if (!enabled) {
			return;
		}
		if (player == null || mc.level == null || mc.gameMode == null) {
			enabled = false;
			return;
		}
		if (player.isDeadOrDying()) {
			enabled = false;
			return;
		}
		// Paused while any screen (inventory, chat, pause menu) is open.
		if (mc.gui.screen() != null) {
			return;
		}

		ItemStack held = player.getMainHandItem();
		if (held.isDamageableItem() && held.getMaxDamage() - held.getDamageValue() <= MIN_DURABILITY) {
			enabled = false;
			player.sendOverlayMessage(Component.translatable("message.farmclicker.low_durability")
					.withStyle(ChatFormatting.RED));
			return;
		}

		// Only swing on a full cooldown, so every hit does full damage.
		if (player.getAttackStrengthScale(0.5F) < 1.0F) {
			return;
		}

		HitResult hit = mc.hitResult;
		if (!(hit instanceof EntityHitResult entityHit)) {
			return;
		}
		Entity target = entityHit.getEntity();
		if (!shouldAttack(target)) {
			return;
		}

		// Same steps as a normal left click (Minecraft.startAttack).
		SwingAnimation animation = held.getAttackAnimation();
		PiercingWeapon piercing = held.get(DataComponents.PIERCING_WEAPON);
		if (piercing != null) {
			mc.gameMode.piercingAttack(animation, piercing);
			return;
		}
		AttackRange range = held.get(DataComponents.ATTACK_RANGE);
		if (range != null && !range.isInRange(player, hit.getLocation())) {
			return;
		}
		mc.gameMode.attack(player, target);
		player.swing(InteractionHand.MAIN_HAND, animation, false);
		player.connection.send(ServerboundPunchPacket.INSTANCE);
	}

	private static boolean shouldAttack(Entity target) {
		if (!(target instanceof LivingEntity living) || !living.isAlive()) {
			return false;
		}
		if (target instanceof Player || target instanceof ArmorStand || target instanceof AbstractVillager) {
			return false;
		}
		if (target instanceof TamableAnimal tamable && tamable.isTame()) {
			return false;
		}
		// Named mobs are left alone, so name tags protect pets and keepers.
		return !target.hasCustomName();
	}

	private static void setEnabled(LocalPlayer player, boolean value) {
		enabled = value;
		player.sendOverlayMessage(value
				? Component.translatable("message.farmclicker.on").withStyle(ChatFormatting.GREEN)
				: Component.translatable("message.farmclicker.off").withStyle(ChatFormatting.GRAY));
	}
}
