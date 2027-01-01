package dev.modernarsenal.optics.block;

import dev.modernarsenal.Loaded;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.resources.ResourceLocation;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.optics.loader.RoundStats;
import dev.modernarsenal.optics.loader.Loaders;
import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.optics.fcs.Guidance;
import dev.modernarsenal.weapons.Bullets;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.ryanhcode.sable.Sable;
import dev.modernarsenal.optics.laser.Lasers;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The station's fire control, like a tank's independent sight: the operator keeps the crosshair on the target,
 * lases it, and the computer lays the barrel so the shell comes down at the crosshair (range, drop, drag, and the
 * sight standing aside from the barrel). The round, its charge, the muzzle and the barrel axis are
 * read by the cannon's {@link GunLayer}, shared with every other sight on it and with its bus port; with none of that
 * the barrel just follows the line of sight.
 * The barrel and the module are taken to ride one body.
 */
public final class FireControl {

    /** Unlased, the crosshair point is taken this far along the gaze, in blocks (the barrel itself lies parallel). */
    public static final double DEFAULT_RANGE = 500;
    public static final double MAX_RANGE = 4000;
    /** Range scales of a sight without a laying computer: a mark every this many blocks, so many of each. */
    public static final int LADDER_STEP = 100;
    private static final int GUN_LADDER = 40;
    private static final int MG_LADDER = 20;
    private static final int LADDER_TICKS = 40;
    /** One notch of the range set by hand, blocks. */
    private static final int HAND_STEP = 50;

    private static final double SEGMENT = 32;
    /** The operator and their own crew are this close to the lens and are not ranged. */
    private static final double MIN_RANGE = 3;
    private static final int RESET_TICKS = 10;
    /** Holding the laser on a Sable body: the frame shows after the first, the lock is taken after the second. */
    private static final int AIM_TICKS = 3;
    private static final int LOCK_TICKS = 20;
    /** How much of a locked target's new motion goes into its speed each tick, and what counts as standing still. */
    private static final double MOTION_SMOOTH = 0.2, STILL = 0.01;
    /** The lead is sent to the client in steps of this, blocks. */
    private static final double LEAD_STEP = 0.1;
    private static final double READY = Math.toRadians(0.15);
    /** The view follows the impact in steps this small. */
    private static final float IMPACT_STEP = (float) Math.toRadians(0.005);


    /** Ranges the world past the loaded chunks (a mod that keeps far terrain): the point hit, or null, maybe later. */
    public interface FarRange {
        CompletableFuture<Vec3> hit(ServerLevel level, Vec3 from, Vec3 dir, double max);
    }

    private static CompletableFuture<?> reading;

    /**
     * Not null when a {@link #cast} since the last call gave no answer because far terrain is still being read: the same
     * cast after it has one.
     */
    public static CompletableFuture<?> takeReading() {
        CompletableFuture<?> taken = reading;
        reading = null;
        return taken;
    }

    private static final List<FarRange> FAR = new CopyOnWriteArrayList<>();

    public static void registerFarRange(FarRange range) {
        FAR.add(range);
    }

    private final OpticsModuleBlockEntity module;
    /** Counts the points set, so a late answer of the laser does not take the place of a newer one. */
    private int asked;
    /**
     * The lased point, in the block space of the Sable body that holds {@link #lasedBlock} when it was lased on one,
     * else in the world.
     */
    private Vec3 lased;
    private BlockPos lasedBlock;
    /** The range set by hand (Alt and the wheel), blocks; -1 when none. Lasing replaces it. */
    private double handRange = -1;
    // last value from the bus: a repeat of the same number is ignored
    private double extRange;
    private int laseHeld;
    /** Ticks the laser button has been held with the line of sight on the lased body. */
    private int lockHeld;
    /** Guided rounds and the gaze follow the lased body. */
    private boolean locked;
    /** Where the locked point was last tick and how it moves, smoothed, blocks a tick. */
    private Vec3 lockWas;
    private Vec3 lockMotion = Vec3.ZERO;
    /** How the target a monitor gave moves, blocks a tick; null without one. */
    private Vec3 given;
    /** Flight time of the shell the gun was last laid for on a moving target, ticks. */
    private double flight;
    /** The shot saved with the module, handed to the cannon's layer on the first tick. */
    private Shot restored;

    private int shownRange = -1;
    private boolean ready;
    /** A body being locked, or locked once {@code taken}; {@code lead} is how far ahead of the point the gun is laid. */
    public record Lock(Hit at, boolean taken, Vec3 lead) {}

    /** The lock as the client was last told it; on the client, the lock to draw. */
    private Lock lock;
    /** Missiles of this channel are in the air: the lock goes with the last of them. */
    private boolean guiding;
    /** Angles below the line of sight of the cannon's and the machine gun's flights, every {@link #LADDER_STEP}. */
    private float[] gunLadder = new float[0];
    private float[] mgLadder = new float[0];
    /** The cannon's time of flight to each mark of {@link #gunLadder}, ticks: the lead scale is read from it. */
    private float[] gunTicks = new float[0];
    /** How far right of the line of sight each mark of the ladders passes, radians, with the barrel parallel to it. */
    private float[] gunSide = new float[0];
    private float[] mgSide = new float[0];
    /** For a linked sight: the flights of the other kinds in the arms' reach (AP, HEAT, HE), by kind. */
    private Map<String, Ballistics.Flight> kinds = Map.of();
    /** And what the scales are labelled with: a round's short name by kind, the coaxial gun's calibre as "mg". */
    private Map<String, String> names = Map.of();
    private long ladderTick = Long.MIN_VALUE;
    /**
     * Where the shell comes down at the crosshair range, off the barrel: the direction from the lens in the module's
     * own view (ahead is -Z), as it would be with the barrel turned onto the module's forward. The client puts it on the
     * barrel as it draws it, so the view moves with the bodies and the mount each frame, not with the server's ticks.
     */
    private Vector3f drop;
    /** The cannon's axis in its own block space, once the shot is known: the sight is slaved to it. */
    private Vector3f bore;
    private String round = "";

    FireControl(OpticsModuleBlockEntity module) {
        this.module = module;
    }

    /** The linked cannon's laying computer; null without a cannon. */
    private GunLayer layer(ServerLevel level) {
        return module.selectedCannon().map(c -> GunLayer.of(level, c)).orElse(null);
    }

    /** Another cannon chosen: its ladders and readings are worked out anew. */
    void weaponChanged() {
        ladderTick = Long.MIN_VALUE;
        restored = null;
    }

    private Shot shot(ServerLevel level) {
        GunLayer layer = layer(level);
        return layer == null ? null : layer.shot();
    }

    private void setRound(String letter) {
        if (letter.equals(round)) return;
        round = letter;
        module.fireControlChanged();
    }

    // --- per tick ---

    void tick(ServerLevel level, SightBlockEntity.Gaze gaze, boolean laseDown) {
        boolean flying = Guidance.inFlight(level, module.getBlockPos());
        if (guiding && !flying && locked && given == null) set(null);
        guiding = flying;
        if (gaze == null || !laseDown) lockHeld = 0;
        trackLock(level);
        Lock now = lasedAt(level) == null || lasedBlock == null || !locked && lockHeld < AIM_TICKS ? null
                : new Lock(new Hit(lased, lasedBlock), locked, shownLead());
        if (!Objects.equals(now, lock)) {
            lock = now;
            module.fireControlChanged();
        }
        GunLayer layer = layer(level);
        if (layer != null) {
            if (restored != null) layer.restore(restored);
            restored = null;
            layer.readLoaded(level);
            setRound(layer.round());
        }
        if (gaze == null) {
            laseHeld = 0;
            show(shownRange, false, drop, bore);
            return;
        }
        Vec3 eye = toWorld(level, module.eyeLocal());
        Vec3 look = vec(gaze.direction()).normalize();
        if (laseDown) {
            if (laseHeld == 0) lase(level, eye, look);
            if (++laseHeld == RESET_TICKS && lasedBlock == null) {
                lased = null;
                handRange = -1;
            }
            holdLock(level, eye, look);
        } else {
            laseHeld = 0;
        }
        ladders(level, eye, look);
        double range = range(level, eye, look);
        boolean ranged = ranged(level);
        double[] error = module.aimError(barrel(level), aimFor(level, gaze));
        Shot shot = shot(level);
        show(ranged ? (int) Math.round(range) : -1,
                (layer == null || !layer.settling()) && Math.abs(error[0]) < READY && Math.abs(error[1]) < READY,
                ranged ? drop(level, shot, eye, range) : null, bore(level, shot));
    }

    /** The barrel as it stands now: where its shell crosses the crosshair range, off the barrel (see {@link #drop}). */
    private Vector3f drop(ServerLevel level, Shot shot, Vec3 eye, double range) {
        Ballistics.ShotModel model = model(level, shot);
        if (model == null) return null;
        Vec3 axis = liveAxis(level, shot);
        // the load is read now and then, the barrel turns all the time
        Vec3 muzzle = shot.reach() > 0 ? barrelPoint(level).add(axis.scale(shot.reach())) : fromCannon(level, shot.muzzle());
        Vec3 at = Ballistics.at(model, muzzle, axis.scale(shot.speed()), eye, range);
        if (at == null) return null;
        Vector3f impact = vecf(toLocal(level, at.subtract(eye)));
        new Quaternionf().rotationTo(vecf(toLocal(level, axis)), facing()).transform(impact);
        return module.view(1).conjugate().transform(impact);
    }

    /** The gun stays parallel to the line of sight and the gunner lays the dropped mark: no laying computer. */
    private boolean manual() {
        return module.reticle(false).manualElevation();
    }

    /** The range scales of a sight that has them, from the flights of what the cannon and machine gun fire. */
    private void ladders(ServerLevel level, Vec3 eye, Vec3 look) {
        long now = level.getGameTime();
        if (now < ladderTick + LADDER_TICKS) return;
        ladderTick = now;
        Vec3 flat = new Vec3(look.x, 0, look.z);
        Vec3 ahead = flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
        Ballistics.Flight none = new Ballistics.Flight(new float[0], new float[0], new float[0]);
        boolean scales = module.reticle(false).rangeScales() || module.reticle(true).rangeScales();
        Shot shot = shot(level);
        Ballistics.Flight gun = scales && shot != null ? flight(level, shot, eye, gunMuzzle(level, shot, ahead), ahead, GUN_LADDER) : none;
        Optional<Gun> mgGun = machineGunHost(level);
        Shot mgShot = mgGun.map(g -> machineGun(level, g)).orElse(null);
        Ballistics.Flight mg = scales && mgShot != null ? flight(level, mgShot, eye, mgMuzzle(level, mgGun.get(), ahead), ahead, MG_LADDER) : none;
        boolean linked = module.reticle(false).linked() || module.reticle(true).linked();
        Map<String, Ballistics.Flight> others = linked && shot != null ? kinds(level, shot, eye, ahead) : Map.of();
        Map<String, String> labels = linked ? labels(level, shot, mgGun.orElse(null)) : Map.of();
        if (labels.equals(names) && same(others, kinds) && Arrays.equals(gun.drops(), gunLadder) && Arrays.equals(gun.ticks(), gunTicks) && Arrays.equals(mg.drops(), mgLadder)
                && Arrays.equals(gun.sides(), gunSide) && Arrays.equals(mg.sides(), mgSide)) return;
        gunLadder = gun.drops();
        gunTicks = gun.ticks();
        gunSide = gun.sides();
        mgLadder = mg.drops();
        mgSide = mg.sides();
        kinds = others;
        names = labels;
        module.fireControlChanged();
    }

    /** Of each kind but the shot's own, the fastest round the arms can bring, with the shot's charge. */
    private Map<String, Ballistics.Flight> kinds(ServerLevel level, Shot shot, Vec3 eye, Vec3 ahead) {
        Map<String, Shot> fastest = new HashMap<>();
        for (Loaders.Rounds r : Loaders.rounds(module.loaders(module.weapon()))) {
            if (Atgm.typeOf(r.round()).isPresent()) continue;
            ResourceLocation type = RoundStats.type(r.round());
            String letter = Shot.roundOf(type);
            double speed = RoundStats.of(level, r.round(), shot).speed();
            if (speed <= 0 || letter.equals(shot.round())) continue;
            Shot other = new Shot(shot.muzzle(), shot.axis(), speed, shot.power(), type, new CompoundTag(), letter, shot.reach());
            fastest.merge(kindName(letter), other, (a, b) -> a.speed() >= b.speed() ? a : b);
        }
        Map<String, Ballistics.Flight> out = new HashMap<>();
        fastest.forEach((kind, other) -> out.put(kind,
                flight(level, other, eye, gunMuzzle(level, shot, ahead), ahead, GUN_LADDER)));
        return out;
    }

    private Map<String, String> labels(ServerLevel level, Shot shot, Gun mgGun) {
        Map<String, String> out = new HashMap<>();
        Map<String, Double> speeds = new HashMap<>();
        // every arm of the station, as the counts: a chosen machine gun has none of its own
        for (Loaders.Rounds r : Loaders.rounds(module.loaders(-1))) {
            if (Atgm.typeOf(r.round()).isPresent()) continue;
            ResourceLocation type = RoundStats.type(r.round());
            String kind = kindName(Shot.roundOf(type));
            double speed = RoundStats.of(level, r.round(), shot).speed();
            if (speed > speeds.getOrDefault(kind, -1.0)) {
                speeds.put(kind, speed);
                out.put(kind, shortName(type));
            }
        }
        if (shot != null) out.put(kindName(shot.round()), shortName(shot.type()));
        // unlike shells of one kind are counted together, so the kind is all they can be called
        Map<String, Set<String>> of = new HashMap<>();
        for (Loaders.Rounds r : Loaders.rounds(module.loaders(-1))) {
            ResourceLocation type = RoundStats.type(r.round());
            of.computeIfAbsent(kindName(Shot.roundOf(type)), k -> new HashSet<>()).add(shortName(type));
        }
        of.forEach((kind, types) -> { if (types.size() > 1) out.put(kind, kind); });
        if (mgGun != null) mgGun.profile().ifPresent(p -> out.put("mg", p.caliber().replace('_', '.')));
        return out;
    }

    /** What a round is called beside its scale, from its type id. */
    public static String shortName(ResourceLocation type) {
        String path = type.getPath();
        for (String word : new String[]{"apfsds", "apds", "aphe", "hesh", "heat"}) {
            if (path.contains(word)) return word.toUpperCase(Locale.ROOT);
        }
        return kindName(Shot.roundOf(type));
    }

    private float targetSpeed;

    float targetSpeed() {
        return targetSpeed;
    }

    Map<String, String> names() {
        return names;
    }

    /** A sight file's name of a round's letter. */
    public static String kindName(String letter) {
        return switch (letter) {
            case "Б" -> "AP";
            case "К" -> "HEAT";
            case "О" -> "HE";
            default -> "";
        };
    }

    private static boolean same(Map<String, Ballistics.Flight> a, Map<String, Ballistics.Flight> b) {
        return a.keySet().equals(b.keySet()) && a.entrySet().stream().allMatch(e -> {
            Ballistics.Flight f = e.getValue(), g = b.get(e.getKey());
            return Arrays.equals(f.drops(), g.drops()) && Arrays.equals(f.sides(), g.sides()) && Arrays.equals(f.ticks(), g.ticks());
        });
    }

    Map<String, Ballistics.Flight> kinds() {
        return kinds;
    }

    /** The flight laid parallel to the line of sight from the gun's muzzle, as the eye sees it, rounded for the sync. */
    private static Ballistics.Flight flight(ServerLevel level, Shot shot, Vec3 eye, Vec3 muzzle, Vec3 ahead, int count) {
        Ballistics.ShotModel model = Ballistics.model(level, shot);
        if (model == null) return new Ballistics.Flight(new float[0], new float[0], new float[0]);
        Ballistics.Flight f = Ballistics.flight(model, eye, muzzle, ahead.scale(shot.speed()), LADDER_STEP, count);
        round(f.drops(), 1e5F);
        round(f.sides(), 1e5F);
        round(f.ticks(), 100);
        return f;
    }

    /** NaN marks what the round never reaches and has to stay: Math.round would make it a zero drop. */
    private static void round(float[] values, float per) {
        for (int i = 0; i < values.length; i++) {
            if (!Float.isNaN(values[i])) values[i] = Math.round(values[i] * per) / per;
        }
    }

    /** The cannon's muzzle with the barrel laid ahead: its pivot and the barrel's reach. */
    private Vec3 gunMuzzle(ServerLevel level, Shot shot, Vec3 ahead) {
        Vec3 pivot = barrelPoint(level);
        return pivot.add(ahead.scale(shot.reach()));
    }

    /** The machine gun's muzzle with the gun laid ahead: its block centre and the barrel's length. */
    private static Vec3 mgMuzzle(ServerLevel level, Gun gun, Vec3 ahead) {
        Vec3 centre = gun.entity().centerLocal();
        SubLevel body = Sable.HELPER.getContaining(level, gun.entity().getBlockPos());
        if (body != null) centre = body.logicalPose().transformPosition(centre);
        return centre.add(ahead.scale(gun.profile().map(p -> (double) p.muzzle()).orElse(0.0)));
    }

    /** The module's own machine gun, else the linked one. */
    private Optional<Gun> machineGunHost(ServerLevel level) {
        return module.ownGun().or(() -> module.part(LinkType.MACHINE_GUN).flatMap(pos -> GunHost.at(level, pos)));
    }

    /** The machine gun's round, whatever mod it comes from, at the gun's muzzle speed. */
    private static Shot machineGun(ServerLevel level, Gun gun) {
        return gun.profile().map(p -> {
            Shot probe = Bullets.probe(level, p.round());
            return probe == null ? null : probe.withSpeed(p.speed());
        }).orElse(null);
    }

    private Ballistics.ShotModel model(ServerLevel level, Shot shot) {
        GunLayer layer = layer(level);
        return shot == null || layer == null ? null : layer.model(level);
    }

    /**
     * Range along the gaze to the crosshair point: to the lased point, the one set by hand, or
     * {@link #DEFAULT_RANGE} with neither.
     */
    private double range(ServerLevel level, Vec3 eye, Vec3 look) {
        Vec3 at = lasedAt(level);
        return Math.max(MIN_RANGE, at != null ? eye.distanceTo(at) : handRange >= 0 ? handRange : DEFAULT_RANGE);
    }

    /** Whether a range is measured or set: only then is the barrel laid for the shell to land on the crosshair. */
    boolean ranged(ServerLevel level) {
        return lasedAt(level) != null || handRange >= 0;
    }

    /**
     * The range by hand, from the one shown now, in steps of {@link #HAND_STEP}; it replaces a lased point. Below one
     * step it is cleared: no range, the barrel parallel to the gaze.
     */
    void setRangeByHand(int notches) {
        double from = handRange >= 0 ? handRange : Math.max(0, shownRange);
        double to = Math.min(MAX_RANGE, Math.round(from / HAND_STEP + notches) * (double) HAND_STEP);
        handRange = to >= HAND_STEP ? to : -1;
        set(null);
    }

    /** Absolute range from the bus, metres. Below 1 clears the hand range. True if the value is new. */
    boolean setRangeAbs(double r) {
        if (r == extRange) return false;
        extRange = r;
        handRange = r >= 1.0 ? Math.min(r, 4000.0) : -1.0;
        set(null);
        return true;
    }

    /** The world direction for the barrel: on the crosshair point by ballistics once ranged, parallel to the gaze before. */
    Vector3f aimFor(ServerLevel level, SightBlockEntity.Gaze gaze) {
        Vec3 look = vec(gaze.direction()).normalize();
        if (!ranged(level)) return vecf(look);
        Vec3 target = crosshair(level, gaze);
        // on a monitor's order nobody is there to hold the elevation, so the gun is laid by ballistics
        return manual() && !ordered() ? boresighted(level, look, lead(level, target, targetMotion())) : aim(level, target, targetMotion());
    }

    /**
     * Without a laying computer the barrel keeps the gaze's elevation and is only boresighted on the crosshair point
     * in azimuth, so the sight standing aside does not throw the shell off and the mark only rises and falls.
     */
    private Vector3f boresighted(ServerLevel level, Vec3 look, Vec3 target) {
        Shot shot = shot(level);
        if (shot == null) return vecf(look);
        Vec3 pivot = barrelPoint(level);
        Vec3 flat = new Vec3(target.x - pivot.x, 0, target.z - pivot.z);
        if (flat.lengthSqr() < 1e-6) return vecf(look);
        return vecf(flat.normalize().scale(Math.sqrt(look.x * look.x + look.z * look.z)).add(0, look.y, 0));
    }

    /**
     * The point the other guns of a battery lay on: where the chosen one's shell is going. With a laying computer
     * that is the crosshair; without one it is where the shell comes down at the range, which the gunner's mark shows.
     */
    Vec3 batteryPoint(ServerLevel level, SightBlockEntity.Gaze gaze) {
        Shot shot = shot(level);
        Ballistics.ShotModel model = shot == null || !manual() || lockedAt(level) != null ? null : model(level, shot);
        if (model == null) return crosshair(level, gaze);
        Vec3 eye = toWorld(level, module.eyeLocal());
        Vec3 axis = liveAxis(level, shot);
        Vec3 muzzle = shot.reach() > 0 ? barrelPoint(level).add(axis.scale(shot.reach())) : fromCannon(level, shot.muzzle());
        Vec3 at = Ballistics.at(model, muzzle, axis.scale(shot.speed()), eye, range(level, eye, vec(gaze.direction()).normalize()));
        return at != null ? at : crosshair(level, gaze);
    }

    /** The point the crosshair is on: the locked one, else along the gaze from the lens, at the range. */
    Vec3 crosshair(ServerLevel level, SightBlockEntity.Gaze gaze) {
        Vec3 lock = lockedAt(level);
        if (lock != null) return lock;
        Vec3 eye = toWorld(level, module.eyeLocal());
        Vec3 look = vec(gaze.direction()).normalize();
        return eye.add(look.scale(range(level, eye, look)));
    }

    /**
     * The barrel in the world now: the live axis of a cannon on a mount, else the axis of the linked cannon once its
     * shot is known, so the module may stand on the turret while the gun pitches on its own body; the module's facing
     * before that.
     */
    Vector3f barrel(ServerLevel level) {
        Vec3 live = module.selectedCannon().map(c -> Ballistics.axis(level, c)).orElse(null);
        if (live != null) return vecf(live);
        Seat seat = seat(level);
        Vector3f rest = seat == null ? null : seat.axis();
        if (rest != null) return toWorldDir(level, seat.turn(1).transform(rest));
        Shot shot = shot(level);
        return shot == null ? toWorldDir(level, facing()) : vecf(fromCannonDir(level, shot.axis()));
    }

    private Seat seat(ServerLevel level) {
        return module.selectedCannon().flatMap(c -> Seat.at(level, c)).orElse(null);
    }

    /**
     * The barrel in its own block space, for the camera; on a mount as with the mount taken apart, since both sides
     * know how it turned. A machine gun turns on the mount by itself, so its live barrel is taken back to zero.
     */
    private Vector3f bore(ServerLevel level, Shot shot) {
        Seat seat = seat(level);
        Vector3f rest = seat == null || GunHost.at(level, seat.pos()).isPresent() ? null : seat.axis();
        if (rest != null) return rest.normalize();
        if (shot == null) return null;
        Vector3f live = vecf(toCannonDir(level, liveAxis(level, shot)));
        return seat == null ? live : seat.turn(1).conjugate().transform(live);
    }

    /** A point of the barrel's line in the world (where it turns in pitch), null before the shot is known. */
    Vec3 barrelPoint(ServerLevel level) {
        GunLayer layer = layer(level);
        return layer == null ? null : layer.pivot(level);
    }

    /** The world direction the {@link #barrel} has to point for the shell to meet a point moving so, blocks a tick. */
    Vector3f aim(ServerLevel level, Vec3 point, Vec3 motion) {
        Vec3 target = lead(level, point, motion);
        GunLayer layer = layer(level);
        Vec3 solved = layer == null ? null : layer.aim(level, target);
        return vecf(solved != null ? solved : target.subtract(toWorld(level, module.eyeLocal())));
    }

    /** The laser: the first block or entity on the line of sight, the own vehicle left out; none when nothing. */
    private void lase(ServerLevel level, Vec3 eye, Vec3 look) {
        handRange = -1;
        takeReading();
        set(Lasers.cast(level, eye, look, crew(level), Lasers.Kind.RANGEFINDER));
        CompletableFuture<?> far = takeReading();
        if (far == null) return;
        int ask = asked;
        far.thenRunAsync(() -> {
            if (ask == asked && !module.isRemoved()) lase(level, eye, look);
        }, level.getServer());
    }

    private void trackLock(ServerLevel level) {
        Vec3 at = lockedAt(level);
        if (at == null || lockWas == null) lockMotion = Vec3.ZERO;
        else lockMotion = lockMotion.scale(1 - MOTION_SMOOTH).add(at.subtract(lockWas).scale(MOTION_SMOOTH));
        lockWas = at;
    }

    /** How the locked target moves, blocks a tick; zero without a lock or while it stands. */
    Vec3 targetMotion() {
        if (given != null) return given;
        return lockMotion.length() < STILL ? Vec3.ZERO : lockMotion;
    }

    /** Where a target will be when the shell gets there: the flight time of the last solution brings the next one. */
    private Vec3 lead(ServerLevel level, Vec3 target, Vec3 motion) {
        GunLayer layer = motion.equals(Vec3.ZERO) ? null : layer(level);
        GunLayer.Aim aim = layer == null ? null : layer.solve(level, target.add(motion.scale(flight)));
        flight = aim == null || !aim.reaches() ? 0 : aim.ticks();
        return target.add(motion.scale(flight));
    }

    private Vec3 shownLead() {
        Vec3 lead = targetMotion().scale(flight);
        return new Vec3(step(lead.x), step(lead.y), step(lead.z));
    }

    private static double step(double v) {
        return Math.round(v / LEAD_STEP) * LEAD_STEP;
    }

    /** The laser held on the lased body long enough locks it, on the point looked at by then. */
    private void holdLock(ServerLevel level, Vec3 eye, Vec3 look) {
        if (locked) return;
        SubLevel body = lasedBlock == null ? null : Sable.HELPER.getContaining(level, lasedBlock);
        AABB bounds = body == null ? null : body.boundingBox().toMojang().inflate(1);
        if (bounds == null || !bounds.contains(eye) && bounds.clip(eye, eye.add(look.scale(MAX_RANGE))).isEmpty()) {
            lockHeld = 0;
            return;
        }
        if (++lockHeld < LOCK_TICKS) return;
        Hit hit = cast(level, eye, look, crew(level));
        if (hit != null && hit.block() != null && Sable.HELPER.getContaining(level, hit.block()) == body) set(hit);
        locked = true;
    }

    /** Takes a point in the world set from elsewhere (binoculars or the bus): the crosshair goes on it; it never locks. */
    void designate(Hit hit) {
        handRange = -1;
        lockHeld = 0;
        set(hit);
    }

    /** Follows a target a monitor tells where to find, as a lock; null lets it go. */
    void follow(Vec3 at, Vec3 motion) {
        if (at == null) {
            if (given != null) set(null);
            return;
        }
        if (given == null) designate(null);
        lased = at;
        locked = true;
        given = motion;
    }

    boolean ordered() {
        return given != null;
    }

    /** A lock taken for a script: at once, on a point of a Sable body. */
    void lockOn(Hit hit) {
        designate(hit);
        locked = true;
    }

    /** Lets the body go and keeps the crosshair where the lock was. */
    void dropLock(ServerLevel level) {
        Vec3 at = lockedAt(level);
        if (at != null) designate(new Hit(at, null));
    }

    /** The lased or designated point in the world now, null without one. */
    Vec3 point(ServerLevel level) {
        return lasedAt(level);
    }

    /** The body of the locked point, null without a lock. */
    SubLevel lockedBody(ServerLevel level) {
        return lockedAt(level) == null || lasedBlock == null ? null : Sable.HELPER.getContaining(level, lasedBlock);
    }

    private void set(Hit hit) {
        asked++;
        lased = hit == null ? null : hit.point();
        lasedBlock = hit == null ? null : hit.block();
        locked = false;
        given = null;
        // another point: the way to it from the last one is not the target's motion
        lockWas = null;
        lockMotion = Vec3.ZERO;
    }

    /** The vehicle the module rides, every body of it: no ray of its own crew stops on it. */
    Collection<SubLevel> crew(ServerLevel level) {
        SubLevel own = Sable.HELPER.getContaining(level, module.getBlockPos());
        return own == null ? List.of() : SubLevelHelper.getConnectedChain(own);
    }

    /** The direction from the lens to the lased point, null without one. */
    Vector3f lookAtLased(ServerLevel level) {
        Vec3 at = lasedAt(level);
        return at == null ? null : vecf(at.subtract(toWorld(level, module.eyeLocal())).normalize());
    }

    /**
     * A lased point: in the block space of the Sable body that holds {@code block} when it is on one, so it moves with
     * the body; in the world with no block.
     */
    public record Hit(Vec3 point, BlockPos block) {

        /** Where the point is in the world now, null when its body is gone. */
        public Vec3 at(ServerLevel level) {
            if (block == null) return point;
            SubLevel body = Sable.HELPER.getContaining(level, block);
            return body == null || body.isRemoved() ? null : body.logicalPose().transformPosition(point);
        }
    }

    /** The first block or entity along the ray, the bodies in {@code ignore} left out; null when nothing. */
    public static Hit cast(ServerLevel level, Vec3 eye, Vec3 look, Collection<SubLevel> ignore) {
        for (double d = 0; d < MAX_RANGE; d += SEGMENT) {
            Vec3 from = eye.add(look.scale(Math.max(d, MIN_RANGE)));
            Vec3 to = eye.add(look.scale(Math.min(d + SEGMENT, MAX_RANGE)));
            // ranging loads nothing: past the loaded world only what is kept in memory or read aside answers
            if (!Loaded.between(level, from, to)) {
                // past the loaded world: the bodies Sable keeps loaded further out, and far terrain if a mod has it
                Vec3 far = eye.add(look.scale(MAX_RANGE));
                BlockHitResult onBody = laseBodies(level, from, far, ignore);
                Vec3 ground = null;
                for (FarRange range : FAR) {
                    CompletableFuture<Vec3> read = range.hit(level, from, look, MAX_RANGE - Math.max(d, MIN_RANGE));
                    // a body further on may be behind the land still being read
                    if (!read.isDone()) {
                        reading = read;
                        return null;
                    }
                    ground = read.join();
                    if (ground != null) break;
                }
                if (onBody != null && (ground == null || eye.distanceTo(bodyPoint(level, onBody)) < eye.distanceTo(ground))) {
                    return new Hit(onBody.getLocation(), onBody.getBlockPos().immutable());
                }
                if (ground != null) {
                    return new Hit(ground, null);
                }
                break;
            }
            ClipContext clip = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
            ((ClipContextExtension) (Object) clip).sable$setSubLevelIgnoring(ignore::contains);
            BlockHitResult block = level.clip(clip);
            boolean hit = block.getType() != HitResult.Type.MISS;
            // a hit on a Sable body comes back in the body's block space
            // the body is found by the block hit, not the hit point: a point on its face may lie outside its plot
            SubLevel body = hit ? Sable.HELPER.getContaining(level, block.getBlockPos()) : null;
            Vec3 end = !hit ? to : body == null ? block.getLocation() : body.logicalPose().transformPosition(block.getLocation());
            // reactive armour has no collision of its own where it hangs over a block, so it is met by its shapes
            EraHits.Pick era = EraHits.pick(level, from, end, 0, false, node -> {
                SubLevel on = Sable.HELPER.getContaining(level, node.getBlockPos());
                return on == null || !ignore.contains(on);
            }).orElse(null);
            if (era != null) end = era.world();
            EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, null, from, end, new AABB(from, end).inflate(1),
                    e -> e.isPickable() && !e.isSpectator());
            if (entity != null) return new Hit(entity.getLocation(), null);
            if (era != null) {
                SubLevel on = Sable.HELPER.getContaining(level, era.node().getBlockPos());
                return on == null ? new Hit(era.world(), null)
                        : new Hit(on.logicalPose().transformPositionInverse(era.world()), era.node().getBlockPos().immutable());
            }
            if (hit) {
                return new Hit(block.getLocation(), body == null ? null : block.getBlockPos().immutable());
            }
        }
        return null;
    }

    /**
     * The nearest hit on a Sable body along the ray, crew left out, found in each body's own block space (its plot is
     * loaded while the body is), so no world chunk gets loaded. The hit is in that block space.
     */
    private static BlockHitResult laseBodies(ServerLevel level, Vec3 from, Vec3 to, Collection<SubLevel> crew) {
        BlockHitResult best = null;
        double bestDistance = Double.MAX_VALUE;
        for (SubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (body.isRemoved() || crew.contains(body)) continue;
            AABB bounds = body.boundingBox().toMojang().inflate(0.5);
            Vec3 enter = bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (enter == null) continue;
            Vec3 exit = bounds.clip(to, from).orElse(to);
            ClipContext clip = new ClipContext(body.logicalPose().transformPositionInverse(enter),
                    body.logicalPose().transformPositionInverse(exit), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    CollisionContext.empty());
            BlockHitResult hit = level.clip(clip);
            if (hit.getType() == HitResult.Type.MISS) continue;
            double distance = from.distanceTo(body.logicalPose().transformPosition(hit.getLocation()));
            if (distance < bestDistance) {
                best = hit;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static Vec3 bodyPoint(ServerLevel level, BlockHitResult hit) {
        SubLevel body = Sable.HELPER.getContaining(level, hit.getBlockPos());
        return body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
    }

    /** The lased point in the world now: a point on a body moves with it. Null when not lased or the body is gone. */
    /** The lens in the world now. */
    Vec3 eye(ServerLevel level) {
        return toWorld(level, module.eyeLocal());
    }

    /** The point on the locked Sable body, which guided rounds follow; null without a lock. */
    Vec3 lockedAt(ServerLevel level) {
        return locked ? lasedAt(level) : null;
    }

    Lock lock() {
        return lock;
    }

    private Vec3 lasedAt(ServerLevel level) {
        if (lased == null || lasedBlock == null) return lased;
        SubLevel body = Sable.HELPER.getContaining(level, lasedBlock);
        if (body == null) {
            set(null);
            return null;
        }
        return body.logicalPose().transformPosition(lased);
    }

    private void show(int range, boolean ready, Vector3f drop, Vector3f bore) {
        boolean dropped = turned(drop, this.drop);
        boolean bored = turned(bore, this.bore);
        if (range == shownRange && ready == this.ready && !dropped && !bored) return;
        shownRange = range;
        this.ready = ready;
        if (dropped) this.drop = drop;
        if (bored) this.bore = bore;
        module.fireControlChanged();
    }

    private static boolean turned(Vector3f now, Vector3f before) {
        return now == null ? before != null : before == null || now.angle(before) > IMPACT_STEP;
    }

    // --- frames ---

    private Vec3 toWorld(ServerLevel level, Vec3 local) {
        SubLevel body = Sable.HELPER.getContaining(level, module.getBlockPos());
        return body == null ? local : body.logicalPose().transformPosition(local);
    }

    private Vec3 toLocal(ServerLevel level, Vec3 worldDir) {
        SubLevel body = Sable.HELPER.getContaining(level, module.getBlockPos());
        return body == null ? worldDir : body.logicalPose().transformNormalInverse(worldDir);
    }

    private Vector3f toWorldDir(ServerLevel level, Vector3f local) {
        SubLevel body = Sable.HELPER.getContaining(level, module.getBlockPos());
        if (body != null) new Quaternionf(body.logicalPose().orientation()).transform(local);
        return local.normalize();
    }

    private Vec3 fromCannon(ServerLevel level, Vec3 local) {
        SubLevel body = cannonBody(level);
        return body == null ? local : body.logicalPose().transformPosition(local);
    }

    private Vec3 fromCannonDir(ServerLevel level, Vec3 local) {
        SubLevel body = cannonBody(level);
        return body == null ? local : body.logicalPose().transformNormal(local);
    }

    /** The barrel's world axis: a mounted cannon's live one, which the shell really leaves along, else the shot's. */
    private Vec3 liveAxis(ServerLevel level, Shot shot) {
        Vec3 live = module.selectedCannon().map(c -> Ballistics.axis(level, c)).orElse(null);
        return live != null ? live : fromCannonDir(level, shot.axis());
    }

    private Vec3 toCannonDir(ServerLevel level, Vec3 world) {
        SubLevel body = cannonBody(level);
        return body == null ? world : body.logicalPose().transformNormalInverse(world);
    }

    private SubLevel cannonBody(ServerLevel level) {
        return module.selectedCannon().map(c -> Sable.HELPER.getContaining(level, c)).orElse(null);
    }

    private Vector3f facing() {
        return module.forwardLocal();
    }

    private static int[] bits(float[] f) {
        int[] out = new int[f.length];
        for (int i = 0; i < f.length; i++) out[i] = Float.floatToIntBits(f[i]);
        return out;
    }

    private static float[] floats(int[] bits) {
        float[] out = new float[bits.length];
        for (int i = 0; i < bits.length; i++) out[i] = Float.intBitsToFloat(bits[i]);
        return out;
    }

    private static Vec3 vec(Vector3f v) {
        return new Vec3(v.x, v.y, v.z);
    }

    private static Vector3f vecf(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z).normalize();
    }

    // --- sync and save ---

    /** Range on the status line, blocks; -1 is not lased. */
    int shownRange() {
        return shownRange;
    }

    boolean ready() {
        return ready;
    }

    float[] gunLadder() {
        return gunLadder;
    }

    float[] mgLadder() {
        return mgLadder;
    }

    float[] gunTicks() {
        return gunTicks;
    }

    float[] gunSide() {
        return gunSide;
    }

    float[] mgSide() {
        return mgSide;
    }

    Vector3f drop() {
        return drop == null ? null : new Vector3f(drop);
    }

    Vector3f bore() {
        return bore == null ? null : new Vector3f(bore);
    }

    /** Letter of the round last fired: Б armour piercing, К shaped charge, О high explosive. */
    String round() {
        return round;
    }

    void write(CompoundTag tag, boolean clientPacket) {
        CompoundTag fcs = new CompoundTag();
        fcs.putInt("range", shownRange);
        fcs.putBoolean("ready", ready);
        if (clientPacket && lock != null) {
            fcs.putDouble("lx", lock.at().point().x);
            fcs.putDouble("ly", lock.at().point().y);
            fcs.putDouble("lz", lock.at().point().z);
            fcs.putLong("lockBlock", lock.at().block().asLong());
            fcs.putBoolean("locked", lock.taken());
            fcs.putFloat("targetSpeed", (float) (targetMotion().length() * 72));
            fcs.putFloat("leadX", (float) lock.lead().x);
            fcs.putFloat("leadY", (float) lock.lead().y);
            fcs.putFloat("leadZ", (float) lock.lead().z);
        }
        fcs.putString("round", round());
        if (drop != null) {
            fcs.putFloat("dropX", drop.x);
            fcs.putFloat("dropY", drop.y);
            fcs.putFloat("dropZ", drop.z);
        }
        if (bore != null) {
            fcs.putFloat("ax", bore.x);
            fcs.putFloat("ay", bore.y);
            fcs.putFloat("az", bore.z);
        }
        fcs.putIntArray("gunLadder", bits(gunLadder));
        fcs.putIntArray("mgLadder", bits(mgLadder));
        fcs.putIntArray("gunTicks", bits(gunTicks));
        fcs.putIntArray("gunSide", bits(gunSide));
        fcs.putIntArray("mgSide", bits(mgSide));
        CompoundTag byKind = new CompoundTag();
        kinds.forEach((kind, f) -> {
            CompoundTag t = new CompoundTag();
            t.putIntArray("drops", bits(f.drops()));
            t.putIntArray("sides", bits(f.sides()));
            t.putIntArray("ticks", bits(f.ticks()));
            byKind.put(kind, t);
        });
        fcs.put("kinds", byKind);
        CompoundTag labels = new CompoundTag();
        names.forEach(labels::putString);
        fcs.put("names", labels);
        if (!clientPacket) {
            GunLayer layer = module.getLevel() instanceof ServerLevel level ? layer(level) : null;
            Shot shot = layer != null && layer.recorded() != null ? layer.recorded() : restored;
            if (shot != null) fcs.put("shot", shot.save());
        }
        tag.put("fireControl", fcs);
    }

    void read(CompoundTag tag, boolean clientPacket) {
        CompoundTag fcs = tag.getCompound("fireControl");
        shownRange = fcs.contains("range") ? fcs.getInt("range") : -1;
        ready = fcs.getBoolean("ready");
        lock = fcs.contains("lockBlock") ? new Lock(new Hit(new Vec3(fcs.getDouble("lx"), fcs.getDouble("ly"), fcs.getDouble("lz")),
                BlockPos.of(fcs.getLong("lockBlock"))), fcs.getBoolean("locked"),
                new Vec3(fcs.getFloat("leadX"), fcs.getFloat("leadY"), fcs.getFloat("leadZ"))) : null;
        round = fcs.getString("round");
        targetSpeed = fcs.getFloat("targetSpeed");
        gunLadder = floats(fcs.getIntArray("gunLadder"));
        mgLadder = floats(fcs.getIntArray("mgLadder"));
        gunTicks = floats(fcs.getIntArray("gunTicks"));
        gunSide = floats(fcs.getIntArray("gunSide"));
        mgSide = floats(fcs.getIntArray("mgSide"));
        Map<String, Ballistics.Flight> read = new HashMap<>();
        CompoundTag byKind = fcs.getCompound("kinds");
        for (String kind : byKind.getAllKeys()) {
            CompoundTag t = byKind.getCompound(kind);
            read.put(kind, new Ballistics.Flight(floats(t.getIntArray("drops")), floats(t.getIntArray("sides")), floats(t.getIntArray("ticks"))));
        }
        kinds = read;
        Map<String, String> labels = new HashMap<>();
        CompoundTag named = fcs.getCompound("names");
        for (String kind : named.getAllKeys()) labels.put(kind, named.getString(kind));
        names = labels;
        drop = fcs.contains("dropX") ? new Vector3f(fcs.getFloat("dropX"), fcs.getFloat("dropY"), fcs.getFloat("dropZ")) : null;
        bore = fcs.contains("ax") ? new Vector3f(fcs.getFloat("ax"), fcs.getFloat("ay"), fcs.getFloat("az")) : null;
        if (!clientPacket && fcs.contains("shot")) {
            restored = Shot.load(fcs.getCompound("shot"));
        }
    }
}
