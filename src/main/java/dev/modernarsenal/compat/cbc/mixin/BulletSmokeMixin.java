package dev.modernarsenal.compat.cbc.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoType;

/** Machine gun bullets leave no smoke: at a dozen a second CBC's trails hide everything the gunner aims at. */
@Mixin(value = AbstractAutocannonProjectile.class, remap = false)
public abstract class BulletSmokeMixin {

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"))
    private boolean modernarsenal$smoke(Level level, ParticleOptions particle, boolean always, double x, double y, double z,
                                        double dx, double dy, double dz) {
        return ((AbstractAutocannonProjectile) (Object) this).getAutocannonRoundType() != AutocannonAmmoType.MACHINE_GUN;
    }
}
