package dev.modernarsenal.compat.cbc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * A projectile's damage to entities is read from its munition properties once, in the constructor.
 * Its forces in flight (drag, gravity, and what other mods add) are what the fire control steps.
 */
@Mixin(AbstractCannonProjectile.class)
public interface CannonProjectileAccessor {

    @Accessor("damage")
    void modernarsenal$setDamage(float damage);

    @Accessor("damage")
    float modernarsenal$getDamage();

    @Invoker("getForces")
    Vec3 modernarsenal$getForces(Vec3 position, Vec3 velocity);
}
