package dev.modernarsenal.optics.client;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** The player's own sight files: {@code <game>/modernarsenal/sights} with its folders. Names are relative, with slashes. */
final class SightFiles {

    private static final int DEPTH = 6, MOST = 2000;

    static Path root() {
        return FMLPaths.GAMEDIR.get().resolve("modernarsenal/sights");
    }

    /** The link is a file of the sights folder: a web address is no path at all. */
    static boolean has(String link) {
        try {
            return Files.isRegularFile(root().resolve(link.split("\\|")[0].strip()));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    static boolean isSight(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".json") || name.endsWith(".blk") || name.endsWith(".zip");
    }

    /** The system's own window to choose a sight file, off the game thread; null when it was closed. */
    static CompletableFuture<Path> ask(String title, String kinds) {
        CompletableFuture<Path> chosen = new CompletableFuture<>();
        Thread thread = new Thread(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(3);
                for (String kind : List.of("*.json", "*.blk", "*.zip")) filters.put(stack.UTF8(kind));
                String file = TinyFileDialogs.tinyfd_openFileDialog(title, null, filters.flip(), kinds, false);
                chosen.complete(file == null ? null : Path.of(file));
            } catch (Throwable e) {
                chosen.completeExceptionally(e);
            }
        }, "Modern Arsenal file dialog");
        thread.setDaemon(true);
        thread.start();
        return chosen;
    }

    /** A file's name in links: relative inside the sights folder, whole outside it. */
    static String link(Path file) {
        return file.startsWith(root()) ? name(file) : file.toString().replace('\\', '/');
    }

    private static String name(Path path) {
        return root().relativize(path).toString().replace('\\', '/');
    }

    /** Folders, then sight files, of one folder. */
    static List<String> folders(String folder) {
        return list(folder, 1, true);
    }

    static List<String> files(String folder) {
        return list(folder, 1, false);
    }

    /** Every sight file, from all folders. */
    static List<String> all() {
        return list("", DEPTH, false);
    }

    private static List<String> list(String folder, int depth, boolean folders) {
        Path at = root().resolve(folder);
        if (!Files.isDirectory(at)) return List.of();
        try (Stream<Path> found = Files.walk(at, depth)) {
            return found.filter(p -> !p.equals(at) && (folders ? Files.isDirectory(p) : Files.isRegularFile(p) && isSight(p)))
                    .limit(MOST).map(SightFiles::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException | UncheckedIOException e) {
            LogUtils.getLogger().warn("Cannot read the sights folder {}: {}", at, e.getMessage());
            return List.of();
        }
    }

    /** Copies sight files into a folder; returns the name of the last one, null when none was. */
    static String add(List<Path> dropped, String folder) {
        String last = null;
        for (Path file : dropped) {
            if (!Files.isRegularFile(file) || !isSight(file)) continue;
            try {
                Path to = free(root().resolve(folder), file);
                Files.createDirectories(to.getParent());
                if (!Files.exists(to)) Files.copy(file, to);
                last = name(to);
            } catch (IOException e) {
                LogUtils.getLogger().warn("Cannot copy the sight {}: {}", file, e.getMessage());
            }
        }
        return last;
    }

    /** Where a copy goes: a different file of the same name stays, it may be on a channel. */
    private static Path free(Path folder, Path file) throws IOException {
        // a link splits at the bar
        String name = file.getFileName().toString().replace('|', '_');
        int dot = name.lastIndexOf('.');
        Path to = folder.resolve(name);
        for (int i = 2; Files.exists(to) && (!Files.isRegularFile(to) || Files.mismatch(file, to) >= 0); i++) {
            to = folder.resolve(name.substring(0, dot) + "_" + i + name.substring(dot));
        }
        return to;
    }

    private SightFiles() {}
}
