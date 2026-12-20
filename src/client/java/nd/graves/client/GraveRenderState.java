package nd.graves.client;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.Direction;

public class GraveRenderState extends BlockEntityRenderState {
	public String name = "";
	public Direction facing = Direction.NORTH;
	public @Nullable RenderType skinRenderType;
}
