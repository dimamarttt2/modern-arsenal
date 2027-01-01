package dev.modernarsenal.optics.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.sight.Sight;
import dev.modernarsenal.optics.sight.WarThunderSight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Sights a channel names by a link: an https address or a local file (relative to {@code <game>/modernarsenal/sights}),
 * a sight's JSON, a pack zip (tools/sight/store.js) or a player's sight of War Thunder, as a .blk or a zip with some.
 * {@code |name} picks a sight of a pack, {@code |3,12} sets the magnifications of a .blk, {@code #sha256} checks the file.
 */
final class CustomSights {

    private static final Logger LOG = LogUtils.getLogger();
    /** How long the notes on a War Thunder sight stay on the screen. */
    private static final long NOTES_MILLIS = 15_000;
    private static final String BLK = "blk/";
    private static final int MAX_FILE = 16 << 20, MAX_ALL = 32 << 20, MAX_FILES = 100;
    private static final Pattern ZOOM = Pattern.compile("\\d{1,3}(\\.\\d+)?(\\s*,\\s*\\d{1,3}(\\.\\d+)?){0,11}");
    /** A link that failed is tried again after this long. */
    private static final long RETRY_MILLIS = 30_000;
    private static final Pattern ENTRY = Pattern.compile("pack\\.json|sights/[a-z0-9_]{1,40}\\.json|(preview|textures)/[a-z0-9_]{1,40}\\.png");

    /** @param war a War Thunder sight; @param notes what to tell of it, shown until {@code until} */
    record Loaded(Sight sight, SightStyle style, Map<String, ResourceLocation> textures, boolean war, List<Component> notes, long until) {

        List<Component> shownNotes() {
            return System.currentTimeMillis() < until ? notes : List.of();
        }
    }

    /** A link being read: {@code sight} once it is there, {@code error} if it failed. */
    private static final class Slot {
        Loaded sight;
        String error;
        long failed;
        /** A local file's last change when it was read, and when that was last looked at. */
        long stamp, looked;
    }

    /** @param war the sight itself when it is a War Thunder one */
    private record Ready(Map<String, byte[]> files, @Nullable Loaded war) {}

    private static final Map<String, Slot> CACHE = new HashMap<>();
    private static int textureCount;

    /** The sight of a link, null while it is read or when it cannot be. {@code thermal} picks a pack's thermal one. */
    @Nullable
    static Loaded get(String link, boolean thermal) {
        return link.isBlank() ? null : slot(link.strip(), thermal).sight;
    }

    /** Why there is no sight yet: empty link, loading, or the error. */
    static String status(String link, boolean thermal) {
        if (link.isBlank()) return "no link";
        String error = slot(link.strip(), thermal).error;
        return error == null ? "loading..." : error;
    }

    private static Slot slot(String link, boolean thermal) {
        String key = (thermal ? "t " : "d ") + link;
        Slot slot = CACHE.get(key);
        long now = System.currentTimeMillis(), stamp = slot == null ? stamp(link) : slot.stamp;
        if (slot != null && now - slot.looked >= 1000) {
            slot.looked = now;
            stamp = stamp(link);
        }
        if (slot != null && stamp == slot.stamp && (slot.error == null || now - slot.failed < RETRY_MILLIS)) return slot;
        Slot fresh = new Slot();
        fresh.stamp = stamp;
        fresh.looked = now;
        // an edited file is read again; the old picture stays until the new one is there
        Loaded old = slot == null ? null : slot.sight;
        fresh.sight = old;
        CACHE.put(key, fresh);
        CompletableFuture.supplyAsync(() -> {
            Map<String, byte[]> files = read(link);
            // a drawing of thousands of strokes takes a while: not on the game thread
            return new Ready(files, warThunder(files, zoom(link), thermal));
        }).whenComplete((ready, failure) -> Minecraft.getInstance().execute(() -> {
            try {
                if (failure != null) throw failure;
                fresh.sight = ready.war != null ? ready.war : build(ready.files, thermal);
                release(old);
            } catch (Throwable e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                fresh.sight = null;
                release(old);
                fresh.error = String.valueOf(cause.getMessage());
                fresh.failed = System.currentTimeMillis();
                LOG.warn("Cannot load the sight {}: {}", link, fresh.error);
            }
        }));
        return fresh;
    }

    /** When the local file of a link last changed; 0 for a web address and a file that is not there. */
    private static long stamp(String link) {
        String name = link.split("\\|", 2)[0].strip().split("#(?=[0-9a-fA-F]{64}$)", 2)[0];
        if (name.startsWith("https://") || name.startsWith("builtin:")) return 0;
        try {
            return Files.getLastModifiedTime(path(name)).toMillis();
        } catch (IOException | IllegalArgumentException e) {
            return 0;
        }
    }

    private static void release(@Nullable Loaded loaded) {
        if (loaded == null) return;
        loaded.textures().values().forEach(Minecraft.getInstance().getTextureManager()::release);
        CustomSightDraw.release(loaded.sight());
    }

    private static Path path(String name) {
        return FMLPaths.GAMEDIR.get().resolve("modernarsenal/sights").resolve(name.replace("\"", ""));
    }

    /** The files of the link; a single sight comes as {@code sights/<pick>.json} alone. */
    private static Map<String, byte[]> read(String link) {
        try {
            String[] picked = link.split("\\|");
            String[] summed = picked[0].strip().split("#(?=[0-9a-fA-F]{64}$)", 2);
            byte[] data = summed[0].startsWith("https://") ? SightWeb.get(summed[0]).data()
                    : summed[0].startsWith("builtin:") ? shipped(summed[0].substring(8)) : local(summed[0]);
            if (summed.length > 1 && !summed[1].equalsIgnoreCase(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))))
                throw new IOException("the file differs from the one that was shared");
            Map<String, byte[]> files = data.length > 1 && data[0] == 'P' && data[1] == 'K'
                    ? unzip(data) : new HashMap<>(Map.of(text(data).stripLeading().startsWith("{") ? "sights/sight.json" : BLK + "sight", data));
            for (int i = 1; i < picked.length; i++) {
                String pick = picked[i].strip(), name = "sights/" + pick + ".json", blk = BLK + pick.toLowerCase(Locale.ROOT);
                if (ZOOM.matcher(pick).matches()) continue;
                if (!files.containsKey(name) && !files.containsKey(blk)) throw new IOException("no sight " + pick + " in the pack");
                files.keySet().removeIf(n -> (n.startsWith("sights/") || n.startsWith(BLK)) && !n.equals(name) && !n.equals(blk));
            }
            return files;
        } catch (IOException | NoSuchAlgorithmException | IllegalArgumentException e) {
            throw new IllegalStateException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** The magnifications a link gives a sight that has none of its own, null for the usual ones. */
    @Nullable
    private static double[] zoom(String link) {
        for (String part : link.split("\\|")) {
            if (!ZOOM.matcher(part.strip()).matches()) continue;
            double[] zoom = Arrays.stream(part.split(",")).mapToDouble(z -> Double.parseDouble(z.strip())).sorted().distinct().toArray();
            if (zoom[0] >= 1 && zoom[zoom.length - 1] <= 100) return zoom;
        }
        return null;
    }

    private static byte[] shipped(String name) throws IOException {
        try (InputStream in = CustomSights.class.getResourceAsStream("/assets/modernarsenal/sight_packs/" + name)) {
            if (in == null) throw new IOException("no such file");
            return limited(in);
        }
    }

    private static byte[] local(String name) throws IOException {
        Path file = path(name);
        if (!Files.isRegularFile(file)) throw new IOException("no such file");
        try (InputStream in = Files.newInputStream(file)) {
            return limited(in);
        }
    }

    static byte[] limited(InputStream in) throws IOException {
        byte[] data = in.readNBytes(MAX_FILE + 1);
        if (data.length > MAX_FILE) throw new IOException("the file is larger than 16 MB");
        return data;
    }

    /** The names of the sights a file holds, by which a link picks one; none when it is a single sight. */
    static List<String> variants(byte[] data) throws IOException {
        if (!zipped(data)) return List.of();
        return unzip(data).keySet().stream().filter(n -> n.startsWith(BLK) || n.startsWith("sights/"))
                .map(n -> n.startsWith(BLK) ? n.substring(BLK.length()) : n.substring(7, n.length() - 5)).sorted().toList();
    }

    /** The War Thunder sights of an archive by their names, empty for anything else. */
    static Map<String, byte[]> warSights(byte[] data) {
        Map<String, byte[]> sights = new TreeMap<>();
        if (!zipped(data)) return sights;
        try {
            unzip(data).forEach((name, file) -> {
                if (name.startsWith(BLK)) sights.put(name.substring(BLK.length()), file);
            });
        } catch (IOException e) {
            LOG.warn("Cannot read the archive: {}", e.getMessage());
        }
        return sights;
    }

    private static boolean zipped(byte[] data) {
        return data.length > 1 && data[0] == 'P' && data[1] == 'K';
    }

    /** Only the paths a pack has, or the .blk of a War Thunder archive, within the size limits; somebody else may have made it. */
    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        int all = 0;
        boolean foreign = false, war = false;
        // names in an old code page must not stop it
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.ISO_8859_1)) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                if (entry.isDirectory()) continue;
                if (files.size() >= MAX_FILES) throw new IOException("too many files in the pack");
                byte[] data = in.readNBytes(MAX_ALL - all + 1);
                if ((all += data.length) > MAX_ALL) throw new IOException("the pack is too large when unpacked");
                String name = entry.getName(), blk = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).toLowerCase(Locale.ROOT);
                if (blk.endsWith(".blk")) {
                    files.put(BLK + blk.substring(0, blk.length() - 4), data);
                    war = true;
                } else if (ENTRY.matcher(name).matches()) files.put(name, data);
                else foreign = true;
            }
        }
        if (foreign && !war) throw new IOException("not a sight pack");
        return files;
    }

    @Nullable
    private static Loaded warThunder(Map<String, byte[]> files, @Nullable double[] zoom, boolean thermal) {
        String blk = files.keySet().stream().filter(n -> n.startsWith(BLK)).sorted().findFirst().orElse(null);
        if (blk == null) return null;
        WarThunderSight war = WarThunderSight.convert(text(files.get(blk)), zoom, thermal);
        Sight sight = Sight.parse(war.json());
        LOG.info("War Thunder sight {}: {}, not drawn: {}, figures left out: {}", blk.substring(BLK.length()), war.notes(), war.skipped(), war.dropped());
        return new Loaded(sight, style(sight), Map.of(), true, notes(war), System.currentTimeMillis() + NOTES_MILLIS);
    }

    /** On the game thread: a pack's thermal or day sight by its name, else the first of its list. */
    private static Loaded build(Map<String, byte[]> files, boolean thermal) throws IOException {
        String name = "sights/" + (thermal ? "thermal" : "day") + ".json";
        if (!files.containsKey(name)) {
            byte[] pack = files.get("pack.json");
            JsonArray list = pack == null ? null : json(pack).getAsJsonArray("sights");
            if (list != null) name = "sights/" + list.get(0).getAsString() + ".json";
            // a link that picked one sight leaves only it, whichever channel it is shown in
            if (!files.containsKey(name)) {
                name = files.keySet().stream().filter(n -> n.startsWith("sights/")).sorted().findFirst().orElse(name);
            }
        }
        byte[] json = files.get(name);
        if (json == null) throw new IOException("no sight in the file");
        Sight sight = Sight.parse(text(json));
        Map<String, ResourceLocation> textures = new HashMap<>();
        for (var file : files.entrySet()) {
            if (!file.getKey().startsWith("textures/")) continue;
            ResourceLocation id = ModernArsenal.id("sightpack/" + textureCount++);
            NativeImage image = NativeImage.read(new ByteArrayInputStream(file.getValue()));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            textures.put(file.getKey(), id);
        }
        return new Loaded(sight, style(sight), textures, false, List.of(), 0);
    }

    private static List<Component> notes(WarThunderSight war) {
        List<Component> notes = new ArrayList<>();
        for (String note : war.notes()) notes.add(Component.translatable("optics.modernarsenal.wt." + note));
        if (!war.skipped().isEmpty()) {
            String names = war.skipped().stream().limit(4).map(n -> n.equals("radial")
                    ? Component.translatable("optics.modernarsenal.wt.skipped." + n).getString() : n).collect(Collectors.joining(", "));
            notes.add(Component.translatable("optics.modernarsenal.wt.skipped", war.skipped().size() > 4 ? names + "..." : names));
        }
        if (war.dropped() > 0) notes.add(Component.translatable("optics.modernarsenal.wt.dropped", war.dropped()));
        return notes;
    }

    private static String text(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8).replace("\uFEFF", "");
        // players' files may be in the old Russian code page
        return text.indexOf('\uFFFD') < 0 ? text : new String(data, Charset.forName("windows-1251"));
    }

    private static JsonObject json(byte[] data) {
        return JsonParser.parseString(text(data)).getAsJsonObject();
    }

    /** What the session and the overlay need of the sight: its zoom steps and picture. */
    private static SightStyle style(Sight sight) {
        var steps = sight.zoom().stream()
                .map(z -> new SightStyle.Step(z, 0, true, 1, -1, null, java.util.List.of(), java.util.List.of(), java.util.List.of(),
                        null, java.util.List.of(), java.util.List.of(), 0))
                .toList();
        String picture = sight.picture();
        ResourceLocation vignette = picture.startsWith("round") ? ModernArsenal.id("textures/gui/optics/round_vignette.png") : null;
        float aspect = 0;
        try {
            aspect = Float.parseFloat(picture);
        } catch (NumberFormatException ignored) {
            // a named picture
        }
        return new SightStyle(vignette, aspect, SightStyle.Hud.NONE, new SightStyle.Readout(0, 1, -1), sight.smooth(), false, false,
                sight.look(), false, steps, null, java.util.List.of(), null, null, null);
    }

    private CustomSights() {}
}
