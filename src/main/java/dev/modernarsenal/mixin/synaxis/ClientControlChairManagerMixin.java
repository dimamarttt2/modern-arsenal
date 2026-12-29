package dev.modernarsenal.mixin.synaxis;

import com.verr1.synaxis.foundation.input.ClientControlChairManager;
import dev.modernarsenal.optics.client.ChairCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The sight's keys (exit, cycle, world mode) go to the game even while the chair captures the keyboard. */
@Mixin(value = ClientControlChairManager.class, remap = false)
public abstract class ClientControlChairManagerMixin {

    @Inject(method = "isReservedKey", at = @At("HEAD"), cancellable = true)
    private static void modernarsenal$sightKeys(int key, int scancode, CallbackInfoReturnable<Boolean> cir) {
        if (ChairCapture.reserved(key, scancode)) cir.setReturnValue(true);
    }
}
