package dev.modernarsenal.solid;

import dev.modernarsenal.core.CellVoxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** What each part that reaches into this cell fills of it, by the part's offset from here. */
public class PartColliderBlockEntity extends BlockEntity implements SolidCell {

    private static final Solids.Share NOTHING = new Solids.Share(null, null);

    private final Map<BlockPos, Solids.Share> shares = new HashMap<>();
    /** All that is filled, and what of it stands: carried parts are bodies of their own for Sable. */
    private Solids.Share voxels = NOTHING;
    @Nullable
    private VoxelShape shape;

    public PartColliderBlockEntity(BlockPos pos, BlockState state) {
        super(SolidParts.PART_COLLIDER_BE.get(), pos, state);
    }

    @Override
    public long @Nullable [] solidVoxels() {
        return voxels.still();
    }

    VoxelShape shape() {
        if (shape == null) shape = shares.isEmpty() ? Shapes.empty() : Solid.shape(voxels.all());
        return shape;
    }

    /** Sets what the part at {@code owner} fills here; null when it left. The last one to leave takes the block away. */
    void share(BlockPos owner, @Nullable Solids.Share share) {
        Solids.Share old = share == null ? shares.remove(owner) : shares.put(owner, share);
        if (old == share || old != null && share != null && old.same(share)) return;
        if (shares.isEmpty()) {
            level.removeBlock(worldPosition, false);
            return;
        }
        long[] stood = voxels.still();
        join();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (!Arrays.equals(stood, voxels.still())) SolidParts.refresh(level, worldPosition);
    }

    /** Lets go of parts that are gone or no longer reach here. */
    void prune() {
        for (BlockPos owner : shares.keySet().toArray(BlockPos[]::new)) {
            BlockPos at = worldPosition.offset(owner);
            if (!level.isLoaded(at)) continue;
            if (!(level.getBlockEntity(at) instanceof SolidOwner part) || !part.solid().cells().containsKey(owner.multiply(-1))) {
                share(owner, null);
                if (isRemoved()) return;
            }
        }
        if (shares.isEmpty()) level.removeBlock(worldPosition, false);
    }

    private void join() {
        voxels = shares.values().stream().reduce(NOTHING, Solids.Share::with);
        shape = null;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        SolidParts.track(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        shares.forEach((owner, bits) -> {
            CompoundTag share = new CompoundTag();
            share.putIntArray("owner", new int[] {owner.getX(), owner.getY(), owner.getZ()});
            if (bits.still() != null) share.putLongArray("voxels", bits.still());
            if (bits.carried() != null) share.putLongArray("carried", bits.carried());
            list.add(share);
        });
        tag.put("shares", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        shares.clear();
        for (Tag entry : tag.getList("shares", Tag.TAG_COMPOUND)) {
            CompoundTag share = (CompoundTag) entry;
            int[] owner = share.getIntArray("owner");
            Solids.Share bits = new Solids.Share(voxels(share, "voxels"), voxels(share, "carried"));
            if (owner.length == 3 && bits.all() != null) shares.put(new BlockPos(owner[0], owner[1], owner[2]), bits);
        }
        join();
    }

    private static long @Nullable [] voxels(CompoundTag tag, String key) {
        long[] bits = tag.getLongArray(key);
        return bits.length == CellVoxels.WORDS ? bits : null;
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
