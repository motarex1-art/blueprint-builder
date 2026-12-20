package nd.graves;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;

import nd.graves.block.GraveBlock;
import nd.graves.block.GraveBlockEntity;

public class NDGraves implements ModInitializer {
	public static final String MOD_ID = "ndgraves";

	/** How many levels a player loses on death. */
	public static final int LEVELS_LOST = 3;

	public static final ResourceKey<Block> GRAVE_KEY = ResourceKey.create(Registries.BLOCK, id("grave"));

	public static final Block GRAVE = Registry.register(
			BuiltInRegistries.BLOCK,
			GRAVE_KEY,
			new GraveBlock(BlockBehaviour.Properties.of()
					.setId(GRAVE_KEY)
					.mapColor(MapColor.STONE)
					.sound(SoundType.STONE)
					.strength(-1.0F, 3600000.0F) // only the owner can open it (right click)
					.noLootTable()
					.noOcclusion()
					.pushReaction(PushReaction.BLOCK))
	);

	public static final BlockEntityType<GraveBlockEntity> GRAVE_BLOCK_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			id("grave"),
			FabricBlockEntityTypeBuilder.<GraveBlockEntity>create(GraveBlockEntity::new, GRAVE).build()
	);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		// static fields above do the registration
	}
}
