package dev.modernarsenal.compat.cbc.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.compat.cbc.client.BulletRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoType;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonProjectileRenderer;

/**
 * Plain machine gun bullets are drawn as bullets, see {@link BulletRenderer}. Tracers light up only some way from the
 * muzzle: CBC's streak starts at it, right in the face of whoever looks along the barrel.
 */
@Mixin(value = AutocannonProjectileRenderer.class, remap = false)
public abstract class AutocannonProjectileRendererMixin {

    /** Blocks from the muzzle. */
    @Unique
    private static final double modernarsenal$IGNITION = 16;

    @Inject(method = "render(Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void modernarsenal$bullet(AbstractAutocannonProjectile bullet, float yaw, float partialTick, PoseStack poses,
                                      MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (bullet.getAutocannonRoundType() != AutocannonAmmoType.MACHINE_GUN) return;
        if (bullet.isTracer()) {
            double left = bullet.position().distanceTo(new Vec3(bullet.xOld, bullet.yOld, bullet.zOld)) * (1 - partialTick);
            if (bullet.getTotalDisplacement() - left <= modernarsenal$IGNITION) ci.cancel();
            return;
        }
        BulletRenderer.render(bullet, partialTick, poses, buffers, light);
        ci.cancel();
    }

    /** The streak reaches back to where the tracer lit up, not to the muzzle. */
    @ModifyExpressionValue(method = "render(Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;getTotalDisplacement()D"))
    private double modernarsenal$fromIgnition(double displacement, AbstractAutocannonProjectile bullet) {
        return bullet.getAutocannonRoundType() == AutocannonAmmoType.MACHINE_GUN ? displacement - modernarsenal$IGNITION : displacement;
    }
}
