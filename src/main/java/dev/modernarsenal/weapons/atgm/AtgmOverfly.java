package dev.modernarsenal.weapons.atgm;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * A top-attack missile that flies over its target: it is steered above the point it is guided to, and its sensor sets
 * it off downward over the middle of the vehicle (all the Sable bodies joined to one another) it passes, over a living
 * being or over the crosshair point.
 */
final class AtgmOverfly {

    /** How high above its target the sensor still sees it, blocks. */
    private static final double REACH = 10;
    /** How far aside of a living being or the crosshair point the missile may pass and still go off, blocks. */
    private static final double NEAR = 1.5;
    /** How far above the roof of a targeted vehicle the missile flies at least, blocks. */
    private static final double CLEARANCE = 1;
    /** Where along its range a fire-and-forget missile's arch crests, and how far ahead of itself it steers, blocks. */
    private static final double ARC_APEX = 0.40, ARC_AHEAD = 8;
    /** How steeply the arch's shoulder starts to fall and how steep the dive onto the target gets, degrees. */
    private static final double ARC_SHOULDER = Math.toRadians(12), ARC_DIVE = Math.toRadians(84);
    /** How long the straight final dive is, blocks, and how much height is kept spare over the turn, so it stays within {@code max_g}. */
    private static final double ARC_RUN = 1, ARC_MARGIN = 1.15;
    /** Bodies narrower than this both ways are wreckage, not a vehicle. */
    private static final double MIN_SIZE = 2;

    /** How far from under itself the missile looks for a block to strike, how many charges it has and how far apart they strike. */
    private static final double SEARCH = 3, APART = 1.5;
    private static final int CHARGES = 2;

    /** Where the missile goes off, and the points its charges are shot at. */
    record Shot(Vec3 at, List<Vec3> aims) {}

    private AtgmOverfly() {}

    /** The target raised by the missile's height, over the roof when it is on a vehicle. */
    static Atgm.Target above(ServerLevel level, AtgmType type, Atgm.Target target) {
        double y = target.point().y + type.overfly();
        double roof = roof(level, target.mark() != null ? target.mark() : target.point());
        if (!Double.isNaN(roof)) y = Math.max(y, roof + CLEARANCE);
        return new Atgm.Target(new Vec3(target.point().x, y, target.point().z), target.velocity(), target.locked(), target.mark());
    }

    /**
     * Where a fire-and-forget top-attack missile steers: a point on its arch, {@code ARC_AHEAD} blocks short of it
     * along the bearing to the target and then ahead down the curve. The arch rises from {@code start} to its crest
     * at {@code ARC_APEX} of the range, {@code overfly} above the target and at least {@code CLEARANCE} over a
     * targeted roof, then its gently falling top rounds over into a dive of {@code ARC_DIVE} onto the target
     * ({@link Arch}); the turn is kept inside {@code max_g} and the dive is lowered only when the range or the
     * height leaves no room for it.
     */
    static Atgm.Target arc(ServerLevel level, AtgmType type, Atgm.Target target, Vec3 start, Vec3 at) {
        Vec3 point = target.point();
        double dx = point.x - at.x, dz = point.z - at.z;
        double apart = Math.sqrt(dx * dx + dz * dz);
        if (apart < 1e-6) return target;
        double bx = dx / apart, bz = dz / apart;
        double range = Math.max(Math.sqrt((point.x - start.x) * (point.x - start.x) + (point.z - start.z) * (point.z - start.z)), 1e-3);
        double peak = Math.max(start.y, point.y + type.overfly());
        double roof = roof(level, target.mark() != null ? target.mark() : point);
        if (!Double.isNaN(roof)) peak = Math.max(peak, roof + CLEARANCE);
        double ahead = Math.max(0, apart - ARC_AHEAD);
        double y = new Arch(range, start.y, point.y, peak, type).y(Mth.clamp(range - ahead, 0, range));
        return new Atgm.Target(new Vec3(point.x - bx * ahead, y, point.z - bz * ahead), target.velocity(), target.locked(), target.mark());
    }

    /**
     * The vertical profile of a top-attack arch over the horizontal range {@code length}, from {@code fromY} to
     * {@code toY}: a quarter-sine climb to the crest at {@code ARC_APEX} of the range, a power-law top falling to a
     * shoulder at {@code ARC_SHOULDER}, a round bend of the turn radius to {@code theta}, then a straight dive.
     * On a short range the top is level and the bend starts from level; if the height cannot fit the turn at all,
     * the dive angle and straight run give way first.
     */
    private static final class Arch {
        /** Height at the crest, where the crest is, where the top starts bending, how far the bend runs and how high it starts. */
        private final double peak, crestX, bendX, bendEnd, bendY;
        /** The falling top between the crest and the bend: its span, the height it loses and the power of the fall. */
        private final double span, drop, power;
        /** Turn radius, the angle the bend starts at, the dive angle and how far the range reaches. */
        private final double radius, shoulder, theta, length, fromY, toY;

        Arch(double length, double fromY, double toY, double peak, AtgmType type) {
            this.length = length;
            this.fromY = fromY;
            this.toY = toY;
            this.peak = peak;
            double speed = Math.max(type.maxSpeed(), 0.1), g = Math.max(type.maxG(), 1e-6);
            radius = speed * speed / (g * AtgmMissile.G) * ARC_MARGIN;
            double th = ARC_DIVE, be = ARC_SHOULDER;
            double height = peak - toY;
            // not enough height to turn onto the full dive: flatten the dive to what the height allows
            if (height < radius * (1 - Math.cos(th))) {
                th = Math.acos(Mth.clamp(1 - height / radius, -1, 1));
                be = Math.min(be, th);
            }
            double run = Math.max(0, Math.min(ARC_RUN, 0.25 * length));
            double bent = radius * (Math.cos(be) - Math.cos(th));
            // the straight dive and then the shoulder give way before the bend does
            if (bent + run * Math.tan(th) > height) run = Math.max(0, (height - bent) / Math.tan(th));
            if (bent + run * Math.tan(th) > height) {
                be = 0;
                bent = radius * (1 - Math.cos(th));
                if (bent + run * Math.tan(th) > height) run = Math.max(0, (height - bent) / Math.tan(th));
            }
            double shoulderAngle = be;
            double bend = length - radius * (Math.sin(th) - Math.sin(be)) - run;
            double crest = Math.max(0, Math.min(ARC_APEX * length, bend));
            double top = Math.max(0, height - bent - run * Math.tan(th));
            double falling = be > 1e-9 && bend > crest && top > 1e-9 ? Math.tan(be) * (bend - crest) / top : Double.POSITIVE_INFINITY;
            if (falling < 1) {
                // too short for a falling top: the crest is level and the bend starts from level
                shoulderAngle = 0;
                bend = length - radius * Math.sin(th) - run;
                crest = Math.max(0, Math.min(ARC_APEX * length, bend));
                top = 0;
                falling = Double.POSITIVE_INFINITY;
            }
            theta = th;
            shoulder = shoulderAngle;
            crestX = crest;
            bendX = Math.max(crest, bend);
            bendEnd = bendX + radius * (Math.sin(th) - Math.sin(shoulderAngle));
            bendY = peak - top;
            span = Math.max(0, bendX - crestX);
            drop = top;
            power = falling;
        }

        /** The height of the profile {@code x} blocks along the range. */
        double y(double x) {
            if (x <= 0) return fromY;
            if (x >= length) return toY;
            if (x <= crestX) return fromY + (peak - fromY) * Math.sin(Math.PI / 2 * x / crestX);
            if (x <= bendX) return span <= 1e-9 ? peak : peak - drop * Math.pow((x - crestX) / span, power);
            if (x <= bendEnd) {
                double phi = Math.asin(Mth.clamp(Math.sin(shoulder) + (x - bendX) / radius, -1, 1));
                return bendY - radius * (Math.cos(shoulder) - Math.cos(phi));
            }
            return toY + (length - x) * Math.tan(theta);
        }
    }

    /** The highest roof of the Sable bodies holding {@code at} (with the bodies joined to them), NaN for none. */
    private static double roof(ServerLevel level, Vec3 at) {
        double roof = Double.NaN;
        Set<SubLevel> seen = new HashSet<>();
        for (SubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (body.isRemoved() || seen.contains(body) || !body.boundingBox().toMojang().inflate(1).contains(at)) continue;
            double top = vehicle(body, seen).maxY;
            roof = Double.isNaN(roof) ? top : Math.max(roof, top);
        }
        return roof;
    }

    /**
     * The first thing the missile passes over this tick: a vehicle's middle, a living being in sight below or the point
     * the crosshair is on; with a lock, only the locked vehicle.
     */
    static Optional<Shot> over(ServerLevel level, AtgmMissile missile, Vec3 from, Vec3 to, @Nullable Atgm.Target target) {
        Vec3 way = to.subtract(from);
        if (way.horizontalDistanceSqr() < 1e-6) return Optional.empty();
        boolean locked = target != null && target.locked();
        List<AABB> boxes = new ArrayList<>();
        double first = 1;
        Function<Vec3, List<Vec3>> aims = null;
        Set<SubLevel> seen = new HashSet<>();
        for (SubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (body.isRemoved() || seen.contains(body)) continue;
            Set<SubLevel> parts = new HashSet<>();
            AABB box = vehicle(body, parts);
            seen.addAll(parts);
            if (box.getXsize() < MIN_SIZE && box.getZsize() < MIN_SIZE) continue;
            boxes.add(box);
            if (locked && !box.inflate(1).contains(target.point())) continue;
            double t = along(box.getCenter(), from, way);
            if (t < 0 || t >= first) continue;
            Vec3 at = from.add(way.scale(t));
            if (at.x < box.minX || at.x > box.maxX || at.z < box.minZ || at.z > box.maxZ
                    || at.y < box.minY || at.y > box.maxY + REACH) continue;
            first = t;
            aims = point -> aims(level, missile, point, new Vec3(way.x, 0, way.z).normalize(), box, parts);
        }
        if (!locked) {
            AABB below = new AABB(from, to).inflate(NEAR, 0, NEAR).expandTowards(0, -REACH - 2, 0);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, below,
                    e -> e.isAlive() && !e.isSpectator() && e != missile.getOwner())) {
                Vec3 middle = e.getBoundingBox().getCenter();
                // those aboard a vehicle are the vehicle's
                if (boxes.stream().anyMatch(box -> box.contains(middle))) continue;
                double t = along(middle, from, way);
                if (t < 0 || t >= first) continue;
                Vec3 at = from.add(way.scale(t));
                if (!passes(at, middle, NEAR + e.getBbWidth() / 2) || level.clip(new ClipContext(at, middle,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, missile)).getType() != HitResult.Type.MISS) continue;
                first = t;
                aims = point -> List.of(beyond(point, middle));
            }
        }
        if (!locked && target != null && boxes.stream().noneMatch(box -> box.inflate(1).contains(target.mark()))) {
            double t = along(target.mark(), from, way);
            if (t >= 0 && t < first && passes(from.add(way.scale(t)), target.mark(), NEAR)) {
                first = t;
                aims = point -> List.of(beyond(point, target.mark()));
            }
        }
        if (aims == null) return Optional.empty();
        Vec3 at = from.add(way.scale(first));
        List<Vec3> points = aims.apply(at);
        return points.isEmpty() ? Optional.empty() : Optional.of(new Shot(at, points));
    }

    /** How far along {@code way}, seen from above, the missile is abreast of {@code point}; 0 to 1 is this tick. */
    private static double along(Vec3 point, Vec3 from, Vec3 way) {
        return ((point.x - from.x) * way.x + (point.z - from.z) * way.z) / way.horizontalDistanceSqr();
    }

    /** Whether {@code at} is over {@code point}: not higher than the sensor sees, not farther aside than {@code aside}. */
    private static boolean passes(Vec3 at, Vec3 point, double aside) {
        double up = at.y - point.y;
        return up >= 0 && up <= REACH && at.subtract(point).horizontalDistanceSqr() <= aside * aside;
    }

    /** A point a block past {@code point}, so a charge shot from {@code at} does not stop short of it. */
    private static Vec3 beyond(Vec3 at, Vec3 point) {
        return point.add(point.subtract(at).normalize());
    }

    /**
     * Where the charges strike: the points nearest under the missile, along its way first, that have the vehicle's
     * own blocks below them; its middle may be a gap between hull and tracks.
     */
    private static List<Vec3> aims(ServerLevel level, AtgmMissile missile, Vec3 at, Vec3 along, AABB box, Set<SubLevel> vehicle) {
        Vec3 side = new Vec3(-along.z, 0, along.x);
        List<Vec3> aims = new ArrayList<>();
        List<double[]> offsets = new ArrayList<>();
        for (double a = -SEARCH; a <= SEARCH; a += 0.5) for (double s = -SEARCH; s <= SEARCH; s += 0.5) offsets.add(new double[]{a, s});
        offsets.sort(Comparator.comparingDouble(o -> Math.abs(o[0]) + 2 * Math.abs(o[1])));
        for (double[] o : offsets) {
            Vec3 column = at.add(along.scale(o[0])).add(side.scale(o[1]));
            if (aims.stream().anyMatch(other -> other.subtract(column).multiply(1, 0, 1).length() < APART)) continue;
            Vec3 bottom = new Vec3(column.x, box.minY, column.z);
            Vec3 way = bottom.subtract(at);
            BlockHitResult hit = level.clip(new ClipContext(at, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, missile));
            if (way.lengthSqr() < 1e-6 || hit.getType() == HitResult.Type.MISS
                    || !vehicle.contains(Sable.HELPER.getContaining(level, hit.getBlockPos()))) continue;
            aims.add(bottom);
            if (aims.size() == CHARGES) break;
        }
        return aims;
    }

    /** The bounds of a body and all joined to it, which are added to {@code seen}. */
    private static AABB vehicle(SubLevel body, Set<SubLevel> seen) {
        AABB box = body.boundingBox().toMojang();
        seen.add(body);
        for (SubLevel part : SubLevelHelper.getConnectedChain(body)) {
            seen.add(part);
            if (!part.isRemoved()) box = box.minmax(part.boundingBox().toMojang());
        }
        return box;
    }
}
