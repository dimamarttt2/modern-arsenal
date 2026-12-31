package dev.modernarsenal.optics.client;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The player's own sight files: {@code <game>/modernarsenal/sights} with its folders. Names are relative, with slashes. */
final class SightFiles {

    private static final int DEPTH = 6, MOST = 2000;

    static Path root() {
        return FMLPaths.GAMEDIR.get().resolve("modernarsenal/sights");
    }

    static boolean isSight(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".json") || name.endsWith(".blk") || name.endsWith(".zip");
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

    /** Copies sight files dropped on a menu into a folder; returns the name of the last one, null when none was. */
    static String add(List<Path> dropped, String folder) {
        String last = null;
        for (Path file : dropped) {
            if (!Files.isRegularFile(file) || !isSight(file)) continue;
            try {
                Path to = root().resolve(folder).resolve(file.getFileName().toString());
                Files.createDirectories(to.getParent());
                // a file of the same name stays: it may be on a channel
                if (!Files.exists(to)) Files.copy(file, to);
                last = name(to);
            } catch (IOException e) {
                LogUtils.getLogger().warn("Cannot copy the sight {}: {}", file, e.getMessage());
            }
        }
        return last;
    }

    private SightFiles() {}
}
