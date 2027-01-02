package dev.modernarsenal.compat.cbc.mixin;

import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import dev.modernarsenal.compat.cbc.CbcHeldCannon;
import dev.modernarsenal.compat.cbc.RolledCannon;
import dev.modernarsenal.mount.MountHost;
import dev.modernarsenal.mount.Seat;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** A cannon on our mount. */
@Mixin(PitchOrientedContraptionEntity.class)
public abstract class HeldCannonMixin extends OrientedContraptionEntity implements RolledCannon {

    @Unique
    private float modernarsenal$roll;

    private HeldCannonMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public float modernarsenal$roll() {
        return modernarsenal$roll;
    }

    @Override
    public void modernarsenal$roll(float roll) {
        modernarsenal$roll = roll;
    }

    /** Shots and hit points follow the roll: a point of the cannon turns about the barrel before CBC turns it. */
    @ModifyVariable(method = "applyRotation", at = @At("HEAD"), argsOnly = true)
    private Vec3 modernarsenal$rolled(Vec3 point) {
        return modernarsenal$about(point, modernarsenal$roll);
    }

    @Inject(method = "reverseRotation", at = @At("RETURN"), cancellable = true)
    private void modernarsenal$unrolled(CallbackInfoReturnable<Vec3> cir) {
        cir.setReturnValue(modernarsenal$about(cir.getReturnValue(), -modernarsenal$roll));
    }

    @Unique
    private Vec3 modernarsenal$about(Vec3 point, float roll) {
        if (roll == 0) return point;
        Vector3f barrel = getInitialOrientation().step();
        return new Vec3(point.toVector3f().rotateAxis(roll, barrel.x, barrel.y, barrel.z));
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
