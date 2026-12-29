package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.solid.SolidCell;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/** Which 1/16-block voxels of its cell the modules fill (see {@link EraColliders}). */
public class EraColliderBlockEntity extends BlockEntity implements SolidCell {

    private long[] voxels = new long[EraColliders.WORDS];
    @Nullable
    private VoxelShape shape;

    public EraColliderBlockEntity(BlockPos pos, BlockState state) {
        super(ArmorRegistries.ERA_COLLIDER_BE.get(), pos, state);
    }

    public VoxelShape shape() {
        if (shape == null) shape = EraColliders.shape(voxels);
        return shape;
    }

    @Override
    public long @Nullable [] solidVoxels() {
        return Arrays.stream(voxels).allMatch(v -> v == 0) ? null : voxels;
    }

    void set(long[] voxels) {
        if (Arrays.equals(this.voxels, voxels)) return;
        this.voxels = voxels.clone();
        shape = null;
        setChanged();
        if (level == null) return;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        SolidParts.refresh(level, worldPosition);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        SolidParts.track(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLongArray("voxels", voxels);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        long[] read = tag.getLongArray("voxels");
        voxels = read.length == EraColliders.WORDS ? read : new long[EraColliders.WORDS];
        shape = null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
