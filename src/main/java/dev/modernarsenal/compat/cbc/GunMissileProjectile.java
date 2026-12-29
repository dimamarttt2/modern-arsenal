package dev.modernarsenal.compat.cbc;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;

/** What CBC fires for a gun-launched missile; it never gets into the level, the missile does ({@link GunMissiles}). */
final class GunMissileProjectile extends APShotProjectile {

    GunMissileProjectile(EntityType<? extends GunMissileProjectile> type, Level level) {
        super(type, level);
    }
}
