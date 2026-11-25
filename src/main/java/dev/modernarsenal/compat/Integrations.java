package dev.modernarsenal.compat;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.ModernArsenal;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Optional mods. Synaxis, Sable and Create are required and used directly, not through here. */
public final class Integrations {

    private record Entry(String modId, String moduleClass) {}

    private static final String PKG = "dev.modernarsenal.compat.";
    private static final List<Entry> ENTRIES = List.of(
            new Entry("aeronautics", PKG + "aeronautics.AeronauticsCompat"),
            new Entry("createbigcannons", PKG + "cbc.CbcCompat"),
            new Entry("computercraft", PKG + "computercraft.ComputerCraftCompat")
    );

    private static final Set<String> ACTIVE = new LinkedHashSet<>();

    public static void load(IEventBus modBus) {
        List<? extends String> disabled = MAConfig.DISABLED_INTEGRATIONS.get();
        for (Entry entry : ENTRIES) {
            if (!ModList.get().isLoaded(entry.modId()) || disabled.contains(entry.modId())) continue;
            try {
                CompatModule module = (CompatModule) Class.forName(entry.moduleClass())
                        .getDeclaredConstructor().newInstance();
                module.init(modBus);
                ACTIVE.add(entry.modId());
            } catch (ReflectiveOperationException | LinkageError e) {
                ModernArsenal.LOGGER.error("Integration with {} failed to load", entry.modId(), e);
            }
        }
        ModernArsenal.LOGGER.info("Integrations on: {}", ACTIVE);
    }

    public static boolean active(String modId) {
        return ACTIVE.contains(modId);
    }

    private Integrations() {}
}
