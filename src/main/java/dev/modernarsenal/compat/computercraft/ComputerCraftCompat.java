package dev.modernarsenal.compat.computercraft;

import dan200.computercraft.api.ComputerCraftAPI;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import net.neoforged.bus.api.IEventBus;

public final class ComputerCraftCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        ModernArsenal.LOGGER.info("ComputerCraft integration on ({})", ComputerCraftAPI.MOD_ID);
    }
}
