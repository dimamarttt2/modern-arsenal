package dev.modernarsenal.optics.ballistics;

import dev.modernarsenal.mount.Seat;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The laying computer of one cannon: what it fires (read from what is loaded and from its own shots, which give the
 * speed other mods may set) and where its barrel must point for the shell to come down on a point. One per cannon,
 * shared by every sight linked to it and by the cannon's own bus port, so both lay the gun the same way. Shots are
 * kept in the block space of the cannon's body: they ride the gun.
 */
public final class GunLayer {

    /** A shot belongs to a cannon when it leaves this close to it. */
    private static final double MATCH = 32;
    /** ...and this close to the line of its barrel (a mount stands a block below it before the load is read). */
    private static final double OFF_BARREL = 3;
    /** Weight of a new shot in the barrel axis, which has the spread in it. */
    private static final double AXIS_WEIGHT = 0.3;
    /**
     * Shots of one round a mean speed is taken over: CBC and arrows scatter each shot's speed by a percent or two, and
     * at long range a percent is a fair part of a degree.
     */
    private static final int AVERAGE_SHOTS = 50;
    /** Shots this close leave the same muzzle: the two barrels of a dual cannon stand up to a block apart. */
    private static final double SAME_MUZZLE = 1.1;
    private static final int LOAD_TICKS = 5;
    /** A load with fewer charges of the same round is taken once it has stood this long. */
    private static final int SETTLE_TICKS = 60;
    private static final int RESOLVE_TICKS = 10;
    /** A block of the own vehicle this close ahead of the muzzle holds the fire. */
    private static final double CLEAR = 24;

    private static final Map<ServerLevel, Map<BlockPos, GunLayer>> LAYERS = new WeakHashMap<>();

    private final BlockPos cannon;
    /** Last shot as it left the muzzle: its speed is the one other mods may have set. */
    private Shot recorded;
    /** Shots of the recorded round averaged so far. */
    private int samples;
    /** What the cannon would fire now, read from what is loaded in it. */
    private Shot loaded;
    private long loadedTick = Long.MIN_VALUE;
    /** Where the mount held the cannon when the load was read, null off a mount. */
    private Vec3 loadedSeat;
    private Shot pending;
    private long pendingTick;
    private Shot modelled;
    private Ballistics.ShotModel model;
    /** Bumped on every new shot or load: the solvers solve again. */
    private int generation;
    private final Solver sights = new Solver();
    private String round = "";

    private GunLayer(BlockPos cannon) {
        this.cannon = cannon.immutable();
    }

    /** A new layer starts from the shot its cannon was last laid for, so a restart does not wait for a shot. */
    public static synchronized GunLayer of(ServerLevel level, BlockPos cannon) {
        return LAYERS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(cannon.immutable(), pos -> {
            GunLayer layer = new GunLayer(pos);
            layer.recorded = GunMemory.get(level).shot(pos);
            if (layer.recorded == null) layer.recorded = layer.borrowed(level, null);
            return layer;
        });
    }

    /**
     * A cannon fired: only the layer of the cannon it left records it, the one whose barrel the shot leaves along
     * (cannons on neighbouring mounts stand within reach of each other's shots). Position and velocity are in the
     * frame the projectile was spawned in (a body's block space or the world).
     */
    public static void record(ServerLevel level, Vec3 pos, Vec3 velocity, Shot shot) {
        if (velocity.lengthSqr() < 1e-6) return;
        List<GunLayer> layers;
        synchronized (GunLayer.class) {
            Map<BlockPos, GunLayer> all = LAYERS.get(level);
            if (all == null) return;
            all.keySet().removeIf(p -> level.isLoaded(p) && level.getBlockEntity(p) == null);
            layers = List.copyOf(all.values());
        }
        GunLayer best = null;
        Vec3[] bestLocal = null;
        double bestOff = Double.MAX_VALUE;
        for (GunLayer layer : layers) {
            Vec3[] local = layer.toCannon(level, pos, velocity);
            double off = layer.offBarrel(local[0], local[1].normalize());
            if (off < bestOff) {
                best = layer;
                bestLocal = local;
                bestOff = off;
            }
        }
        if (best != null) best.learn(level, bestLocal, shot);
    }

    /**
     * How far a shot leaving at a point along a direction is from this cannon's barrel: off the line through the
     * loaded muzzle (the mount before anything was read), and a little for how far along it.
     */
    private double offBarrel(Vec3 pos, Vec3 dir) {
        Vec3 from = (loaded != null ? loaded.muzzle() : Vec3.atCenterOf(cannon)).subtract(pos);
        if (from.length() > MATCH) return Double.MAX_VALUE;
        double along = from.dot(dir);
        double off = from.subtract(dir.scale(along)).length();
        return off > OFF_BARREL ? Double.MAX_VALUE : off + Math.abs(along) * 0.01;
    }

    private void learn(ServerLevel level, Vec3[] local, Shot fired) {
        float power = loaded != null && loaded.type().equals(fired.type()) ? loaded.power() : -1;
        double reach = loaded != null ? loaded.reach() : 0;
        Vec3 dir = local[1].normalize();
        double speed = local[1].length();
        Shot last = recorded;
        boolean same = last != null && last.type().equals(fired.type()) && last.power() == power
                && last.muzzle().distanceTo(local[0]) < SAME_MUZZLE;
        samples = same ? Math.min(samples + 1, AVERAGE_SHOTS) : 1;
        double w = 1.0 / samples;
        Vec3 axis = same ? last.axis().scale(1 - AXIS_WEIGHT).add(dir.scale(AXIS_WEIGHT)).normalize() : dir;
        // without a pivot the muzzle is where rounds appear, a little apart each shot; with one it turns with the barrel
        Vec3 muzzle = same && reach <= 0 ? last.muzzle().add(local[0].subtract(last.muzzle()).scale(w)) : local[0];
        recorded = new Shot(muzzle, axis, same ? last.speed() + (speed - last.speed()) * w : speed, power,
                fired.type(), fired.data(), fired.round(), reach);
        generation++;
        round = fired.round();
        GunMemory.get(level).put(cannon, recorded);
        GunMemory.get(level).putKind(kind(level), fromCentre(recorded));
    }

    /** A point and a direction from the frame they were given in into the block space of the cannon's body. */
    private Vec3[] toCannon(ServerLevel level, Vec3 pos, Vec3 dir) {
        SubLevel at = Sable.HELPER.getContaining(level, pos);
        if (at != null) {
            pos = at.logicalPose().transformPosition(pos);
            dir = at.logicalPose().transformNormal(dir);
        }
        SubLevel body = body(level);
        if (body != null) {
            pos = body.logicalPose().transformPositionInverse(pos);
            dir = body.logicalPose().transformNormalInverse(dir);
        }
        return new Vec3[]{pos, dir};
    }

    /** Reads the loaded cannon now and then: the round, its charge, the muzzle and the axis. */
    public void readLoaded(ServerLevel level) {
        long now = level.getGameTime();
        if (now < loadedTick + LOAD_TICKS) return;
        loadedTick = now;
        Shot read = Ballistics.loaded(level, cannon);
        if (read == null) read = GunTables.shot(level, cannon);
        Vec3[] local = read == null ? null : toCannon(level, read.muzzle(), read.axis());
        Shot next = local == null ? null : read.at(local[0], local[1].normalize());
        // empty while reloading: the layer stays on the last load
        if (next == null || same(next, loaded)) {
            pending = null;
            return;
        }
        // the same round with fewer charges is most likely a barrel still being loaded: held a moment, so the barrel
        // does not swing down and back up; any other change is taken at once
        if (loaded != null && next.type().equals(loaded.type()) && next.power() < loaded.power()) {
            if (!same(next, pending)) {
                pending = next;
                pendingTick = now;
                return;
            }
            if (now < pendingTick + SETTLE_TICKS) return;
        }
        pending = null;
        loaded = next;
        loadedSeat = seat(level);
        if (recorded == null || !recorded.type().equals(loaded.type())) {
            GunMemory.get(level).put(cannon, loaded);
            Shot learned = borrowed(level, loaded.type());
            if (learned != null && learned.sameLoad(loaded)) recorded = learned;
        }
        generation++;
        round = loaded.round();
    }

    /** The block id of the cannon: guns of one kind fire alike. */
    private String kind(ServerLevel level) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(cannon).getBlock()).toString();
    }

    private Shot fromCentre(Shot shot) {
        return shot.at(shot.muzzle().subtract(Vec3.atCenterOf(cannon)), shot.axis());
    }

    /**
     * The last shot of a gun of this kind (of this projectile, if given), laid on this cannon: the muzzle as far along
     * its own barrel as it was along the other's, on the live barrel if it can be read.
     */
    private Shot borrowed(ServerLevel level, ResourceLocation type) {
        if (!level.isLoaded(cannon)) return null;
        Shot kind = GunMemory.get(level).kind(kind(level), type);
        if (kind == null) return null;
        Vec3 live = Ballistics.axis(level, cannon);
        Vec3 axis = live == null ? kind.axis() : toCannon(level, Vec3.atCenterOf(cannon), live)[1].normalize();
        Vec3 muzzle = Vec3.atCenterOf(cannon).add(axis.scale(kind.muzzle().dot(kind.axis())));
        return kind.at(muzzle, axis);
    }

    private static boolean same(Shot a, Shot b) {
        return b != null && a.sameLoad(b) && a.muzzle().distanceTo(b.muzzle()) < 0.01 && a.axis().distanceTo(b.axis()) < 1e-4;
    }

    /**
     * The shot to lay for: the loaded one, at the speed it was really fired with last time if the same round with
     * the same charge was fired; the last fired one when nothing can be read from the cannon.
     */
    public Shot shot() {
        if (loaded == null) return recorded;
        return loaded.sameLoad(recorded) ? loaded.withSpeed(recorded.speed()) : loaded;
    }

    /** A new load is still settling: the barrel is not laid for what will be fired. */
    public boolean settling() {
        return pending != null;
    }

    /** Letter of the round: Б armour piercing, К shaped charge, О high explosive. */
    public String round() {
        return round;
    }

    public Shot recorded() {
        return recorded;
    }

    /** A shot saved with a sight, taken while nothing has been fired since. */
    public void restore(Shot shot) {
        if (recorded == null) recorded = shot;
    }

    public Ballistics.ShotModel model(ServerLevel level) {
        Shot shot = shot();
        if (shot == null) return null;
        if (modelled == null || !modelled.type().equals(shot.type()) || modelled.data() != shot.data()) {
            model = Ballistics.model(level, shot);
            modelled = shot;
        }
        return model;
    }

    /** How far the shot at hand carries over level ground, blocks; 0 while it is not known. */
    public int reach(ServerLevel level) {
        Ballistics.ShotModel model = model(level);
        if (model == null) return 0;
        if (model != ranged) {
            ranged = model;
            range = (int) Ballistics.farthest(model, pivot(level), shot().speed());
        }
        return range;
    }

    private Ballistics.ShotModel ranged;
    private int range;

    /** The muzzle in the world now, null before the shot is known. */
    public Vec3 muzzle(ServerLevel level) {
        Shot shot = shot();
        return shot == null ? null : toWorld(level, shot.muzzle());
    }

    /** The point the barrel turns about, in the world, null before the shot is known. */
    public Vec3 pivot(ServerLevel level) {
        Shot shot = shot();
        if (shot == null) return null;
        Vec3 pivot = shot.muzzle().subtract(shot.axis().scale(shot.reach()));
        Vec3 seat = loaded == null || loadedSeat == null ? null : seat(level);
        // a mount has carried it on since the load was read
        return toWorld(level, seat == null ? pivot : pivot.add(seat).subtract(loadedSeat));
    }

    private Vec3 seat(ServerLevel level) {
        return Seat.at(level, cannon).map(s -> s.move(s.of().getCenter(), 1)).orElse(null);
    }

    /** The barrel's world direction now: the live axis of a cannon on a mount, else the shot's; null with neither. */
    public Vec3 axis(ServerLevel level) {
        Vec3 live = Ballistics.axis(level, cannon);
        if (live != null) return live;
        Shot shot = shot();
        return shot == null ? null : toWorldDir(level, shot.axis());
    }

    /**
     * The world direction the barrel has to point for the shell to land on {@code target} (along the line to it when
     * the shell cannot get there); null before the shot and its flight are known.
     */
    public Vec3 aim(ServerLevel level, Vec3 target) {
        Aim aim = solve(level, target);
        return aim == null ? null : aim.dir();
    }

    /** The same with the flight time. */
    public Aim solve(ServerLevel level, Vec3 target) {
        return sights.solve(level, target);
    }

    /** Where a shell fired now along the live barrel comes down on the world; null before the shot is known. */
    public Ballistics.Crossing fall(ServerLevel level) {
        Shot shot = shot();
        Ballistics.ShotModel model = model(level);
        Vec3 axis = axis(level);
        if (model == null || axis == null) return null;
        Vec3 muzzle = pivot(level).add(axis.scale(shot.reach()));
        SubLevel own = body(level);
        List<SubLevel> crew = own == null ? List.of() : List.copyOf(SubLevelHelper.getConnectedChain(own));
        return Ballistics.fall(level, model, muzzle, axis.scale(shot.speed()), crew);
    }

    /** A superstructure of the own vehicle ahead of the muzzle, with the barrel along {@code dir}; the shot has to be known. */
    public boolean blocked(ServerLevel level, Vec3 dir) {
        Vec3 muzzle = pivot(level).add(dir.scale(Math.max(shot().reach(), 1.5) + 0.5));
        var hit = level.clip(new ClipContext(muzzle, muzzle.add(dir.scale(CLEAR)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK || Seat.at(level, hit.getBlockPos()).isPresent()) return false;
        SubLevel own = body(level), there = Sable.HELPER.getContaining(level, hit.getBlockPos());
        // a gun standing in the world has the world's blocks for its own
        return own == null ? there == null : there != null && SubLevelHelper.getConnectedChain(own).contains(there);
    }

    /** A solver of its own, for a caller that lays for other points than the sights: each keeps its last solution. */
    public Solver solver() {
        return new Solver();
    }

    /**
     * Where the barrel has to point for the shell to land on a target: the world direction, the flight time in ticks
     * and whether the shell gets there at all (if not, the direction is the line to the target and the time -1).
     */
    public record Aim(Vec3 dir, double ticks, boolean reaches) {}

    /** Solves the layer's shot to a target, again only when the target, the barrel or the shot has moved. */
    public final class Solver {
        private Vec3 target;
        private Vec3 pivot;
        private Aim solved;
        private long tick = Long.MIN_VALUE;
        private int solvedGeneration;

        /** Null before the shot and its flight are known. */
        public Aim solve(ServerLevel level, Vec3 to) {
            Shot shot = shot();
            Ballistics.ShotModel model = model(level);
            if (model == null) return null;
            // solved from the point the barrel turns about, with the muzzle where it will be once laid: from the
            // muzzle as it stands, the solution moves with the barrel, and close up it chases itself
            Vec3 at = pivot(level);
            long now = level.getGameTime();
            if (solved == null || now >= tick + RESOLVE_TICKS || solvedGeneration != generation
                    || moved(to, target, 1e-4 * to.distanceTo(at)) || moved(at, pivot, 0.02)) {
                solved = lay(model, shot, at, to);
                target = to;
                pivot = at;
                tick = now;
                solvedGeneration = generation;
            }
            return solved;
        }
    }

    private static Aim lay(Ballistics.ShotModel model, Shot shot, Vec3 pivot, Vec3 target) {
        var first = Ballistics.solve(model, pivot, target, shot.speed());
        if (first.isEmpty()) return new Aim(target.subtract(pivot).normalize(), -1, false);
        if (shot.reach() <= 0) return new Aim(first.get().dir(), first.get().ticks(), true);
        Vec3 muzzle = pivot.add(first.get().dir().scale(shot.reach()));
        var laid = Ballistics.solve(model, muzzle, target, shot.speed()).orElse(first.get());
        return new Aim(laid.dir(), laid.ticks(), true);
    }

    private static boolean moved(Vec3 now, Vec3 before, double tolerance) {
        return before == null || now.distanceToSqr(before) > tolerance * tolerance;
    }

    public Vec3 toWorld(ServerLevel level, Vec3 local) {
        SubLevel body = body(level);
        return body == null ? local : body.logicalPose().transformPosition(local);
    }

    public Vec3 toWorldDir(ServerLevel level, Vec3 local) {
        SubLevel body = body(level);
        return body == null ? local : body.logicalPose().transformNormal(local);
    }

    private SubLevel body(ServerLevel level) {
        return Sable.HELPER.getContaining(level, cannon);
    }
}
