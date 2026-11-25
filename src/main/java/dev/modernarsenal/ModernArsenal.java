package dev.modernarsenal;

import com.mojang.logging.LogUtils;
import dev.modernarsenal.compat.Integrations;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.synaxis.PlantPorts;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(ModernArsenal.MOD_ID)
public final class ModernArsenal {

    public static final String MOD_ID = "modernarsenal";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ModernArsenal(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.STARTUP, MAConfig.SPEC);
        MARegistries.register(modBus);
        PlantPorts.init(modBus);
        Integrations.load(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
