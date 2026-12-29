package dev.modernarsenal.compat.xaero;

import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.xaero.client.ShellMarkers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/** Xaero's Minimap and World Map: every shell in flight is a dot on both maps. */
public final class XaeroCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        if (FMLEnvironment.dist.isClient()) ShellMarkers.init();
    }
}
