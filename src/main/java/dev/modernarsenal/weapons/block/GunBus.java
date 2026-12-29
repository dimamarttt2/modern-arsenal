package dev.modernarsenal.weapons.block;

import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * A machine gun on the Synaxis bus. Angles are the gun's own: degrees from its facing, pitch up. The trigger goes stale
 * like a player's, so {@code fire} is written for as long as it is held; whoever steers the gun by hand comes first.
 */
public final class GunBus {

    /** The operator the bus steers as. */
    private static final UUID BUS = UUID.nameUUIDFromBytes("modernarsenal:bus".getBytes(StandardCharsets.UTF_8));

    /** The angles last written: a port rewritten with the same one, or an unwired one's zero, moves nothing. */
    public static final class Memory {
        private double yaw;
        private double pitch;
    }

    public static List<PortDef> inputs() {
        return List.of(PortDef.input("yaw", SignalType.REAL), PortDef.input("pitch", SignalType.REAL),
                PortDef.input("aim_at", SignalType.VEC3), PortDef.input("fire", SignalType.BOOLEAN));
    }

    public static List<PortDef> outputs() {
        return List.of(PortDef.output("yaw_now", SignalType.REAL), PortDef.output("pitch_now", SignalType.REAL),
                PortDef.output("rounds", SignalType.REAL), PortDef.output("heat", SignalType.REAL),
                PortDef.output("overheated", SignalType.BOOLEAN));
    }

    public static void apply(Gun gun, Memory memory, String name, SignalValue value) {
        if (name.equals("fire")) {
            if (value instanceof SignalValue.Bool held && held.value()) gun.control(BUS, gun.targetYaw(), gun.targetPitch(), true);
            else gun.release(BUS);
        } else if (value instanceof SignalValue.Vec3 v) {
            if (v.x() == 0 && v.y() == 0 && v.z() == 0 || !gun.free(BUS)) return;
            float[] angles = gun.anglesTo(new Vec3(v.x(), v.y(), v.z()));
            if (angles != null && Float.isFinite(angles[0]) && Float.isFinite(angles[1])) gun.setTarget(angles[0], angles[1]);
        } else if (value instanceof SignalValue.Real real && Double.isFinite(real.value())) {
            boolean yaw = name.equals("yaw");
            if (real.value() == (yaw ? memory.yaw : memory.pitch) || !gun.free(BUS)) return;
            if (yaw) memory.yaw = real.value();
            else memory.pitch = real.value();
            gun.setTarget(yaw ? (float) real.value() : gun.targetYaw(), yaw ? gun.targetPitch() : (float) real.value());
        }
    }

    public static SignalValue read(Gun gun, String name) {
        return switch (name) {
            case "yaw_now" -> new SignalValue.Real(Mth.wrapDegrees(gun.yaw(1)));
            case "pitch_now" -> new SignalValue.Real(gun.pitch(1));
            case "rounds" -> new SignalValue.Real(gun.rounds());
            case "heat" -> new SignalValue.Real(gun.heat());
            case "overheated" -> new SignalValue.Bool(gun.overheated());
            default -> null;
        };
    }

    private GunBus() {}
}
