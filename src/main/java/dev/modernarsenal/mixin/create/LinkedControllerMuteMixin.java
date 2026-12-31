package dev.modernarsenal.mixin.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.redstone.link.controller.LinkedControllerClientHandler;
import dev.modernarsenal.optics.client.ChairCapture;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A muted linked controller sees no key pressed, so what it held is released, see {@link ChairCapture}. */
@Mixin(LinkedControllerClientHandler.class)
public abstract class LinkedControllerMuteMixin {

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/foundation/utility/ControlsUtil;isActuallyPressed(Lnet/minecraft/client/KeyMapping;)Z"))
    private static boolean modernarsenal$mute(KeyMapping key, Operation<Boolean> pressed) {
        return !ChairCapture.mutesLinked() && pressed.call(key);
    }
}
