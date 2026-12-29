package dev.modernarsenal.compat.bnt.mixin;

import dev.modernarsenal.compat.bnt.TuningOverride;
import dev.qwxon.bitsntracks.content.suspension.BntSuspension;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The hydropneumatic height: BnT's arm spring carries the wheel's share of the weight and pulls the wheel to
 * {@code Arm.ride} ({@code BntPhysicsEvents} compression = m g / k + armRise, armRise = rise - ride), so a ride set
 * from the bus is where the hull settles over that wheel.
 */
@Mixin(value = BntSuspension.class, remap = false)
public abstract class BntArmMixin {

    @Inject(method = "arm(Lnet/minecraft/world/level/block/entity/BlockEntity;)Ldev/qwxon/bitsntracks/content/suspension/BntSuspension$Arm;",
            at = @At("RETURN"), cancellable = true)
    private static void modernarsenal$ride(BlockEntity be, CallbackInfoReturnable<BntSuspension.Arm> cir) {
        BntSuspension.Arm a = cir.getReturnValue();
        if (a == null || !(be instanceof TuningOverride o) || o.modernarsenal$ride() == 0) return;
        double ride = Math.max(-a.downCap(), Math.min(a.upCap(), a.ride() + o.modernarsenal$ride()));
        cir.setReturnValue(new BntSuspension.Arm(a.across(), a.side(), a.reachAcross(), a.reachUp(), a.length(),
                a.upCap(), a.downCap(), ride));
    }
}
