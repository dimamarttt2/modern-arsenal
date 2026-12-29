package dev.modernarsenal.compat.cbc.mixin;

import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntitySupport;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.compat.cbc.MountNetwork;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;

/** Puts the Synaxis network face ({@link MountNetwork}) on both CBC cannon mounts, as Synaxis does for its split shafts. */
@Mixin(value = {CannonMountBlockEntity.class, FixedCannonMountBlockEntity.class}, remap = false)
public abstract class CbcMountNetworkMixin implements NetworkBlockEntityAccess {

    @Unique
    private MountNetwork modernarsenal$network;

    @Unique
    private MountNetwork modernarsenal$network() {
        if (modernarsenal$network == null) {
            modernarsenal$network = new MountNetwork((BlockEntity) (Object) this, this);
        }
        return modernarsenal$network;
    }

    @Override
    public NetworkBlockEntitySupport networkSupport() {
        return modernarsenal$network().support();
    }

    @Override
    public UiSchema uiSchema() {
        ensureNetworkInfrastructure();
        return modernarsenal$network().ui();
    }

    @Override
    public boolean canPlayerUse(Player player) {
        return player.distanceToSqr(getBlockPos().getCenter()) <= 64;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void modernarsenal$tickHead(CallbackInfo ci) {
        ensureNetworkInfrastructure();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void modernarsenal$tickTail(CallbackInfo ci) {
        if (getLevel() instanceof ServerLevel level) {
            modernarsenal$network().serverTick(level);
            networkSupport().afterServerTick();
        }
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void modernarsenal$write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        networkSupport().writeAfterSuper(tag, registries, clientPacket);
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void modernarsenal$read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        networkSupport().readAfterSuper(tag, registries, clientPacket);
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void modernarsenal$remove(CallbackInfo ci) {
        modernarsenal$network().remove();
    }
}
