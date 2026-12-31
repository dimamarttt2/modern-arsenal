package dev.modernarsenal;

import com.mojang.logging.LogUtils;
import dev.modernarsenal.fx.Blast;
import dev.modernarsenal.compat.Integrations;
import dev.modernarsenal.optics.ballistics.FarShells;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.navy.Navy;
import dev.modernarsenal.core.module.Modules;
import dev.modernarsenal.client.ItemTooltips;
import dev.modernarsenal.client.StationClicks;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.synaxis.PlantPorts;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(ModernArsenal.MOD_ID)
public final class ModernArsenal {

    public static final String MOD_ID = "modernarsenal";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ModernArsenal(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.STARTUP, MAConfig.SPEC);
        container.registerConfig(ModConfig.Type.SERVER, MAConfig.SERVER_SPEC);
        MARegistries.register(modBus);
        PlantPorts.init(modBus);
        if (FMLEnvironment.dist.isClient()) {
            StationClicks.init();
            ItemTooltips.init(modBus);
        }
        SettingsPacket.init(modBus);
        OffsetFeature.init(modBus);
        Modules.init(modBus);
        FarShells.init(modBus);
        Atgm.init(modBus);
        Navy.init(modBus);
        Blast.init(modBus);
        Integrations.load(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
