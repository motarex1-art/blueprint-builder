package nd.graves.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.Font;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.phys.Vec3;

import nd.graves.block.GraveBlock;
import nd.graves.block.GraveBlockEntity;

/**
 * Draws the owner's name on the headstone and the owner's head lying on the dirt mound.
 * Everything is laid out for a grave facing north, then rotated to the real facing.
 */
public class GraveRenderer implements BlockEntityRenderer<GraveBlockEntity, GraveRenderState> {
	private static final float STONE_FRONT_Z = 13.0F / 16.0F;
	private static final float TEXT_CENTER_Y = 7.5F / 16.0F;
	private static final float MAX_TEXT_WIDTH = 11.0F / 16.0F;

	private final Font font;
	private final PlayerSkinRenderCache skins;
	private final @Nullable SkullModelBase headModel;

	public GraveRenderer(BlockEntityRendererProvider.Context context) {
		this.font = context.font();
		this.skins = context.playerSkinRenderCache();
		this.headModel = SkullBlockRenderer.createModel(context.entityModelSet(), SkullBlock.Types.PLAYER);
	}

	@Override
	public GraveRenderState createRenderState() {
		return new GraveRenderState();
	}

	@Override
	public void extractRenderState(GraveBlockEntity grave, GraveRenderState state, float partialTicks, Vec3 cameraPos,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(grave, state, partialTicks, cameraPos, breakProgress);
		state.name = grave.getOwnerName();
		state.facing = grave.getBlockState().getValue(GraveBlock.FACING);
		ResolvableProfile profile = grave.getOwnerProfile();
		state.skinRenderType = profile != null
				? this.skins.getOrDefault(profile).renderType()
				: PlayerSkinRenderCache.DEFAULT_PLAYER_SKIN_RENDER_TYPE;
	}

	@Override
	public void submit(GraveRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		// Rotate the whole grave around the block centre: north = 0°, east = -90°, south = 180°, west = 90°.
		poseStack.translate(0.5F, 0.0F, 0.5F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - state.facing.toYRot()));
		poseStack.translate(-0.5F, 0.0F, -0.5F);

		this.submitName(state, poseStack, collector);
		this.submitHead(state, poseStack, collector);

		poseStack.popPose();
	}

	private void submitName(GraveRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (state.name.isEmpty()) {
			return;
		}
		Component text = Component.literal(state.name);
		float width = Math.max(1.0F, this.font.width(text));
		float scale = Math.min(1.0F / 90.0F, MAX_TEXT_WIDTH / width);

		poseStack.pushPose();
		// Just in front of the headstone's north face.
		poseStack.translate(0.5F, TEXT_CENTER_Y, STONE_FRONT_Z - 0.005F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
		poseStack.scale(scale, -scale, scale);
		collector.submitText(
				poseStack,
				-width / 2.0F, -this.font.lineHeight / 2.0F,
				text.getVisualOrderText(),
				false,
				Font.DisplayMode.POLYGON_OFFSET,
				state.lightCoords,
				0xFFE6E6E6,
				0,
				0
		);
		poseStack.popPose();
	}

	private void submitHead(GraveRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (this.headModel == null || state.skinRenderType == null) {
			return;
		}
		poseStack.pushPose();
		// Lying on the mound in front of the headstone, half sunk in the dirt, face pointing north.
		poseStack.translate(0.5F, 1.0F / 16.0F, 0.45F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		SkullBlockRenderer.submitSkull(0.0F, poseStack, collector, state.lightCoords, this.headModel, state.skinRenderType, 0, null);
		poseStack.popPose();
	}
}
