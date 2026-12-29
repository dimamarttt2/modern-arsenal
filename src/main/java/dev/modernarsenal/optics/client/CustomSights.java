package dev.modernarsenal.optics.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.sight.Sight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Sights a channel names by a link: an https address or a local file (relative to {@code <game>/modernarsenal/sights}),
 * either a sight's JSON or a pack zip (tools/sight/store.js). {@code |name} picks a sight of a pack, {@code #sha256}
 * checks the file.
 */
final class CustomSights {

    private static final Logger LOG = LogUtils.getLogger();
    private static final int MAX_FILE = 8 << 20, MAX_ALL = 32 << 20, MAX_FILES = 100;
    /** A link that failed is tried again after this long. */
    private static final long RETRY_MILLIS = 30_000;
    private static final Pattern ENTRY = Pattern.compile("pack\\.json|sights/[a-z0-9_]{1,40}\\.json|(preview|textures)/[a-z0-9_]{1,40}\\.png");

    record Loaded(Sight sight, SightStyle style, Map<String, ResourceLocation> textures) {}

    /** A link being read: {@code sight} once it is there, {@code error} if it failed. */
    private static final class Slot {
        Loaded sight;
        String error;
        long failed;
        /** A local file's last change when it was read, and when that was last looked at. */
        long stamp, looked;
    }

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
        CompletableFuture.supplyAsync(() -> read(link)).whenComplete((files, failure) -> Minecraft.getInstance().execute(() -> {
            try {
                if (failure != null) throw failure;
                fresh.sight = build(files, thermal);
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
        if (loaded != null) loaded.textures().values().forEach(Minecraft.getInstance().getTextureManager()::release);
    }

    private static Path path(String name) {
        return FMLPaths.GAMEDIR.get().resolve("modernarsenal/sights").resolve(name.replace("\"", ""));
    }

    /** The files of the link; a single sight comes as {@code sights/<pick>.json} alone. */
    private static Map<String, byte[]> read(String link) {
        try {
            String[] picked = link.split("\\|", 2);
            String[] summed = picked[0].strip().split("#(?=[0-9a-fA-F]{64}$)", 2);
            byte[] data = summed[0].startsWith("https://") ? download(summed[0])
                    : summed[0].startsWith("builtin:") ? shipped(summed[0].substring(8)) : local(summed[0]);
            if (summed.length > 1 && !summed[1].equalsIgnoreCase(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))))
                throw new IOException("the file differs from the one that was shared");
            Map<String, byte[]> files = data.length > 1 && data[0] == 'P' && data[1] == 'K'
                    ? unzip(data) : new HashMap<>(Map.of("sights/sight.json", data));
            if (picked.length > 1) {
                String name = "sights/" + picked[1].strip() + ".json";
                if (!files.containsKey(name)) throw new IOException("no sight " + picked[1].strip() + " in the pack");
                files.keySet().removeIf(n -> n.startsWith("sights/") && !n.equals(name));
            }
            return files;
        } catch (IOException | NoSuchAlgorithmException | IllegalArgumentException e) {
            throw new IllegalStateException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static byte[] download(String url) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();
        var response = client.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) throw new IOException("the server answers " + response.statusCode());
            return limited(body);
        }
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

    private static byte[] limited(InputStream in) throws IOException {
        byte[] data = in.readNBytes(MAX_FILE + 1);
        if (data.length > MAX_FILE) throw new IOException("the file is larger than 8 MB");
        return data;
    }

    /** Only the paths a pack has, within the size limits; somebody else may have made it. */
    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        int all = 0;
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                if (entry.isDirectory()) continue;
                if (!ENTRY.matcher(entry.getName()).matches() || files.size() >= MAX_FILES) throw new IOException("not a sight pack");
                byte[] data = in.readNBytes(MAX_ALL - all + 1);
                if ((all += data.length) > MAX_ALL) throw new IOException("the pack is too large when unpacked");
                files.put(entry.getName(), data);
            }
        }
        return files;
    }

    /** On the game thread: a pack's thermal or day sight by its name, else the first of its list. */
    private static Loaded build(Map<String, byte[]> files, boolean thermal) throws IOException {
        String name = "sights/" + (thermal ? "thermal" : "day") + ".json";
        if (!files.containsKey(name)) {
            byte[] pack = files.get("pack.json");
            JsonArray list = pack == null ? null : json(pack).getAsJsonArray("sights");
            name = list != null ? "sights/" + list.get(0).getAsString() + ".json"
                    : files.keySet().stream().filter(n -> n.startsWith("sights/")).sorted().findFirst().orElse(name);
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
        return new Loaded(sight, style(sight), textures);
    }

    private static String text(byte[] data) {
        return new String(data, StandardCharsets.UTF_8).replace("\uFEFF", "");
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
                sight.tv(), false, steps, null, java.util.List.of(), null, null, null);
    }

    private CustomSights() {}
}
