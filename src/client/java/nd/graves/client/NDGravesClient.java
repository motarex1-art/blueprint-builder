package nd.graves.client;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

import net.fabricmc.api.ClientModInitializer;

import nd.graves.NDGraves;

public class NDGravesClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BlockEntityRenderers.register(NDGraves.GRAVE_BLOCK_ENTITY, GraveRenderer::new);
	}
}
