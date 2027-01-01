package dev.modernarsenal.mixin.synaxis;

import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.AnalogBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DirectionBinding;
import com.verr1.synaxis.foundation.input.ControlChairClientInput;
import dev.modernarsenal.optics.client.ChairCapture;
import dev.modernarsenal.weapons.navy.client.Monitors;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The chair does not sample the bindings an optics module takes from it, see {@link ChairCapture}, and leaves a click on a monitor to the monitor. */
@Mixin(value = ControlChairClientInput.class, remap = false)
public abstract class ControlChairClientInputMixin {

    @Inject(method = "onCapturedMouseButton(III)Z", at = @At("HEAD"), cancellable = true)
    private static void modernarsenal$monitor(int button, int action, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (action == GLFW.GLFW_PRESS && (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && Monitors.touch()
                || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && Monitors.grab())) cir.setReturnValue(true);
    }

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
