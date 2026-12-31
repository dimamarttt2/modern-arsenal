package dev.modernarsenal.compat.tweakedcontrollers.mixin;

import com.getitemfromblock.create_tweaked_controllers.controller.TweakedControlsUtil;
import com.getitemfromblock.create_tweaked_controllers.controller.TweakedLinkedControllerClientHandler;
import dev.modernarsenal.optics.client.ChairCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A muted controller sends its buttons released and its axes at rest, see {@link ChairCapture}. */
@Mixin(TweakedLinkedControllerClientHandler.class)
public abstract class TweakedControllerMuteMixin {

    @Inject(method = "tick", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/getitemfromblock/create_tweaked_controllers/controller/TweakedControlsUtil;Update(Z)V"))
    private static void modernarsenal$mute(CallbackInfo ci) {
        if (ChairCapture.mutesTweaked()) TweakedControlsUtil.output.Clear();
    }
}
