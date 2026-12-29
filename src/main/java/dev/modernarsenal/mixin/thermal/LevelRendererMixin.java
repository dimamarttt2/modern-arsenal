package dev.modernarsenal.mixin.thermal;

import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The sky and its clouds are cold: the thermal picture leaves them out and the clear colour, black, shows. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$noSky(CallbackInfo ci) {
        if (ThermalView.active()) ci.cancel();
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$noClouds(CallbackInfo ci) {
        if (ThermalView.active()) ci.cancel();
    }
}
