package dev.modernarsenal.weapons.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.Fittings;
import dev.modernarsenal.weapons.MachineGunProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** The machine guns' models from the resource packs' {@code gun_models/} folders, {@code palette.json} beside them. */
public final class GunModels extends SimpleJsonResourceReloadListener {

    private static final Logger LOG = LogUtils.getLogger();
    static final GunModels INSTANCE = new GunModels();
    private static final ResourceLocation PALETTE = ModernArsenal.id("palette");
    private static Map<String, GunModel> models = Map.of();
    private static int ringColor = 0x5A6440;
    private static Map<Integer, ResourceLocation> textures = Map.of();
    private static Set<Integer> covered = Set.of();
    private static final Map<String, GunModel.Baked> BAKED = new ConcurrentHashMap<>();
    private static final Map<String, List<GunModel.Quad>> RINGS = new ConcurrentHashMap<>();

    private GunModels() {
        super(new Gson(), "gun_models");
    }

    /** The texture of a colour's faces, null for a flat one. */
    static ResourceLocation texture(int color) {
        return textures.get(color);
    }

    /** Whether a material on the mount covers the colour. */
    static boolean covered(int color) {
        return covered.contains(color);
    }

    /** A hatch ring's faces (see {@link GunModel#ring}), in the colour the material covers. */
    public static List<GunModel.Quad> ring(float radius, float from, float to, float width, float height, float step) {
        return RINGS.computeIfAbsent(radius + "@" + from + "@" + to,
                k -> GunModel.ring(radius, from, to, width, height, step, ringColor));
    }

    /** The profile's model, baked for its muzzle and for a mount {@code floorPx} below the pivot; empty when no pack has it. */
    public static Optional<GunModel.Baked> baked(MachineGunProfile p, float floorPx, Fittings fittings) {
        GunModel model = models.get(p.model());
        if (model == null) return Optional.empty();
        float muzzle = p.muzzle() * 16;
        return Optional.of(BAKED.computeIfAbsent(p.model() + "@" + muzzle + "@" + floorPx + "@" + fittings.bits(),
                k -> model.bake(muzzle, floorPx, fittings)));
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        JsonElement paletteJson = files.get(PALETTE);
        if (paletteJson == null) {
            LOG.error("Gun models: no {}", PALETTE);
            return;
        }
        GunModel.Palette palette = GunModel.Palette.parse(paletteJson.getAsJsonObject());
        Map<String, GunModel> loaded = new HashMap<>();
        for (ResourceLocation id : files.keySet()) {
            if (!id.equals(PALETTE)) load(id.getPath(), files, palette, loaded);
        }
        models = Map.copyOf(loaded);
        ringColor = palette.colors().getOrDefault("paint", ringColor);
        textures = palette.textures().entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(e -> palette.colors().get(e.getKey()), Map.Entry::getValue));
        covered = palette.material().stream().map(palette.colors()::get).collect(Collectors.toUnmodifiableSet());
        BAKED.clear();
        RINGS.clear();
        GunMesh.clear();
        LOG.info("Gun models loaded: {}", models.size());
    }

    private static GunModel load(String name, Map<ResourceLocation, JsonElement> files, GunModel.Palette palette,
                                 Map<String, GunModel> loaded) {
        if (loaded.containsKey(name)) return loaded.get(name);
        JsonElement json = files.get(ModernArsenal.id(name));
        if (json == null) throw new IllegalArgumentException("no gun model " + name);
        loaded.put(name, null);
        try {
            GunModel model = GunModel.parse(json.getAsJsonObject(), palette, parent -> {
                GunModel p = load(parent, files, palette, loaded);
                if (p == null) throw new IllegalArgumentException("gun model " + parent + " is its own parent");
                return p;
            });
            loaded.put(name, model);
            return model;
        } catch (RuntimeException e) {
            loaded.remove(name);
            LOG.error("Bad gun model {}: {}", name, e.getMessage());
            return null;
        }
    }
}
