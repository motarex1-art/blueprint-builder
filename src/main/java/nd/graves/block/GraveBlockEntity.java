package nd.graves.block;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import nd.graves.NDGraves;

public class GraveBlockEntity extends BlockEntity {
	/** 36 main slots + feet, legs, chest, head, offhand = same indexes as the player's Inventory. */
	public static final int SIZE = 41;

	private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
	private @Nullable UUID ownerId;
	private String ownerName = "";
	private @Nullable ResolvableProfile ownerProfile;
	private long deathTime;
	private int xpLevels;

	public GraveBlockEntity(BlockPos pos, BlockState state) {
		super(NDGraves.GRAVE_BLOCK_ENTITY, pos, state);
	}

	public void fill(NonNullList<ItemStack> items, UUID ownerId, String ownerName, ResolvableProfile profile, long deathTime, int xpLevels) {
		this.items = items;
		this.ownerId = ownerId;
		this.ownerName = ownerName;
		this.ownerProfile = profile;
		this.deathTime = deathTime;
		this.xpLevels = xpLevels;
		this.setChanged();
	}

	public NonNullList<ItemStack> getItems() {
		return this.items;
	}

	public @Nullable UUID getOwnerId() {
		return this.ownerId;
	}

	public String getOwnerName() {
		return this.ownerName;
	}

	public @Nullable ResolvableProfile getOwnerProfile() {
		return this.ownerProfile;
	}

	public long getDeathTime() {
		return this.deathTime;
	}

	public int getXpLevels() {
		return this.xpLevels;
	}

	/** Empties the grave so nothing drops twice when the block is removed. */
	public void clearContents() {
		this.items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
		this.xpLevels = 0;
	}

	@Override
	public void setChanged() {
		super.setChanged();
		if (this.level != null) {
			BlockState state = this.getBlockState();
			this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		ContainerHelper.saveAllItems(output, this.items);
		if (this.ownerId != null) {
			output.putString("owner_id", this.ownerId.toString());
		}
		output.putString("owner_name", this.ownerName);
		output.storeNullable("owner_profile", ResolvableProfile.CODEC, this.ownerProfile);
		output.putLong("death_time", this.deathTime);
		output.putInt("xp_levels", this.xpLevels);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
		ContainerHelper.loadAllItems(input, this.items);
		this.ownerId = input.getString("owner_id").map(s -> {
			try {
				return UUID.fromString(s);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}).orElse(null);
		this.ownerName = input.getStringOr("owner_name", "");
		this.ownerProfile = input.read("owner_profile", ResolvableProfile.CODEC).orElse(null);
		this.deathTime = input.getLongOr("death_time", 0L);
		this.xpLevels = input.getIntOr("xp_levels", 0);
	}

	/** If the grave is removed some other way (creative break, /setblock), its items drop instead of vanishing. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (this.level != null && !this.level.isClientSide()) {
			Containers.dropContents(this.level, pos, this.items);
			this.clearContents();
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return this.saveWithoutMetadata(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
