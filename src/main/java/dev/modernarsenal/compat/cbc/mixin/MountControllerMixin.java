package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.compat.cbc.CbcHeldCannon;
import dev.modernarsenal.mount.MountHost;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** Our mount is a controller of CBC's cannons; its class is qModeling's workspace and knows nothing of CBC. */
@Mixin(targets = "dev.modernarsenal.compat.qmodeling.MountBlockEntity", remap = false)
public abstract class MountControllerMixin implements ControlPitchContraption.Block {

    /** Null when the integration is off in the config. */
    @Unique
    private CbcHeldCannon modernarsenal$cannon() {
        return (CbcHeldCannon) ((MountHost) this).mount().cannon();
    }

    @Unique
    private BlockEntity modernarsenal$self() {
        return (BlockEntity) (Object) this;
    }

    @Override
    public boolean isAttachedTo(AbstractContraptionEntity entity) {
        return modernarsenal$cannon() != null && modernarsenal$cannon().entity() == entity;
    }

    @Override
    public void attach(PitchOrientedContraptionEntity entity) {
        if (modernarsenal$cannon() != null) modernarsenal$cannon().attach(entity);
    }

    @Override
    public void onStall() {}

    @Override
    public void disassemble() {
        ((MountHost) this).mount().takeApart();
    }

    @Override
    public void markForReassembly() {
        ((MountHost) this).mount().reassemble();
    }

    @Override
    public Vec3 getDismountPositionForContraption(PitchOrientedContraptionEntity entity) {
        return Vec3.atBottomCenterOf(getControllerBlockPos().above());
    }

    @Override
    public BlockState getControllerState() {
        return modernarsenal$self().getBlockState();
    }

    @Override
    public BlockPos getControllerBlockPos() {
        return modernarsenal$self().getBlockPos();
    }
}
