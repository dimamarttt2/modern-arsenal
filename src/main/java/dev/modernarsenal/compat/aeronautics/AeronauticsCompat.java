package dev.modernarsenal.compat.aeronautics;

import dev.eriksonn.aeronautics.Aeronautics;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import net.neoforged.bus.api.IEventBus;

public final class AeronauticsCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        ModernArsenal.LOGGER.info("Aeronautics integration on ({})", Aeronautics.MOD_ID);
    }
}
