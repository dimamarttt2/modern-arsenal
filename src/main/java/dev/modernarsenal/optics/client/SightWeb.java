package dev.modernarsenal.optics.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Sight files from the web, with War Thunder Live's posts read as their file, and the links the player keeps. */
final class SightWeb {

    /** @param url what the file is really at: a post's address is replaced by its file's */
    record Download(String url, String name, byte[] data, long at) {}

    /** A link kept at hand. */
    record Link(String name, String url) {}

    private static final Pattern POST = Pattern.compile("https://live\\.warthunder\\.com/post/(\\d+)(/.*)?");
    private static final String LIVE = "https://live.warthunder.com/";
    private static final long KEPT_MILLIS = 600_000;
    /** The last files fetched: each sight of a pack is read from the same one. */
    private static final Map<String, Download> CACHE = new LinkedHashMap<>(8, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Download> eldest) {
            return size() > 6;
        }
    };

    /** Blocks: not for the game thread. */
    static Download get(String link) throws IOException, InterruptedException {
        synchronized (CACHE) {
            Download kept = CACHE.get(link);
            if (kept != null && System.currentTimeMillis() - kept.at < KEPT_MILLIS) return kept;
        }
        String url = link, name = null;
        Matcher post = POST.matcher(link);
        if (post.matches()) {
            JsonObject file = post(post.group(1));
            url = file.get("link").getAsString();
            name = file.get("name").getAsString();
            if (!url.startsWith(LIVE)) throw new IOException("the post's file is elsewhere");
        }
        HttpResponse<InputStream> response = send(HttpRequest.newBuilder(URI.create(url)));
        Download got;
        try (InputStream body = response.body()) {
            if (name == null) {
                String path = response.uri().getPath();
                name = path.substring(path.lastIndexOf('/') + 1);
            }
            got = new Download(url, name, CustomSights.limited(body), System.currentTimeMillis());
        }
        synchronized (CACHE) {
            CACHE.put(link, got);
            CACHE.put(url, got);
        }
        return got;
    }

    private static JsonObject post(String id) throws IOException, InterruptedException {
        var response = send(HttpRequest.newBuilder(URI.create(LIVE + "api/posts/get/"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("lang_group=" + id + "&language=en")));
        try (InputStream body = response.body()) {
            String text = new String(CustomSights.limited(body), StandardCharsets.UTF_8);
            JsonObject file = find(JsonParser.parseString(text).getAsJsonObject());
            if (file == null) throw new IOException("the post has no file");
            return file;
        } catch (RuntimeException e) {
            throw new IOException("War Thunder Live answers something else", e);
        }
    }

    /** The {@code file} object of the answer, wherever it sits. */
    private static JsonObject find(JsonObject at) {
        if (at.get("file") instanceof JsonObject file && file.has("link")) return file;
        for (var entry : at.entrySet()) {
            if (entry.getValue() instanceof JsonObject object && find(object) instanceof JsonObject found) return found;
        }
        return null;
    }

    private static HttpResponse<InputStream> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();
        var response = client.send(request.timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("the server answers " + response.statusCode());
        }
        return response;
    }

    private static Path kept() {
        return FMLPaths.GAMEDIR.get().resolve("modernarsenal/sight_links.txt");
    }

    /** One link a line: its name, a tab, the address. */
    static List<Link> links() {
        List<Link> links = new ArrayList<>();
        try {
            if (Files.isRegularFile(kept())) {
                for (String line : Files.readAllLines(kept())) {
                    String[] parts = line.split("\t", 2);
                    if (parts.length == 2 && parts[1].startsWith("https://")) links.add(new Link(parts[0], parts[1]));
                }
            }
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot read the kept sight links: {}", e.getMessage());
        }
        return links;
    }

    /** Keeps a link, or forgets it when it is kept already. */
    static void toggle(Link link) {
        List<Link> links = links();
        if (!links.removeIf(l -> l.url.equals(link.url))) links.add(link);
        try {
            Files.createDirectories(kept().getParent());
            Files.write(kept(), links.stream().map(l -> l.name + "\t" + l.url).toList());
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot keep the sight link: {}", e.getMessage());
        }
    }

    private SightWeb() {}
}
