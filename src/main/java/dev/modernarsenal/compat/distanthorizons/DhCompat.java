package dev.modernarsenal.compat.distanthorizons;

import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.optics.block.FireControl;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Distant Horizons: the rangefinder reaches its far terrain past the loaded chunks; its far terrain is drawn past
 * the thermal lightmap, so the thermal view tones it down.
 */
public final class DhCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        FireControl.registerFarRange(DhRange::hit);
        if (FMLEnvironment.dist.isClient()) {
            DhThermal.init();
            DhShells.init();
        }
    }
}
