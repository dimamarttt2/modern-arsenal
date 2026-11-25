package dev.modernarsenal.compat.cbc;

import rbasamoyai.createbigcannons.CreateBigCannons;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import net.neoforged.bus.api.IEventBus;

public final class CbcCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        ModernArsenal.LOGGER.info("Create Big Cannons integration on ({})", CreateBigCannons.MOD_ID);
    }
}
