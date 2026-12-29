package dev.modernarsenal.compat.cbcat;

import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.optics.ballistics.Ballistics;
import net.neoforged.bus.api.IEventBus;

/** CBC Anti-Tank: what its rocket pods, rocket rails and heavy autocannons are loaded with, for the fire control. */
public final class CbcatCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        Ballistics.registerLoaded(CbcatLoaded::shot);
    }
}
