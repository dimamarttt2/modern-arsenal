package dev.modernarsenal.optics;

import com.verr1.synaxis.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import com.verr1.synaxis.foundation.physics.control.motor.DynamicMotorDriveBackend;
import dev.modernarsenal.MAConfig;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives the turret and gun bearings (Synaxis motors) so the barrel meets the gaze; resistors on kinetic drives
 * go through {@link ResistorDrive}, each axis by whichever it has.
 * Each bearing runs as a joint servo in angle mode; a reference moves toward the goal at a constant rate
 * and the servo follows it. The motor's own settings are saved on the first command and restored on release.
 */
public final class TurretDrive {

    /** Settings of the motor before the sight took it over. */
    record Saved(DynamicMotorDriveBackend backend, boolean angleMode, double gainP, double gainD, double target) {

        static Saved of(AbstractDynamicMotorBlockEntity motor) {
            return new Saved(motor.driveBackend(), motor.angleMode(), motor.jointGainP(), motor.jointGainD(), motor.target());
        }

        void restore(AbstractDynamicMotorBlockEntity motor) {
            if (motor.driveBackend() != backend) motor.setDriveBackend(backend);
            if (motor.angleMode() != angleMode) motor.setAngleMode(angleMode);
            motor.setJointGainP(gainP);
            motor.setJointGainD(gainD);
            // an old absolute angle would swing the turret back, so angle mode holds where it stands
            motor.setTarget(angleMode ? motor.currentAngle() : target);
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("backend", backend.name());
            tag.putBoolean("angleMode", angleMode);
            tag.putDouble("gainP", gainP);
            tag.putDouble("gainD", gainD);
            tag.putDouble("target", target);
            return tag;
        }

        static Saved load(CompoundTag tag) {
            DynamicMotorDriveBackend backend;
            try {
                backend = DynamicMotorDriveBackend.valueOf(tag.getString("backend"));
            } catch (IllegalArgumentException e) {
                return null;
            }
            return new Saved(backend, tag.getBoolean("angleMode"), tag.getDouble("gainP"), tag.getDouble("gainD"),
                    tag.getDouble("target"));
        }
    }

    /** Per-axis state. Only the saved motor settings and their bearing are persisted. */
    public static final class State {
        private final Runnable dirty;
        BlockPos bearing;
        Saved saved;
        /** A motor's angle runs right-handed about its axis: +1 unless its movements prove otherwise. */
        double sign = 1.0;
        boolean signKnown = true;
        double doubt;
        Vector3f prevBarrel;
        /** Orientation of the body the bearing stands on at the last tick, for the stabilizer. */
        Quaternionf prevBody;
        double prevJoint = Double.NaN;
        double prevStep;
        long prevTick = Long.MIN_VALUE;
        double ref = Double.NaN;
        double refRate;
        /** Extra joint angle sent past the goal, radians: it holds the load that stops the barrel short. */
        double trim;
        /** The joint at the last trim, radians. */
        double trimAngle = Double.NaN;
        double lastTarget = Double.NaN;
        double bestError = Double.MAX_VALUE;
        int stalled;
        boolean latched;
        double latchedError;
        /** Joint travel the barrel did not answer, radians; past the limit the drive holds until the barrel moves again. */
        double blind;
        boolean lost;

        /** {@code dirty} marks the owner for saving when the persisted part changes. */
        public State(Runnable dirty) {
            this.dirty = dirty;
        }

        void resetRun() {
            ref = Double.NaN;
            refRate = 0.0;
            trim = 0.0;
            trimAngle = Double.NaN;
            lastTarget = Double.NaN;
            bestError = Double.MAX_VALUE;
            stalled = 0;
            latched = false;
        }

        /** A different bearing: everything learned about the old one is void. */
        void rebind(BlockPos pos) {
            bearing = pos;
            sign = 1.0;
            signKnown = true;
            doubt = 0.0;
            prevBarrel = null;
            prevJoint = Double.NaN;
            prevStep = 0.0;
            prevBody = null;
            blind = 0.0;
            lost = false;
            resetRun();
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (bearing != null && saved != null) {
                tag.putLong("bearing", bearing.asLong());
                tag.put("saved", saved.save());
            }
            return tag;
        }

        public BlockPos bearing() {
            return bearing;
        }

        public void load(CompoundTag tag) {
            if (tag.contains("bearing") && tag.contains("saved")) {
                bearing = BlockPos.of(tag.getLong("bearing"));
                saved = Saved.load(tag.getCompound("saved"));
            }
        }
    }

    private static final double TICK_SECONDS = 1.0 / 20.0;
    private static final double DEADZONE = Math.toRadians(0.004);
    /** Within this of the goal the reference is put on it, not run to it. */
    private static final double SETTLE = Math.toRadians(3.0);
    /** Share of the remaining error taken per tick inside {@link #SETTLE}. */
    private static final double SETTLE_GAIN = 0.35;
    /** The trim grows by this share of the error a second, only while the joint all but stands, radians a second. */
    private static final double TRIM_GAIN = 1.0;
    private static final double TRIM_STILL = Math.toRadians(1.0);
    private static final double TRIM_MIN_ERROR = Math.toRadians(0.01);
    /** Past the goal by more than this the trim is too much and bleeds off. */
    private static final double TRIM_OVERSHOOT = Math.toRadians(0.03);
    private static final double TRIM_BLEED = 0.9;
    private static final double TRIM_FADE = 0.8;
    /** A barrel jammed for good is pushed no harder than by this much trim. */
    private static final double TRIM_MAX = Math.toRadians(3.0);
    /** Joint turn against the known polarity, net of the turn that agrees with it, that turns the polarity round. */
    private static final double FLIP_EVIDENCE = Math.toRadians(25.0);
    private static final double MIN_MOTION = Math.toRadians(0.15);
    /** The barrel's offset from a bearing is only laid for from this far: closer, the point itself jumps about. */
    private static final double OFFSET_MIN_RANGE = 16.0;
    /** A correction for the offset larger than this is a bad point, not an offset: the plain turn stands. */
    private static final double OFFSET_MAX_CORRECTION = Math.toRadians(3.0);
    /** Closer than this to the bearing axis (sin of ~15 deg) the angle about it means nothing: the axis holds. */
    private static final double MIN_PLANE = 0.26;
    /** Polarity is only learned from movements well clear of the axis. */
    private static final double LEARN_PLANE = 0.5;
    private static final double TARGET_DEADBAND = Math.toRadians(0.002);
    private static final double MAX_LEAD = Math.toRadians(30.0);
    private static final double PROGRESS = Math.toRadians(0.25);
    private static final double REGRESS = Math.toRadians(2.0);
    private static final double UNLATCH = Math.toRadians(3.0);
    private static final double STALL_MIN_ERROR = Math.toRadians(4.0);
    private static final int STALL_TICKS = 100;
    private static final double BLIND_LIMIT = Math.toRadians(45.0);

    /**
     * The station looked through aims at its crosshair; the stations of its gaze group (1-4) aim with it at the same
     * point, each with its own barrel and ballistics. A station set not to drive turns nothing and only reports its aim.
     * A bearing or resistor linked to several stations is driven by one of them a tick, the one looked through first,
     * and the idle stations let go before the others take hold. Where two sights share a drive, the one someone aims with
     * has it, and one that follows a monitor's order lets go first.
     */
    public static void tick(ServerLevel level, SightBlockEntity sight) {
        Optional<SightBlockEntity.Gaze> gaze = sight.freshGaze(level.getGameTime());
        OpticsModuleBlockEntity looked = gaze.flatMap(g -> sight.station(g.module()))
                .flatMap(s -> s.settings(level)).orElse(null);
        Vec3 point = looked == null ? null : looked.crosshair(gaze.get());
        List<SightBlockEntity.Station> active = new ArrayList<>();
        for (SightBlockEntity.Station station : sight.stations()) {
            station.dropUnlinked(level);
            OpticsModuleBlockEntity module = station.settings(level).orElse(null);
            if (module != null && looked != null && (module == looked || sight.together(looked, module))) {
                if (module == looked) active.addFirst(station);
                else active.add(station);
                continue;
            }
            for (LinkType type : BEARINGS) {
                for (BlockPos pos : station.parts(type)) {
                    State st = station.drive(pos);
                    motor(level, pos, st).ifPresent(m -> release(m, st));
                }
            }
            for (LinkType type : RESISTORS) {
                for (BlockPos pos : station.parts(type)) {
                    ResistorDrive.State st = station.resistor(pos);
                    ResistorDrive.at(level, pos).ifPresent(r -> ResistorDrive.release(r, st));
                }
            }
            station.aim(SightBlockEntity.Aim.IDLE);
        }

        boolean ordered = sight.ordered();
        Set<BlockPos> driven = new HashSet<>();
        // one block, both axes
        List<Set<BlockPos>> mounts = List.of(new HashSet<>(), new HashSet<>());
        for (SightBlockEntity.Station station : active) {
            OpticsModuleBlockEntity module = station.settings(level).orElseThrow();
            boolean leads = module == looked;
            Vector3f barrel = module.barrel();
            Vector3f target = leads || !looked.ranged() ? module.aimDirection(gaze.get()) : module.aimAt(point, looked.targetMotion());
            Line line = line(module, target, point);
            // every bearing of a type lays the same barrel; the first one's aim is the station's report
            SightBlockEntity.Axis[] aims = {SightBlockEntity.Axis.NONE, SightBlockEntity.Axis.NONE};
            // with several guns on their own elevation drives only the chosen one's is laid; the others stay put
            List<BlockPos> laying = module.layingGunBearings();
            for (int i = 0; i < BEARINGS.length; i++) {
                LinkType type = BEARINGS[i];
                for (BlockPos pos : station.parts(type)) {
                    Mount mount = level.hasChunkAt(pos) ? Mount.at(level, pos).orElse(null) : null;
                    boolean yields = module.drives() && yields(level, pos, sight, ordered);
                    if (mount != null) {
                        if (yields || module.batteryTakes(mount) || !mounts.get(i).add(pos)) continue;
                        SightBlockEntity.Axis aim = axis(type, mount, module, target, type == LinkType.TURRET_BEARING || laying.contains(pos));
                        if (aims[i] == SightBlockEntity.Axis.NONE) aims[i] = aim;
                        continue;
                    }
                    if (!driven.add(pos)) continue;
                    State st = station.drive(pos);
                    Optional<AbstractDynamicMotorBlockEntity> motor = motor(level, pos, st);
                    if (motor.isEmpty()) continue;
                    if (yields) {
                        if (ordered) release(motor.get(), st);
                        continue;
                    }
                    if (type == LinkType.GUN_BEARING && !laying.contains(pos)) {
                        if (module.drives()) stand(level, motor.get(), st);
                        else release(motor.get(), st);
                        continue;
                    }
                    SightBlockEntity.Axis aim = axis(level, sight, type, st, motor.get(), module, barrel, target, line);
                    if (aims[i] == SightBlockEntity.Axis.NONE) aims[i] = aim;
                }
                for (BlockPos pos : station.parts(RESISTORS[i])) {
                    if (!driven.add(pos)) continue;
                    Optional<KineticResistorBlockEntity> resistor = ResistorDrive.at(level, pos);
                    if (resistor.isEmpty()) continue;
                    if (module.drives() && yields(level, pos, sight, ordered)) {
                        if (ordered) ResistorDrive.release(resistor.get(), station.resistor(pos));
                        continue;
                    }
                    SightBlockEntity.Axis aim = ResistorDrive.tick(level, RESISTORS[i], station.resistor(pos),
                            resistor.get(), module, barrel, target);
                    if (aims[i] == SightBlockEntity.Axis.NONE) aims[i] = aim;
                }
            }
            station.aim(new SightBlockEntity.Aim(leads, point, target, barrel, aims[0], aims[1]));
        }
    }

    /** The tick a drive was last asked for by a sight someone aims with, and by one on a monitor's order. */
    private static final Map<Key, Long> GUNNER = new ConcurrentHashMap<>();
    private record Held(BlockPos sight, long tick) {}

    private static final Map<Key, Held> ORDERED = new ConcurrentHashMap<>();

    /** Whether the drive is left to another sight this tick; the gunner's waits until the other one has let go. */
    public static boolean yields(ServerLevel level, BlockPos pos, SightBlockEntity sight, boolean ordered) {
        Key key = new Key(level.dimension(), pos.immutable());
        long now = level.getGameTime();
        if (ordered) {
            if (gunnerHas(level, pos)) return true;
            ORDERED.put(key, new Held(sight.getBlockPos(), now));
            return false;
        }
        GUNNER.put(key, now);
        Held held = ORDERED.get(key);
        return held != null && !held.sight.equals(sight.getBlockPos()) && now - held.tick <= 1;
    }

    public static boolean gunnerHas(ServerLevel level, BlockPos pos) {
        Long tick = GUNNER.get(new Key(level.dimension(), pos));
        return tick != null && level.getGameTime() - tick <= 1;
    }

    private static final LinkType[] BEARINGS = {LinkType.TURRET_BEARING, LinkType.GUN_BEARING};
    /** Kinetic drives of the same two axes, through resistors. */
    private static final LinkType[] RESISTORS = {LinkType.RESISTOR_X, LinkType.RESISTOR_Y};

    /** The linked bearing's motor, or empty while it is not loaded. */
    private static Optional<AbstractDynamicMotorBlockEntity> motor(ServerLevel level, BlockPos pos, State st) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof AbstractDynamicMotorBlockEntity motor)) {
            return Optional.empty();
        }
        if (!pos.equals(st.bearing)) st.rebind(pos);
        return Optional.of(motor);
    }

    /**
     * One bearing: the joint turn that lays the barrel about its axis (NaN near the axis), and, when the station
     * drives, the motor steered there. Polarity is learned either way, from whoever turns the bearing.
     */
    private static SightBlockEntity.Axis axis(ServerLevel level, SightBlockEntity sight, LinkType type, State st,
                                              AbstractDynamicMotorBlockEntity motor, OpticsModuleBlockEntity module,
                                              Vector3f barrel, Vector3f target, Line line) {
        boolean drives = module.drives();
        if (drives) STATION_DRIVEN.put(new Key(level.dimension(), motor.getBlockPos()), level.getGameTime());
        Source src = new Source(sight.getBlockPos(), module.getBlockPos(), sight.gazeAgeTicks(level.getGameTime()));
        double e = lay(level, src, type, st, motor, drives, module.gazeMode() == GazeMode.STABILIZED,
                module.rate(type), barrel, target, line);
        return new SightBlockEntity.Axis(st.sign * e, st.signKnown, motor.currentAngle());
    }

    /** One axis of a mount, which knows how the weapon stands on it and needs no feedback from the barrel. */
    private static SightBlockEntity.Axis axis(LinkType type, Mount mount, OpticsModuleBlockEntity module,
                                              Vector3f target, boolean lays) {
        boolean turret = type == LinkType.TURRET_BEARING;
        if (!mount.assembled() || turret && !mount.full) return SightBlockEntity.Axis.NONE;
        double turn = mount.lay(turret, module.selectedCannon().orElse(null), target, module.drives() && lays, module.rate(type),
                module.gazeMode() == GazeMode.STABILIZED);
        return new SightBlockEntity.Axis(turn, true, Math.toRadians(turret ? mount.yaw(1) : mount.pitch(1)));
    }

    /** Who lays a bearing, for the trace: a sight station, or a script (no sight, the bearing itself as module). */
    private record Source(BlockPos sight, BlockPos module, long gazeAgeTicks) {}

    /** The shared loop of one bearing; returns the error about its axis, right-handed in the world, NaN near the axis. */
    private static double lay(ServerLevel level, Source src, LinkType type, State st, AbstractDynamicMotorBlockEntity motor,
                              boolean drives, boolean stabilized, double rateDegrees, Vector3f barrel, Vector3f target,
                              Line line) {
        if (drives) take(motor, st, type == LinkType.GUN_BEARING);
        else release(motor, st);
        Vector3f axis = toWorld(level, motor.getBlockPos(), direction(motor.renderAxis()));
        double angle = motor.currentAngle();
        double barrelPlane = planeLength(axis, barrel);
        double targetPlane = planeLength(axis, target);
        if (barrelPlane >= MIN_PLANE) checkFeedback(level, st, direction(motor.renderAxis()).normalize(),
                toLocal(level, motor.getBlockPos(), barrel), angle);
        if (barrelPlane >= LEARN_PLANE) learnPolarity(level, src, type, st, direction(motor.renderAxis()).normalize(),
                toLocal(level, motor.getBlockPos(), barrel), angle);
        boolean nearAxis = barrelPlane < MIN_PLANE || targetPlane < MIN_PLANE;
        double e = nearAxis ? Double.NaN : AimMath.signedAngle(axis, barrel, target).orElse(0F);
        if (!nearAxis && line != null && type == LinkType.TURRET_BEARING) e = offsetTurn(level, motor.getBlockPos(), axis, barrel, line, e);
        double hold = bodyTurn(level, st, motor, target, stabilized);
        if (drives) steer(level, src, type, st, motor, barrel, target, axis, angle, e, rateDegrees, hold);
        if (drives && stabilized && !Double.isNaN(st.ref)) {
            SubstepStabilizer.hold(level, motor, st.lastTarget, st.sign, direction(motor.renderAxis()), target);
        } else {
            SubstepStabilizer.drop(level, motor.getBlockPos());
        }
        return e;
    }

    private record Key(ResourceKey<Level> dimension, BlockPos pos) {}

    /** A bearing a script lays, and the game tick of its last call. */
    private static final class Scripted {
        final State st = new State(() -> {});
        long lastCall;
    }

    /** Game tick each bearing was last driven by a sight station: the station outranks a script. */
    private static final Map<Key, Long> STATION_DRIVEN = new ConcurrentHashMap<>();
    private static final Map<Key, Scripted> SCRIPTED = new ConcurrentHashMap<>();
    /** A script bearing not laid for this many ticks goes back to its own settings. */
    private static final long SCRIPT_TIMEOUT = 20L;

    /**
     * One drive step for a bearing a script lays: turns the Synaxis motor at {@code bearing} so that {@code barrel}
     * (the gun's live world axis) comes onto {@code target} (world direction), with the station's loop and stabilized.
     * Call once a server tick on the server thread while the script lays it. Returns the remaining error about the
     * bearing's world axis in radians, right-handed; NaN near the axis, when no motor is there, or when a sight
     * station drives this bearing (the station wins).
     */
    public static double scriptLay(ServerLevel level, BlockPos bearing, Vec3 barrel, Vec3 target) {
        Key key = new Key(level.dimension(), bearing.immutable());
        Long station = STATION_DRIVEN.get(key);
        if (station != null && level.getGameTime() - station <= 1L) {
            SCRIPTED.remove(key);
            return Double.NaN;
        }
        if (barrel.lengthSqr() < 1.0e-12 || target.lengthSqr() < 1.0e-12) return Double.NaN;
        Scripted s = SCRIPTED.computeIfAbsent(key, k -> new Scripted());
        s.lastCall = level.getGameTime();
        Optional<AbstractDynamicMotorBlockEntity> motor = motor(level, key.pos(), s.st);
        if (motor.isEmpty()) return Double.NaN;
        Vector3f axis = toWorld(level, key.pos(), direction(motor.get().renderAxis()));
        LinkType type = Math.abs(axis.y) < 0.7f ? LinkType.GUN_BEARING : LinkType.TURRET_BEARING;
        return lay(level, new Source(null, key.pos(), 0L), type, s.st, motor.get(), true, true,
                type == LinkType.TURRET_BEARING ? OpticsModuleBlockEntity.DEFAULT_YAW_RATE
                        : OpticsModuleBlockEntity.DEFAULT_PITCH_RATE,
                new Vector3f((float) barrel.x, (float) barrel.y, (float) barrel.z).normalize(),
                new Vector3f((float) target.x, (float) target.y, (float) target.z).normalize(), null);
    }

    /** Hands a script's bearing back to its own settings. */
    public static void scriptRelease(ServerLevel level, BlockPos bearing) {
        Scripted s = SCRIPTED.remove(new Key(level.dimension(), bearing.immutable()));
        if (s != null) releaseAt(level, s.st);
    }

    /** Lets go of script bearings whose script stopped laying them, and forgets old station marks. */
    static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            long now = level.getGameTime();
            SCRIPTED.forEach((key, s) -> {
                if (key.dimension().equals(level.dimension()) && now - s.lastCall > SCRIPT_TIMEOUT) {
                    scriptRelease(level, key.pos());
                }
            });
            GUNNER.entrySet().removeIf(e -> e.getKey().dimension().equals(level.dimension()) && now - e.getValue() > SCRIPT_TIMEOUT);
            ORDERED.entrySet().removeIf(e -> e.getKey().dimension().equals(level.dimension()) && now - e.getValue().tick > SCRIPT_TIMEOUT);
            STATION_DRIVEN.entrySet().removeIf(e -> e.getKey().dimension().equals(level.dimension())
                    && now - e.getValue() > SCRIPT_TIMEOUT);
        }
    }

    private static void steer(ServerLevel level, Source sight, LinkType type, State st,
                              AbstractDynamicMotorBlockEntity motor, Vector3f barrel,
                              Vector3f target, Vector3f axis, double angle, double e, double rateDegrees,
                              double hold) {
        if (Double.isNaN(e)) {
            hold(motor, st, angle);
            trace(level, sight, type, st, "NEAR_AXIS_HOLD", motor, target, axis, barrel, Double.NaN, false);
            return;
        }

        if (st.lost) {
            hold(motor, st, angle);
            trace(level, sight, type, st, "NO_FEEDBACK_HOLD", motor, target, axis, barrel, e, false);
            return;
        }

        if (st.latched) {
            if (Math.abs(e - st.latchedError) < UNLATCH) {
                hold(motor, st, angle);
                trace(level, sight, type, st, "STALL_LATCH_HOLD", motor, target, axis, barrel, e, false);
                return;
            }
            st.resetRun();
        }

        if (type == LinkType.TURRET_BEARING) trim(st, angle, st.sign * e);
        double goal = angle + st.sign * e;
        if (Math.abs(e) <= DEADZONE) {
            st.bestError = Double.MAX_VALUE;
            st.stalled = 0;
            st.ref = goal;
            st.refRate = 0.0;
            send(motor, st, angle, goal + st.trim);
            trace(level, sight, type, st, "IN_DEADZONE_HOLD", motor, target, axis, barrel, e, false);
            return;
        }

        if (Math.abs(e) < STALL_MIN_ERROR) {
            st.bestError = Double.MAX_VALUE;
            st.stalled = 0;
        } else if (stalled(st, Math.abs(e))) {
            st.latched = true;
            st.latchedError = e;
            hold(motor, st, angle);
            trace(level, sight, type, st, "NO_PROGRESS_LATCH", motor, target, axis, barrel, e, true);
            return;
        }

        // The reference runs to the goal at one constant rate and turns round at once; the last step lands on it.
        // The stabilizer moves it with the body's turn first, so the rate goes to laying only.
        double rate = Math.toRadians(rateDegrees);
        if (Double.isNaN(st.ref)) st.ref = angle;
        else st.ref += st.sign * hold;
        double toGoal = wrap(goal - st.ref);
        // close to the goal the measured error is mostly noise: the reference closes in on it over a few ticks,
        // the body's own turn already came in through the stabilizer above
        if (Math.abs(e) <= SETTLE) {
            st.ref += SETTLE_GAIN * toGoal;
            st.refRate = 0.0;
        } else if (Math.abs(toGoal) <= rate * TICK_SECONDS) {
            st.ref = goal;
            st.refRate = 0.0;
        } else {
            st.refRate = Math.signum(toGoal) * rate;
            st.ref += st.refRate * TICK_SECONDS;
        }
        double lead = wrap(st.ref - angle);
        if (Math.abs(lead) > MAX_LEAD) st.ref = angle + Math.signum(lead) * MAX_LEAD;

        // the servo lags its target by about D / P, so a moving reference is sent that far ahead
        double p = motor.jointGainP();
        double rateLead = p > 0 ? clamp(motor.jointGainD() / p + 0.025, 0.0, 0.5) : 0.1;
        send(motor, st, angle, st.ref + st.refRate * rateLead + st.trim);
        trace(level, sight, type, st, "TRACKING", motor, target, axis, barrel, e, false);
    }

    /**
     * The joint servo is a spring: a turret that rubs or carries a load stands off by what the load takes. The trim is
     * sent on top of the goal and slowly closes that gap. It only builds on a barrel that all but stands and goes as
     * soon as the barrel turns or overshoots: a quicker one sets the barrel shaking. The gun's own spring needs none.
     */
    private static void trim(State st, double angle, double jointError) {
        double speed = Double.isNaN(st.trimAngle) ? 0.0 : Math.abs(wrap(angle - st.trimAngle)) / TICK_SECONDS;
        st.trimAngle = angle;
        double error = Math.abs(jointError);
        boolean against = st.trim * jointError < 0;
        if (error > SETTLE || speed > TRIM_STILL && against) {
            st.trim *= TRIM_FADE;
        } else if (speed <= TRIM_STILL && error >= TRIM_MIN_ERROR) {
            st.trim = clamp(st.trim + TRIM_GAIN * TICK_SECONDS * jointError, -TRIM_MAX, TRIM_MAX);
        }
        if (against && error > TRIM_OVERSHOOT) st.trim *= TRIM_BLEED;
    }

    /**
     * The stabilizer: how far the target, held still in the world, turned about the bearing's axis over the last tick
     * as the body under the bearing turned, radians; 0 when not stabilized. The body's pose is taken either way.
     */
    private static double bodyTurn(ServerLevel level, State st, AbstractDynamicMotorBlockEntity motor, Vector3f target,
                                   boolean stabilized) {
        SubLevel body = Sable.HELPER.getContaining(level, motor.getBlockPos());
        Quaternionf now = body == null ? new Quaternionf() : new Quaternionf(body.logicalPose().orientation());
        Quaternionf before = st.prevBody;
        st.prevBody = now;
        if (!stabilized || before == null) return 0.0;
        Vector3f was = new Quaternionf(before).conjugate().transform(new Vector3f(target));
        Vector3f is = new Quaternionf(now).conjugate().transform(new Vector3f(target));
        return AimMath.signedAngle(direction(motor.renderAxis()), was, is).orElse(0F);
    }

    /** Puts the motor into joint angle mode with the configured gains, saving its own settings the first time. */
    private static void take(AbstractDynamicMotorBlockEntity motor, State st, boolean gun) {
        if (st.saved == null) {
            st.saved = Saved.of(motor);
            st.dirty.run();
        }
        if (motor.driveBackend() != DynamicMotorDriveBackend.JOINT) motor.setDriveBackend(DynamicMotorDriveBackend.JOINT);
        if (!motor.angleMode()) motor.setAngleMode(true);
        double p = (gun ? MAConfig.OPTICS_GUN_JOINT_GAIN_P : MAConfig.OPTICS_JOINT_GAIN_P).get();
        double d = (gun ? MAConfig.OPTICS_GUN_JOINT_GAIN_D : MAConfig.OPTICS_JOINT_GAIN_D).get();
        if (Math.abs(motor.jointGainP() - p) > 1.0e-6) motor.setJointGainP(p);
        if (Math.abs(motor.jointGainD() - d) > 1.0e-6) motor.setJointGainD(d);
    }

    private static void release(AbstractDynamicMotorBlockEntity motor, State st) {
        if (motor.getLevel() instanceof ServerLevel level) SubstepStabilizer.drop(level, motor.getBlockPos());
        if (st.saved != null) {
            st.saved.restore(motor);
            st.saved = null;
            st.dirty.run();
        }
        st.resetRun();
    }

    /** Hands the bearing of this state back to its own settings, if the sight holds one. */
    public static void releaseAt(ServerLevel level, State st) {
        if (st.saved != null && st.bearing != null && level.hasChunkAt(st.bearing)
                && level.getBlockEntity(st.bearing) instanceof AbstractDynamicMotorBlockEntity old) {
            release(old, st);
        }
        if (st.saved != null) st.dirty.run();
        st.saved = null;
        st.bearing = null;
    }

    /** A gun bearing that is not being laid holds the angle it was last sent, so it neither drops nor creeps. */
    private static void stand(ServerLevel level, AbstractDynamicMotorBlockEntity motor, State st) {
        take(motor, st, true);
        SubstepStabilizer.drop(level, motor.getBlockPos());
        STATION_DRIVEN.put(new Key(level.dimension(), motor.getBlockPos()), level.getGameTime());
        double angle = motor.currentAngle();
        st.ref = Double.NaN;
        st.refRate = 0.0;
        send(motor, st, angle, Double.isNaN(st.lastTarget) ? angle : st.lastTarget);
    }

    private static void hold(AbstractDynamicMotorBlockEntity motor, State st, double angle) {
        st.ref = Double.NaN;
        st.refRate = 0.0;
        st.trim = 0.0;
        st.trimAngle = Double.NaN;
        send(motor, st, angle, angle);
    }

    /**
     * Polarity of the joint: does a positive joint angle turn the barrel the right-hand way about the axis?
     * It starts at +1; only steady movements against it (net {@link #FLIP_EVIDENCE}), where joint and barrel turned
     * by about the same amount well clear of the axis, turn it round.
     */
    /**
     * The measured barrel has to turn with the joint (both taken in the base body's frame). A dead reading (a broken or
     * unlinked cannon falls back to a remembered direction) would otherwise spin the motor round and round.
     */
    private static void checkFeedback(ServerLevel level, State st, Vector3f axis, Vector3f barrel, double angle) {
        if (st.prevBarrel == null || level.getGameTime() - st.prevTick > 2L) return;
        double joint = Math.abs(wrap(angle - st.prevJoint));
        double turn = Math.abs(AimMath.signedAngle(axis, st.prevBarrel, barrel).orElse(0F));
        if (turn > Math.max(MIN_MOTION, joint * 0.25)) {
            st.blind = 0.0;
            st.lost = false;
        } else if (joint >= MIN_MOTION && !st.lost) {
            st.blind += joint;
            if (st.blind < BLIND_LIMIT) return;
            st.lost = true;
            st.resetRun();
            ModernArsenal.LOGGER.warn("Optics drive holds bearing {}: the barrel does not follow the joint", st.bearing);
        }
    }

    private static void learnPolarity(ServerLevel level, Source sight, LinkType type, State st,
                                      Vector3f axis, Vector3f barrel, double angle) {
        Vector3f previousBarrel = st.prevBarrel;
        double previousJoint = st.prevJoint;
        long previousTick = st.prevTick;
        st.prevBarrel = new Vector3f(barrel);
        st.prevJoint = angle;
        st.prevTick = level.getGameTime();
        if (previousBarrel == null || st.prevTick - previousTick > 2L) return;

        double joint = wrap(angle - previousJoint);
        double previousStep = st.prevStep;
        st.prevStep = joint;
        // at a turn-round the barrel's pose lags the joint by a tick: only steady runs tell the polarity
        if (joint * previousStep <= 0) return;
        Optional<Float> turn = AimMath.signedAngle(axis, previousBarrel, barrel);
        if (turn.isEmpty() || Math.abs(joint) < MIN_MOTION) return;
        double barrelTurn = turn.get();
        double ratio = Math.abs(barrelTurn) / Math.abs(joint);
        if (ratio < 0.5 || ratio > 2.0) return;

        double evidence = Math.signum(joint) * Math.signum(barrelTurn) * Math.abs(joint);
        st.doubt = Math.max(0, st.doubt - evidence * st.sign);
        if (st.doubt < FLIP_EVIDENCE) return;
        st.sign = -st.sign;
        st.doubt = 0;
        st.resetRun();
        ModernArsenal.LOGGER.info("OPTICS_TRACE POLARITY_FLIP sight={} axis={} bearing={} sign={}",
                sight.sight() == null ? "SCRIPT" : sight.sight(), type, st.bearing, st.sign);
    }

    private static boolean stalled(State st, double absError) {
        if (st.bestError == Double.MAX_VALUE || absError > st.bestError + REGRESS || absError < st.bestError - PROGRESS) {
            st.bestError = absError;
            st.stalled = 0;
        } else {
            st.stalled++;
        }
        return st.stalled > STALL_TICKS;
    }

    /** Sends the equivalent of the wanted angle nearest to the current one, skipping changes below the dead band. */
    private static void send(AbstractDynamicMotorBlockEntity motor, State st, double currentAngle, double target) {
        double nearest = currentAngle + wrap(target - currentAngle);
        if (Double.isNaN(st.lastTarget) || Math.abs(wrap(nearest - st.lastTarget)) > TARGET_DEADBAND) {
            motor.setTarget(nearest);
            st.lastTarget = nearest;
        }
    }

    private static void trace(ServerLevel level, Source sight, LinkType type, State st, String event,
                              AbstractDynamicMotorBlockEntity motor, Vector3f target,
                              Vector3f axis, Vector3f barrel, double error, boolean force) {
        if (!force && !traceDue(level)) return;
        ModernArsenal.LOGGER.info(
                "OPTICS_TRACE event={} tick={} sight={} axis={} bearing={} module={} gazeAgeTicks={} " +
                "aim(errorDeg={}, trimDeg={}, refRateDegS={}, sign={}, signKnown={}, stalled={}, latched={}) " +
                "geometry(target={}, axisWorld={}, barrelWorld={}, barrelPlane={}, targetPlane={}, barrelBody={}) " +
                "motor(backend={}, angleMode={}, targetDeg={}, angleDeg={}, speedDegS={}, jointGainP={}, jointGainD={}, " +
                "jointEliminateGravity={}, jointLimitEnabled={}, appliedTorque={})",
                event, level.getGameTime(), sight.sight() == null ? "SCRIPT" : sight.sight(), type, motor.getBlockPos(),
                sight.module(), sight.gazeAgeTicks(),
                round2(Math.toDegrees(error)), round2(Math.toDegrees(st.trim)), round2(Math.toDegrees(st.refRate)), st.sign, st.signKnown, st.stalled,
                st.latched,
                vec(target), vec(axis), vec(barrel), round2(planeLength(axis, barrel)), round2(planeLength(axis, target)),
                bodyPose(level, sight.module()),
                motor.driveBackend(), motor.angleMode(), round2(Math.toDegrees(motor.target())),
                round2(Math.toDegrees(motor.currentAngle())), round2(Math.toDegrees(motor.currentSpeed())),
                motor.jointGainP(), motor.jointGainD(), motor.jointEliminateGravity(), motor.jointLimitEnabled(),
                round2(motor.appliedTorque()));
    }

    private static boolean traceDue(ServerLevel level) {
        if (!MAConfig.OPTICS_DEBUG_LOGGING.get()) return false;
        return level.getGameTime() % Math.max(1, MAConfig.OPTICS_DEBUG_INTERVAL_TICKS.get()) == 0L;
    }

    private static String bodyPose(ServerLevel level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body == null) return "WORLD";
        Quaternionf q = new Quaternionf(body.logicalPose().orientation());
        return String.format(Locale.ROOT, "SABLE(q=%.4f,%.4f,%.4f,%.4f)", q.x, q.y, q.z, q.w);
    }

    /** Length of the vector's projection onto the plane of rotation: 0 along the axis, 1 across it. */
    private static double planeLength(Vector3f axis, Vector3f v) {
        Vector3f n = new Vector3f(axis).normalize();
        return new Vector3f(v).normalize().fma(-v.dot(n) / v.length(), n).length();
    }

    private static String vec(Vector3f v) {
        return String.format(Locale.ROOT, "(%.4f,%.4f,%.4f)", v.x, v.y, v.z);
    }

    private static Vector3f direction(Direction d) {
        return new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    /**
     * The barrel's line and the point it has to pass through: the point lies along the solved direction from the
     * barrel, as far as the crosshair's point. Null before the barrel's line is known.
     */
    record Line(Vec3 from, Vec3 through) {}

    private static Line line(OpticsModuleBlockEntity module, Vector3f target, Vec3 point) {
        Vec3 from = module.barrelPoint();
        if (from == null || point == null || point.distanceTo(from) < OFFSET_MIN_RANGE) return null;
        Vec3 dir = new Vec3(target.x, target.y, target.z).normalize();
        return new Line(from, from.add(dir.scale(point.distanceTo(from))));
    }

    /**
     * The turn about a bearing that puts the barrel's line, not a parallel through the bearing's axis, on the point:
     * a barrel aside from the axis (a gun off the turret's centre, one of twin guns) misses by its offset otherwise.
     * In the plane of the turn, with the line's moment k about the axis and the point at distance rho from it,
     * the turn is the point's angle less asin(k / rho). A point inside the offset cannot be reached: the plain turn.
     */
    private static double offsetTurn(ServerLevel level, BlockPos bearing, Vector3f axis, Vector3f barrel, Line line,
                                     double plain) {
        Vec3 a = new Vec3(axis.x, axis.y, axis.z).normalize();
        Vec3 centre = Vec3.atCenterOf(bearing);
        SubLevel body = Sable.HELPER.getContaining(level, bearing);
        if (body != null) centre = body.logicalPose().transformPosition(centre);
        Vec3 b = flat(new Vec3(barrel.x, barrel.y, barrel.z), a);
        Vec3 p = flat(line.from().subtract(centre), a);
        Vec3 t = flat(line.through().subtract(centre), a);
        double rho = t.length();
        if (b.lengthSqr() < 1e-6 || rho < 1e-3) return plain;
        b = b.normalize();
        double k = a.dot(b.cross(p));
        if (Math.abs(k) >= rho) return plain;
        double gamma = Math.atan2(a.dot(b.cross(t)), b.dot(t));
        double turn = gamma - Math.asin(k / rho);
        return Math.abs(wrap(turn - plain)) <= OFFSET_MAX_CORRECTION ? turn : plain;
    }

    private static Vec3 flat(Vec3 v, Vec3 axis) {
        return v.subtract(axis.scale(v.dot(axis)));
    }

    /** The bearing's own frame: hull and turret motion are not the joint's, and must not teach its polarity. */
    private static Vector3f toLocal(ServerLevel level, BlockPos pos, Vector3f world) {
        Vector3f local = new Vector3f(world);
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body != null) new Quaternionf(body.logicalPose().orientation()).conjugate().transform(local);
        return local;
    }

    /** Rotates a block-local direction by the Sable body pose; blocks in the world remain unchanged. */
    private static Vector3f toWorld(ServerLevel level, BlockPos pos, Vector3f local) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body != null) new Quaternionf(body.logicalPose().orientation()).transform(local);
        return local.normalize();
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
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

    private TurretDrive() {}
}
