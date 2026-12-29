package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import dev.modernarsenal.compat.cbc.CbcHeldCannon;
import dev.modernarsenal.mount.MountHost;
import dev.modernarsenal.mount.Seat;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** A cannon on our mount. */
@Mixin(PitchOrientedContraptionEntity.class)
public abstract class HeldCannonMixin extends OrientedContraptionEntity {

    private HeldCannonMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    /** Whoever takes it off, its blocks go back where they stood, not where the mount has moved it. */
    @Inject(method = "makeStructureTransform", at = @At("HEAD"))
    private void modernarsenal$rest(CallbackInfoReturnable<StructureTransform> cir) {
        PitchOrientedContraptionEntity self = (PitchOrientedContraptionEntity) (Object) this;
        if (self.getController() instanceof MountHost host && host.mount().cannon() instanceof CbcHeldCannon cannon
                && cannon.entity() == self) cannon.rest();
    }

    /** A client turns the mount by itself: the server's late positions would only shake the cannon. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        PitchOrientedContraptionEntity self = (PitchOrientedContraptionEntity) (Object) this;
        if (self.getController() instanceof ControlPitchContraption.Block controller
                && Seat.at(level(), controller.getControllerBlockPos()).isPresent()) return;
        super.lerpTo(x, y, z, yRot, xRot, steps);
    }
}
