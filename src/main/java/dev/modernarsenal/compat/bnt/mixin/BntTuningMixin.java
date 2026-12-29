package dev.modernarsenal.compat.bnt.mixin;

import dev.modernarsenal.compat.bnt.TuningOverride;
import dev.qwxon.bitsntracks.physics.BntTuning;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A wheel's setting from the bus wins over its wrench level: BnT physics reads every setting through here. */
@Mixin(value = BntTuning.class, remap = false)
public abstract class BntTuningMixin {

    @Inject(method = "scale(Ljava/lang/Object;)D", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$busValue(Object wheel, CallbackInfoReturnable<Double> cir) {
        if (!(wheel instanceof TuningOverride o)) return;
        double[] t = o.modernarsenal$tunings();
        if (t == null) return;
        double v = t[((BntTuning) (Object) this).ordinal()];
        if (!Double.isNaN(v)) cir.setReturnValue(v);
    }
}
