package dev.modernarsenal.mixin.synaxis;

import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.ButtonBindings;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairChordMatcher;
import dev.modernarsenal.optics.client.ChairCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The chair does not match the button bindings an optics module takes from it, see {@link ChairCapture}. */
@Mixin(value = ControlChairChordMatcher.class, remap = false)
public abstract class ControlChairChordMatcherMixin {

    @Redirect(method = "resolveInputs", at = @At(value = "INVOKE",
            target = "Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$ButtonBindings;primary()Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$DigitalBinding;"))
    private static DigitalBinding modernarsenal$primary(ButtonBindings binding) {
        return ChairCapture.blocked(binding) ? DigitalBinding.unbound() : binding.primary();
    }

    @Redirect(method = "resolveInputs", at = @At(value = "INVOKE",
            target = "Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$ButtonBindings;secondary()Lcom/verr1/synaxis/foundation/input/ControlChairBindingsProfile$DigitalBinding;"))
    private static DigitalBinding modernarsenal$secondary(ButtonBindings binding) {
        return ChairCapture.blocked(binding) ? DigitalBinding.unbound() : binding.secondary();
    }
}
