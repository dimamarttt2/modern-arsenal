package dev.modernarsenal.optics;

import com.verr1.synaxis.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import dev.modernarsenal.MAConfig;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Optional;

/**
 * Lays the barrel through Kinetic Resistors on its drive shafts: {@link LinkType#RESISTOR_X} turns it about the up of
 * the body the resistor stands on (a cannon mount's yaw, a kinetic turret bearing), {@link LinkType#RESISTOR_Y} raises
 * it (a mount's pitch, a compact mount). Each tick the wanted barrel turn is sent as whole output rpm, the ratio set so
 * the resistor's output is exactly that. How far the barrel turns per output rpm (gearing, mount, polarity) and the
 * ticks before a new speed shows are learned from the barrel's own movement; speeds sent but not seen yet are counted
 * ahead, so the barrel runs at one rate and stops on the target.
 */
public final class ResistorDrive {

    /** Per-resistor state, learned anew after a load. */
    public static final class State {
        /** Whether the sight may have left a ratio on the resistor; true after a load, so the first release zeroes it. */
        boolean held = true;
        /** Barrel turn per tick for one output rpm, radians; 0 until learned. */
        double gain;
        int lag = DEFAULT_LAG;
        /** Output rpm sent, [0] the last tick's. */
        final int[] sent = new int[HISTORY];
        double prevAngle = Double.NaN;
        long prevTick = Long.MIN_VALUE;
        Quaternionf prevBody;
        long startTick = -1;
        boolean resting = true;
        int probing;
        /** Ticks a speed has been sent and the barrel stood. */
        int stalled;
        /** The gain was turned round on a stall and not confirmed yet. */
        boolean flipped;
        boolean latchPending;
        /** Held at a limit: the error it stopped with, so it moves again only once the target comes back in reach. */
        double latchedError = Double.NaN;
    }

    private static final int HISTORY = 8;
    private static final int DEFAULT_LAG = 1;
    private static final double TICK_SECONDS = 1.0 / 20.0;
    private static final double DEADZONE = Math.toRadians(0.05);
    private static final double MIN_MOTION = Math.toRadians(0.01);
    private static final double MIN_PLANE = 0.26;
    private static final double LEARN_WEIGHT = 0.3;
    private static final int PROBE_RPM = 4;
    private static final int PROBE_STEP_TICKS = 10;
    private static final double MAX_RATIO = 2.0;
    private static final int STALL_TICKS = 6;
    private static final double UNLATCH = Math.toRadians(2.0);

    /** The linked resistor, or empty while it is not loaded. */
    public static Optional<KineticResistorBlockEntity> at(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof KineticResistorBlockEntity r
                ? Optional.of(r) : Optional.empty();
    }

    /** One resistor's tick while its station aims: the barrel's turn to the target on its axis, and the drive. */
    public static SightBlockEntity.Axis tick(ServerLevel level, LinkType type, State st, KineticResistorBlockEntity resistor,
                                             OpticsModuleBlockEntity module, Vector3f barrel, Vector3f target) {
        boolean yaw = type == LinkType.RESISTOR_X;
        Quaternionf body = orientation(level, resistor.getBlockPos());
        Quaternionf toBody = new Quaternionf(body).conjugate();
        Vector3f b = toBody.transform(new Vector3f(barrel)).normalize();
        Vector3f t = toBody.transform(new Vector3f(target)).normalize();
        double angle = angle(b, yaw);
        long now = level.getGameTime();
        double moved = now - st.prevTick == 1 && !Double.isNaN(st.prevAngle) ? wrap(angle - st.prevAngle) : Double.NaN;
        st.prevAngle = angle;
        st.prevTick = now;
        learn(level, type, st, resistor, moved, now);
        double drift = drift(st, body, target, yaw, module.gazeMode() == GazeMode.STABILIZED);
        boolean nearAxis = yaw && (plane(b) < MIN_PLANE || plane(t) < MIN_PLANE);
        double goal = angle(t, yaw);
        double e = nearAxis ? Double.NaN : wrap(goal - angle);
        if (module.drives()) steer(level, type, st, resistor, e, drift, Math.toRadians(module.rate(yaw
                ? LinkType.TURRET_BEARING : LinkType.GUN_BEARING)) * TICK_SECONDS, moved, now, angle, goal);
        else release(resistor, st);
        return new SightBlockEntity.Axis(e, st.gain != 0, angle);
    }

    /** Sets the resistor still, once, and forgets the run. */
    public static void release(KineticResistorBlockEntity resistor, State st) {
        if (st.held) {
            resistor.setPlantRatio(0);
            st.held = false;
        }
        push(st, 0);
        st.resting = true;
        st.startTick = -1;
        st.probing = 0;
        st.stalled = 0;
        st.flipped = false;
        st.latchPending = false;
        st.latchedError = Double.NaN;
    }

    public static void releaseAt(ServerLevel level, BlockPos pos, State st) {
        at(level, pos).ifPresent(r -> release(r, st));
    }

    private static void steer(ServerLevel level, LinkType type, State st, KineticResistorBlockEntity resistor, double e,
                              double drift, double rate, double moved, long now, double angle, double goal) {
        unstall(level, type, st, resistor, e);
        int n;
        if (Double.isNaN(e) || !Double.isNaN(st.latchedError)) {
            n = 0;
        } else if (st.gain == 0) {
            // unknown gearing and polarity: a small speed one way, then the other (one way may be into a limit),
            // doubled every second step while nothing moves
            int step = st.probing++ / PROBE_STEP_TICKS;
            n = Math.abs(e) < DEADZONE ? 0
                    : (int) Math.signum(e) * (step % 2 == 0 ? 1 : -1) * (PROBE_RPM << Math.min(5, step / 2));
        } else {
            double inFlight = 0;
            for (int i = 0; i < st.lag; i++) inFlight += st.sent[i];
            double ahead = e + drift * st.lag - inFlight * st.gain;
            st.resting = Math.abs(ahead) < (st.resting ? 2 * DEADZONE : DEADZONE);
            if (st.resting) st.flipped = false;
            double want = (st.resting ? 0 : Math.max(-rate, Math.min(rate, ahead))) + drift;
            n = (int) Math.round(want / st.gain);
        }

        float in = resistor.getTheoreticalSpeed();
        double ratio = Math.abs(in) < 1 || n == 0 ? 0
                : Math.max(-MAX_RATIO, Math.min(MAX_RATIO, (n + 0.5 * Math.signum(n)) / in));
        int out = (int) (in * ratio);
        if (Double.compare(resistor.ratio(), ratio) != 0) resistor.setPlantRatio(ratio);
        st.held = true;
        if (out != 0 && st.sent[0] == 0 && (Double.isNaN(moved) || Math.abs(moved) < MIN_MOTION)) st.startTick = now;
        push(st, out);
        trace(level, type, st, resistor, e, out, angle, goal);
    }

    /**
     * A barrel that stands while a speed is sent is either driven the wrong way into a limit (the gain's sign went
     * stale: a mount reassembled the other way round) or at a limit itself. The sign is turned round once; if the
     * barrel then moves against it, the old sign was right and the axis is held at the limit until the target comes
     * back in reach.
     */
    private static void unstall(ServerLevel level, LinkType type, State st, KineticResistorBlockEntity resistor, double e) {
        if (!Double.isNaN(st.latchedError)) {
            if (Double.isNaN(e) || Math.signum(e) != Math.signum(st.latchedError)
                    || Math.abs(e) < Math.abs(st.latchedError) - UNLATCH) st.latchedError = Double.NaN;
            return;
        }
        boolean latch = st.latchPending;
        if (st.stalled > STALL_TICKS && !st.flipped && st.gain != 0) {
            st.gain = -st.gain;
            st.flipped = true;
            st.stalled = 0;
            ModernArsenal.LOGGER.info("OPTICS_TRACE RESISTOR_STALL_FLIP axis={} resistor={}", type, resistor.getBlockPos());
        } else if (st.stalled > STALL_TICKS && st.gain != 0) {
            latch = true;
        }
        if (!latch || Double.isNaN(e)) return;
        st.latchedError = e;
        st.latchPending = false;
        st.flipped = false;
        st.stalled = 0;
        ModernArsenal.LOGGER.info("OPTICS_TRACE RESISTOR_LIMIT_HOLD axis={} resistor={} errorDeg={}", type,
                resistor.getBlockPos(), round2(Math.toDegrees(e)));
    }

    /**
     * The lag from the first movement after a start from rest; the gain from ticks whose speed had been the same for
     * two ticks before it could show, while the barrel moved (at a mount's limit it stands, and teaches nothing).
     */
    private static void learn(ServerLevel level, LinkType type, State st, KineticResistorBlockEntity resistor,
                              double moved, long now) {
        if (Double.isNaN(moved)) return;
        if (st.startTick >= 0) {
            if (Math.abs(moved) >= MIN_MOTION) {
                st.lag = (int) Math.max(0, Math.min(HISTORY - 2, now - st.startTick - 1));
                st.startTick = -1;
            } else if (now - st.startTick > HISTORY) {
                st.startTick = -1;
            }
        }
        int n = st.sent[st.lag];
        if (n == 0 || n != st.sent[st.lag + 1]) return;
        if (Math.abs(moved) < MIN_MOTION) {
            st.stalled++;
            return;
        }
        st.stalled = 0;
        double sample = moved / n;
        boolean first = st.gain == 0;
        if (!first && Math.signum(sample) != Math.signum(st.gain)) {
            // the barrel went the other way: a flip on a stall was wrong (the stall was a limit), or the sign went stale
            st.latchPending = st.flipped;
            st.flipped = false;
            st.gain = sample;
            ModernArsenal.LOGGER.info("OPTICS_TRACE RESISTOR_SIGN axis={} resistor={} degPerRpmS={}", type,
                    resistor.getBlockPos(), round2(Math.toDegrees(sample) / TICK_SECONDS));
            return;
        }
        if (st.flipped) st.flipped = false;
        st.gain = first ? sample : st.gain + LEARN_WEIGHT * (sample - st.gain);
        if (first) {
            st.probing = 0;
            ModernArsenal.LOGGER.info("OPTICS_TRACE RESISTOR_LEARNED axis={} resistor={} degPerRpmS={} lagTicks={}",
                    type, resistor.getBlockPos(), round2(Math.toDegrees(st.gain) / TICK_SECONDS), st.lag);
        }
    }

    /** How far the target, held still in the world, turned on this axis over the last tick as the body turned. */
    private static double drift(State st, Quaternionf body, Vector3f target, boolean yaw, boolean stabilized) {
        Quaternionf before = st.prevBody;
        st.prevBody = body;
        if (!stabilized || before == null) return 0;
        Vector3f was = new Quaternionf(before).conjugate().transform(new Vector3f(target)).normalize();
        Vector3f is = new Quaternionf(body).conjugate().transform(new Vector3f(target)).normalize();
        return yaw && (plane(was) < MIN_PLANE || plane(is) < MIN_PLANE) ? 0 : wrap(angle(is, yaw) - angle(was, yaw));
    }

    private static void push(State st, int out) {
        System.arraycopy(st.sent, 0, st.sent, 1, HISTORY - 1);
        st.sent[0] = out;
    }

    private static void trace(ServerLevel level, LinkType type, State st, KineticResistorBlockEntity resistor, double e,
                              int out, double angle, double goal) {
        if (!MAConfig.OPTICS_DEBUG_LOGGING.get()
                || level.getGameTime() % Math.max(1, MAConfig.OPTICS_DEBUG_INTERVAL_TICKS.get()) != 0L) return;
        ModernArsenal.LOGGER.info("OPTICS_TRACE RESISTOR axis={} resistor={} errorDeg={} barrelDeg={} goalDeg={} outRpm={} " +
                        "inRpm={} ratio={} degPerRpmS={} lagTicks={} resting={} held={} sent={}",
                type, resistor.getBlockPos(), round2(Math.toDegrees(e)), round2(Math.toDegrees(angle)),
                round2(Math.toDegrees(goal)), out, resistor.getTheoreticalSpeed(),
                round2(resistor.ratio()), round2(Math.toDegrees(st.gain) / TICK_SECONDS), st.lag, st.resting,
                !Double.isNaN(st.latchedError), Arrays.toString(st.sent));
    }

    /** Azimuth about the body's up, or elevation over its horizon. */
    private static double angle(Vector3f v, boolean yaw) {
        return yaw ? Math.atan2(v.x, v.z) : Math.asin(Math.max(-1, Math.min(1, v.y)));
    }

    private static double plane(Vector3f v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }

    private static Quaternionf orientation(ServerLevel level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body == null ? new Quaternionf() : new Quaternionf(body.logicalPose().orientation());
    }

    private static double wrap(double radians) {
        double wrapped = radians % (Math.PI * 2.0);
        if (wrapped <= -Math.PI) wrapped += Math.PI * 2.0;
        if (wrapped > Math.PI) wrapped -= Math.PI * 2.0;
        return wrapped;
    }

    private static double round2(double value) {
        return Double.isFinite(value) ? Math.rint(value * 100.0) / 100.0 : value;
    }

    private ResistorDrive() {}
}
