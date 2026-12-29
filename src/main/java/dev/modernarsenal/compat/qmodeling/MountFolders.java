package dev.modernarsenal.compat.qmodeling;

import java.util.ArrayList;
import java.util.List;

/** The folders every mount has: what is in them turns with an axis, everything else stands. They cannot be deleted or renamed. */
public final class MountFolders {

    public static final String YAW = "mount_yaw", PITCH = "mount_pitch";
    static final int COLOR = 0x808080;

    static List<String> of(boolean full) {
        return full ? List.of(YAW, PITCH) : List.of(PITCH);
    }

    public static boolean fixed(String folder) {
        return folder.equals(YAW) || folder.equals(PITCH);
    }

    /** The fixed ones first, then the user's own. */
    static List<String> with(boolean full, List<String> own) {
        List<String> all = new ArrayList<>(of(full));
        own.stream().filter(f -> !all.contains(f)).forEach(all::add);
        return List.copyOf(all);
    }

    private MountFolders() {}
}
