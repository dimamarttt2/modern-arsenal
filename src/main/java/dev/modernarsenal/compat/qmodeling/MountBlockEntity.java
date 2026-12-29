package dev.modernarsenal.compat.qmodeling;

import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntitySupport;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.MountHost;
import dev.modernarsenal.solid.SolidOwner;
import dev.modernarsenal.solid.SolidParts;
import dev.modernarsenal.solid.Solids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import qwxon.qmodeling.block.entity.WorkspaceBlockEntity;
import qwxon.qmodeling.item.WorkspaceBlockItem;

import java.util.List;

/** A workspace that is a mount. qModeling looks for its own block entity everywhere, so being one is all its editor needs. */
public class MountBlockEntity extends WorkspaceBlockEntity implements MountHost, SolidOwner, NetworkBlockEntityAccess {

    private static final String TAG = "Mount";

    private final Mount mount;
    private final Solids solid = new Solids(this, () -> MountSolids.of(this));

    public MountBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
        mount = new Mount(this, this, ((MountBlock) state.getBlock()).full);
    }

    /** The workspace's constructor hands its own type to the block entity. */
    @Override
    public BlockEntityType<?> getType() {
        return QModelingMounts.MOUNT_BE.get();
    }

    @Override
    public boolean isValidBlockState(BlockState state) {
        return state.getBlock() instanceof MountBlock;
    }

    @Override
    public Mount mount() {
        return mount;
    }

    @Override
    public Solids solid() {
        return solid;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        SolidParts.track(this);
    }

    static void tick(Level level, BlockPos pos, BlockState state, MountBlockEntity be) {
        if (level.isClientSide) clientTick(level, pos, state, be);
        else serverTick(level, pos, state, be);
        be.mount.tick();
    }

    @Override
    public List<String> getFoldersView() {
        return MountFolders.with(mount.full, super.getFoldersView());
    }

    @Override
    public int getFolderColor(String folder) {
        return MountFolders.fixed(folder) ? MountFolders.COLOR : super.getFolderColor(folder);
    }

    @Override
    public void renameFolder(String from, String to) {
        if (!MountFolders.fixed(from) && !MountFolders.fixed(to)) super.renameFolder(from, to);
    }

    @Override
    public void deleteFolder(String folder) {
        if (!MountFolders.fixed(folder)) super.deleteFolder(folder);
    }

    @Override
    public NetworkBlockEntitySupport networkSupport() {
        return mount.support();
    }

    @Override
    public UiSchema uiSchema() {
        ensureNetworkInfrastructure();
        return mount.ui();
    }

    @Override
    public boolean canPlayerUse(Player player) {
        return player.distanceToSqr(getBlockPos().getCenter()) <= 64;
    }

    /** The mount as an item, with its model and settings. */
    ItemStack toItem() {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        HolderLookup.Provider registries = level.registryAccess();
        WorkspaceBlockItem.storeCloneData(stack, this, registries, getBlockState());
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.put(TAG, mount.writeSettings());
        stack.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(WorkspaceBlockItem.encodeBlockEntityData(tag)));
        return stack;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put(TAG, mount.write());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mount.read(tag.getCompound(TAG));
    }

    @Override
    public void setRemoved() {
        mount.remove();
        solid.release();
        super.setRemoved();
    }
}
