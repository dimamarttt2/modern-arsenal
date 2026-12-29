package dev.modernarsenal.compat.cbcms.mixin;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A racked rocket's thrust lasts while its age is under its thrust time; the age counts up in its tick. */
@Mixin(value = AbstractRackedProjectile.class, remap = false)
public interface RackedProjectileAccessor {

    @Accessor("age")
    void modernarsenal$setAge(int age);
}
