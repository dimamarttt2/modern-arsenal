package dev.modernarsenal.mixin.thermal;

import com.mojang.blaze3d.platform.NativeImage;
import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In the thermal picture the lightmap is heat: x is block light, y sky light. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin implements ThermalView.Lightmap {

    @Shadow
    @Final
    private NativeImage lightPixels;

    @Shadow
    @Final
    private DynamicTexture lightTexture;

    @Inject(method = "updateLightTexture",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"))
    private void modernarsenal$thermal(float partialTick, CallbackInfo ci) {
        if (ThermalView.active()) fill(false);
    }

    @Override
    public void modernarsenal$thermal(boolean particles) {
        fill(particles);
        lightTexture.upload();
    }

    private void fill(boolean particles) {
        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                int v = Math.round(ThermalView.lightmap(block, sky, particles) * 255);
                lightPixels.setPixelRGBA(block, sky, 0xFF000000 | v << 16 | v << 8 | v);
            }
        }
    }
}
