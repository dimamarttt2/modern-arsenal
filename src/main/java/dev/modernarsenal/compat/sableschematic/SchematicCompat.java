package dev.modernarsenal.compat.sableschematic;

import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLaunchers;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.Navy;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/** Sable schematics (sable_schematic_api): the links of sights and optics channels and the Luacuit cables move with the bodies. */
public final class SchematicCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() -> {
            SableBlueprintMapperRegistry.register(OpticsRegistries.SIGHT_BE.get(),
                    new LinkMapper(SightBlockEntity::remapLinks));
            SableBlueprintMapperRegistry.register(AtgmLaunchers.LAUNCHER_BE.get(),
                    new LinkMapper((tag, map) -> AtgmLauncherBlockEntity.remapLinks(tag, map::map)));
            LinkMapper module = new LinkMapper(OpticsModuleBlockEntity::remapLinks);
            SableBlueprintMapperRegistry.register(OpticsRegistries.OPTICS_MODULE_BE.get(), module);
            SableBlueprintMapperRegistry.register(WeaponsRegistries.WEAPON_STATION_BE.get(), module);
            SableBlueprintMapperRegistry.register(Navy.MONITOR_BE.get(), new LinkMapper(MonitorBlockEntity::remapLinks));
            if (LuacuitCables.enabled()) SableBlueprintEventRegistry.register(new CableEvent());
        }));
    }
}
