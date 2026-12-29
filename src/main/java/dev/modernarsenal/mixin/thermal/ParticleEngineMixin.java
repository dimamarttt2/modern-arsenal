package dev.modernarsenal.mixin.thermal;

import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

/** Particles are drawn with the particles' thermal lightmap: smoke is warm, not as hot as the living. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Inject(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At("HEAD"))
    private void modernarsenal$particles(LightTexture light, Camera camera, float partialTick, Frustum frustum,
                                         Predicate<ParticleRenderType> types, CallbackInfo ci) {
        if (ThermalView.active()) ((ThermalView.Lightmap) light).modernarsenal$thermal(true);
    }

    @Inject(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At("RETURN"))
    private void modernarsenal$world(LightTexture light, Camera camera, float partialTick, Frustum frustum,
                                     Predicate<ParticleRenderType> types, CallbackInfo ci) {
        if (ThermalView.active()) ((ThermalView.Lightmap) light).modernarsenal$thermal(false);
    }
}
