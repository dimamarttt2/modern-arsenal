package dev.modernarsenal.mixin.synaxis;

import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.AnalogBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DirectionBinding;
import com.verr1.synaxis.foundation.input.ControlChairClientInput;
import dev.modernarsenal.optics.client.ChairCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The chair does not sample the bindings an optics module takes from it, see {@link ChairCapture}. */
@Mixin(value = ControlChairClientInput.class, remap = false)
public abstract class ControlChairClientInputMixin {

    @Redirect(method = "directionValue", at = @At(value = "INVOKE",
            target = "Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$DirectionBinding;analogBinding()Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$AnalogBinding;"))
    private static AnalogBinding modernarsenal$analog(DirectionBinding binding) {
        return ChairCapture.blocked(binding) ? AnalogBinding.unbound() : binding.analogBinding();
    }

    @Redirect(method = "directionValue", at = @At(value = "INVOKE",
            target = "Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$DirectionBinding;buttonBinding()Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$DigitalBinding;"))
    private static DigitalBinding modernarsenal$button(DirectionBinding binding) {
        return ChairCapture.blocked(binding) ? DigitalBinding.unbound() : binding.buttonBinding();
    }
}
