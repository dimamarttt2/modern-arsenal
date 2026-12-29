package dev.modernarsenal.compat.rpl;

import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.optics.ballistics.FarShells;
import net.neoforged.bus.api.IEventBus;
import rbasamoyai.ritchiesprojectilelib.RitchiesProjectileLib;

/**
 * Ritchie's Projectile Lib keeps chunks loaded for flying shells (CBC loads the one its shell is in): shells of any
 * mod are given the chunks ahead of them the same way, existing chunks only, under its own limits.
 */
public final class RplCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        FarShells.setChunkLoader((level, pos) -> RitchiesProjectileLib.queueForceLoad(level, pos.x, pos.z));
    }
}
