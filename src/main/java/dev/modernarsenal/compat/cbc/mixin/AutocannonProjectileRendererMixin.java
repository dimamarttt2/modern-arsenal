package dev.modernarsenal.compat.cbc.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.compat.cbc.client.BulletRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoType;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonProjectileRenderer;

/** Plain machine gun bullets are drawn as bullets, see {@link BulletRenderer}. */
@Mixin(value = AutocannonProjectileRenderer.class, remap = false)
public abstract class AutocannonProjectileRendererMixin {

    @Inject(method = "render(Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void modernarsenal$bullet(AbstractAutocannonProjectile bullet, float yaw, float partialTick, PoseStack poses,
                                      MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (bullet.isTracer() || bullet.getAutocannonRoundType() != AutocannonAmmoType.MACHINE_GUN) return;
        BulletRenderer.render(bullet, partialTick, poses, buffers, light);
        ci.cancel();
    }
}
