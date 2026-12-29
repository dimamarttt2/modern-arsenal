package dev.modernarsenal.optics.binoculars;

import net.minecraft.core.GlobalPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What binoculars last sent to each Luacuit: the lased point and the menu's numbers. Read from any thread. */
final class BinocularsInbox {

    /** {@code target} null when cleared; {@code range} -1 then. The counters step on every send. */
    record Mail(Vec3 target, double range, String targetBy, long targetSeq, List<Double> data, String dataBy, long dataSeq) {
        static final Mail EMPTY = new Mail(null, -1, "", 0, List.of(), "", 0);
    }

    private static final Map<GlobalPos, Mail> MAIL = new ConcurrentHashMap<>();

    static Mail at(GlobalPos pos) {
        return MAIL.getOrDefault(pos, Mail.EMPTY);
    }

    static void target(GlobalPos pos, Vec3 point, double range, String by) {
        MAIL.compute(pos, (k, m) -> {
            Mail o = m == null ? Mail.EMPTY : m;
            return new Mail(point, range, by, o.targetSeq() + 1, o.data(), o.dataBy(), o.dataSeq());
        });
    }

    static void data(GlobalPos pos, List<Double> data, String by) {
        MAIL.compute(pos, (k, m) -> {
            Mail o = m == null ? Mail.EMPTY : m;
            return new Mail(o.target(), o.range(), o.targetBy(), o.targetSeq(), List.copyOf(data), by, o.dataSeq() + 1);
        });
    }

    private BinocularsInbox() {}
}
