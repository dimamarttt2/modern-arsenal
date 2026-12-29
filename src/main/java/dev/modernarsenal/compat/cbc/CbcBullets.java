package dev.modernarsenal.compat.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import dev.modernarsenal.optics.ballistics.Shot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import dev.modernarsenal.compat.cbc.mixin.CannonProjectileAccessor;
import dev.modernarsenal.weapons.Bullets;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;

/** Machine gun bullets are CBC autocannon projectiles, spawned the way a mounted autocannon fires them. */
final class CbcBullets {

    private static final int LIFETIME = 60;

    /** True while one of our bullets joins the level: it is not a shot of the cannon it flies past. */
    static boolean spawning;

    static boolean fire(ServerLevel level, ResourceLocation round, Vec3 muzzle, Vec3 velocity, float damage,
                        Bullets.Breaking breaking, @Nullable BlockPos source, boolean tracer, @Nullable Entity owner) {
        if (!(BuiltInRegistries.ITEM.get(round) instanceof AutocannonAmmoItem ammo)) return false;
        AbstractAutocannonProjectile bullet = ammo.getAutocannonProjectile(new ItemStack(BuiltInRegistries.ITEM.get(round)), level);
        if (bullet == null) return false;
        bullet.setPos(muzzle);
        bullet.setTracer(tracer);
        if (damage > 0) ((CannonProjectileAccessor) bullet).modernarsenal$setDamage(damage);
        ((BreakingBullet) bullet).modernarsenal$setBreaking(breaking, source);
        bullet.setLifetime(LIFETIME);
        bullet.shoot(velocity.x, velocity.y, velocity.z, (float) velocity.length(), 0);
        if (owner != null) {
            bullet.setOwner(owner);
            bullet.addUntouchableEntity(owner, 1);
        }
        spawning = true;
        try {
            level.addFreshEntity(bullet);
        } finally {
            spawning = false;
        }
        return true;
    }

    /** Any autocannon round, ours or another mod's: its projectile as the fire control models it. */
    static @Nullable Shot probe(ServerLevel level, ResourceLocation round) {
        if (!(BuiltInRegistries.ITEM.get(round) instanceof AutocannonAmmoItem ammo)) return null;
        AbstractAutocannonProjectile bullet = ammo.getAutocannonProjectile(new ItemStack(BuiltInRegistries.ITEM.get(round)), level);
        if (bullet == null) return null;
        ResourceLocation type = EntityType.getKey(bullet.getType());
        return new Shot(Vec3.ZERO, Vec3.ZERO, 0, -1, type, bullet.saveWithoutId(new CompoundTag()), Shot.roundOf(type), 0);
    }

    private CbcBullets() {}
}
