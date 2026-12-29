package dev.modernarsenal.mixin.thermal;

import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hot things take the thermal lightmap's brightest cell. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity> {

    @Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$thermal(T entity, float partialTick, CallbackInfoReturnable<Integer> cir) {
        if (ThermalView.active() && ThermalView.hot(entity)) cir.setReturnValue(LightTexture.FULL_BRIGHT);
    }
}
