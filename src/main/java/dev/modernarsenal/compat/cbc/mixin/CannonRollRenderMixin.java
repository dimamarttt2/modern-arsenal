package dev.modernarsenal.compat.cbc.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import dev.modernarsenal.compat.cbc.RolledCannon;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** CBC draws its cannons by a method its own client mixin adds, so this one is applied after it. */
@Mixin(value = PitchOrientedContraptionEntity.class, priority = 1500)
public abstract class CannonRollRenderMixin {

    @Inject(method = "applyLocalTransforms", at = @At("TAIL"))
    private void modernarsenal$roll(PoseStack pose, float partialTick, CallbackInfo ci) {
        float roll = ((RolledCannon) this).modernarsenal$roll();
        if (roll == 0) return;
        var barrel = ((OrientedContraptionEntity) (Object) this).getInitialOrientation().step();
        // the last turn put on the stack is the first one the blocks take
        pose.rotateAround(new Quaternionf().rotationAxis(roll, barrel), 0.5f, 0.5f, 0.5f);
    }
}
