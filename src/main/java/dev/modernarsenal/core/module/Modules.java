package dev.modernarsenal.core.module;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorModule;
import dev.modernarsenal.mount.MountModule;
import dev.modernarsenal.optics.OpticsModule;
import dev.modernarsenal.weapons.WeaponsModule;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;

public final class Modules {

    private static final List<MAModule> ALL = List.of(new OpticsModule(), new WeaponsModule(), new ArmorModule(), new MountModule());

    public static void init(IEventBus modBus) {
        List<String> active = new ArrayList<>();
        for (MAModule module : ALL) {
            if (!MAConfig.moduleEnabled(module.id())) continue;
            module.init(modBus);
            if (FMLEnvironment.dist.isClient()) module.initClient(modBus);
            active.add(module.id());
        }
        ModernArsenal.LOGGER.info("Modules on: {}", active);
    }

    private Modules() {}
}
