package dev.modernarsenal.optics.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.SightReticle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.util.HashMap;
import java.util.Map;

/** The sights' looks, loaded from the resource packs' {@code sights/} folders. */
public final class SightStyles extends SimpleJsonResourceReloadListener {

    private static final Logger LOG = LogUtils.getLogger();
    static final SightStyles INSTANCE = new SightStyles();
    private static Map<ResourceLocation, SightStyle> styles = Map.of();

    private SightStyles() {
        super(new Gson(), "sights");
    }

    public static SightStyle get(SightReticle reticle) {
        return styles.getOrDefault(ModernArsenal.id(reticle.id()), SightStyle.FALLBACK);
    }

    /** A sight by its file id, or none when no pack has it. */
    public static java.util.Optional<SightStyle> get(ResourceLocation id) {
        return java.util.Optional.ofNullable(styles.get(id));
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, SightStyle> loaded = new HashMap<>();
        files.forEach((id, json) -> {
            try {
                loaded.put(id, SightStyle.parse(json.getAsJsonObject()));
            } catch (RuntimeException e) {
                LOG.error("Bad sight {}: {}", id, e.getMessage());
            }
        });
        styles = Map.copyOf(loaded);
        LOG.info("Sights loaded: {}", styles.size());
    }
}
