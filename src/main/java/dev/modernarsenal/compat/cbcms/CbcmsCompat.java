package dev.modernarsenal.compat.cbcms;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedProjectile;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.cbc.CbcShots;
import dev.modernarsenal.compat.cbcms.mixin.RackedProjectileAccessor;
import dev.modernarsenal.optics.ballistics.Ballistics;
import net.neoforged.bus.api.IEventBus;

/**
 * CBC Military Supplement: what its dual cannons and projectile racks are loaded with, and its racked shells' age (a racked rocket pushes
 * while it is young) set on the fire control's copy before each step, as their own tick counts it.
 */
public final class CbcmsCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        Ballistics.registerLoaded(DualLoaded::shot);
        Ballistics.registerLoaded(RackLoaded::shot);
        CbcShots.registerFlightState(probe -> {
            if (!(probe instanceof AbstractRackedProjectile racked)) return null;
            int age = racked.getAge();
            return (tick, launch) -> ((RackedProjectileAccessor) racked).modernarsenal$setAge(age + tick);
        });
    }
}
