package dev.modernarsenal.compat.computercraft;

import dev.modernarsenal.weapons.atgm.launcher.AtgmLaunchers;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.computercraft.computer.BusAPI;
import dev.modernarsenal.compat.computercraft.computer.CableAPI;
import dev.modernarsenal.compat.computercraft.computer.PhysAPI;
import dev.modernarsenal.compat.computercraft.luacuit.CcPeripherals;
import dev.modernarsenal.compat.computercraft.luacuit.PeripheralExtension;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.binoculars.Binoculars;
import dev.modernarsenal.synaxis.cable.Cables;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public final class ComputerCraftCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(PeripheralCapability.get(),
                OpticsRegistries.SIGHT_BE.get(), (sight, side) -> new SightPeripheral(sight)));
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(PeripheralCapability.get(),
                AtgmLaunchers.LAUNCHER_BE.get(), (mount, side) -> new AtgmLauncherPeripheral(mount)));
        Cables.init(modBus, CcPeripherals::type, CcPeripherals::host);
        PeripheralExtension.register();
        Binoculars.registerComputers(new BinocularsComputers());
        ComputerCraftAPI.registerAPIFactory(BusAPI::new);
        ComputerCraftAPI.registerAPIFactory(PhysAPI::new);
        ComputerCraftAPI.registerAPIFactory(CableAPI::new);
        ModernArsenal.LOGGER.info("ComputerCraft integration on ({})", ComputerCraftAPI.MOD_ID);
    }
}
