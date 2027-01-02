package dev.modernarsenal.optics.ballistics;

import dev.modernarsenal.Loaded;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * The fire control computer: where to point the barrel so the shell comes down on a point. The flight is stepped
 * tick by tick with the projectile's own forces ({@link ShotModel}), the way the projectile itself moves, so drag,
 * gravity and whatever other mods add to the flight are all in it.
 */
public final class Ballistics {

    /** Acceleration of the projectile {@code tick} ticks into its flight, blocks per tick squared. */
    public interface ShotModel {
        Vec3 accel(int tick, Vec3 position, Vec3 velocity);

        /** How far it moves this tick: CBC and shaolib step {@code v + a/2}; arrows move by the old velocity alone. */
        default Vec3 move(Vec3 velocity, Vec3 accel) {
            return velocity.add(accel.scale(0.5));
        }

        /** Whether a shell going this fast still flies; some mods drop a shell that has slowed down. */
        default boolean alive(Vec3 velocity) {
            return true;
        }
    }

    private static final int MAX_TICKS = 1200;
    private static final int ITERATIONS = 10;
    private static final double TOLERANCE = 0.02;
    /**
     * A shell coming down steeper than 60° has spent its way: past it a flight only falls (an arrow's speed drops a
     * hundredth a tick, so it never goes farther than about a hundred ticks of its speed) and would cross any distance
     * far under the ground.
     */
    private static final double STEEPEST = Math.sin(Math.toRadians(60));

    private static final List<BiFunction<ServerLevel, Shot, ShotModel>> MODELS = new ArrayList<>();
    private static final List<BiFunction<ServerLevel, BlockPos, Shot>> LOADED = new ArrayList<>();
    private static final List<BiFunction<ServerLevel, BlockPos, Vec3>> AXES = new ArrayList<>();

    /**
     * Mods whose cannons can be read give the shot a linked cannon would fire now, from what is loaded in it,
     * with positions in the frame its blocks are in (a body's block space or the world); null when it would not fire.
     */
    public static void registerLoaded(BiFunction<ServerLevel, BlockPos, Shot> loaded) {
        LOADED.add(loaded);
    }

    public static Shot loaded(ServerLevel level, BlockPos cannon) {
        for (BiFunction<ServerLevel, BlockPos, Shot> f : LOADED) {
            Shot shot = f.apply(level, cannon);
            if (shot != null) return shot;
        }
        return null;
    }

    /**
     * Mods whose cannons turn on a mount give the world direction a linked cannon's barrel points now, every tick;
     * null when there is no such barrel.
     */
    public static void registerAxis(BiFunction<ServerLevel, BlockPos, Vec3> axis) {
        AXES.add(axis);
    }

    public static Vec3 axis(ServerLevel level, BlockPos cannon) {
        for (BiFunction<ServerLevel, BlockPos, Vec3> f : AXES) {
            Vec3 axis = f.apply(level, cannon);
            if (axis != null) return axis;
        }
        return null;
    }

    /** Mods whose projectiles are recorded give the model of their shots. */
    public static void registerModel(BiFunction<ServerLevel, Shot, ShotModel> model) {
        MODELS.add(model);
    }

    public static ShotModel model(ServerLevel level, Shot shot) {
        for (BiFunction<ServerLevel, Shot, ShotModel> f : MODELS) {
            ShotModel model = f.apply(level, shot);
            if (model != null) return model;
        }
        return null;
    }

    /** A launch that brings the shell to a target: the unit launch direction and the flight time, ticks. */
    public record Solution(Vec3 dir, double ticks) {}

    /** Where a flight crosses the target's distance or comes down, and when. */
    public record Crossing(Vec3 at, double ticks) {}

    /**
     * Where a shell fired from {@code muzzle} first strikes a block, the bodies in {@code ignore} left out, and when;
     * null if it never does within the loaded world.
     */
    public static Crossing fall(ServerLevel level, ShotModel model, Vec3 muzzle, Vec3 velocity, Collection<SubLevel> ignore) {
        Vec3 pos = muzzle;
        Vec3 vel = velocity;
        for (int t = 0; t < MAX_TICKS; t++) {
            if (!model.alive(vel)) return null;
            Vec3 accel = model.accel(t, pos, vel);
            Vec3 next = pos.add(model.move(vel, accel));
            if (next.y < level.getMinBuildHeight() || !Loaded.between(level, pos, next)) return null;
            ClipContext clip = new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
                    CollisionContext.empty());
            ((ClipContextExtension) (Object) clip).sable$setSubLevelIgnoring(ignore::contains);
            BlockHitResult hit = level.clip(clip);
            if (hit.getType() == HitResult.Type.BLOCK) {
                // a hit on a Sable body comes back in the body's block space
                SubLevel body = Sable.HELPER.getContaining(level, hit.getBlockPos());
                Vec3 at = body == null ? hit.getLocation() : body.logicalPose().transformPosition(hit.getLocation());
                double k = at.distanceTo(pos) / Math.max(1e-9, next.distanceTo(pos));
                return new Crossing(at, t + Math.min(1, k));
            }
            pos = next;
            vel = vel.add(accel);
        }
        return null;
    }

    /**
     * Launch from {@code muzzle} at {@code speed} that brings the shell to {@code target}: the aim point is moved by
     * the miss until the miss is gone. Empty when the shell cannot get that far.
     */
    public static Optional<Solution> solve(ShotModel model, Vec3 muzzle, Vec3 target, double speed) {
        Vec3 aim = target;
        Solution solution = null;
        for (int i = 0; i < ITERATIONS; i++) {
            Vec3 dir = aim.subtract(muzzle).normalize();
            Crossing crossing = reach(model, muzzle, dir.scale(speed), target);
            if (crossing == null) return Optional.empty();
            solution = new Solution(dir, crossing.ticks());
            Vec3 miss = target.subtract(crossing.at());
            if (miss.lengthSqr() < TOLERANCE * TOLERANCE) break;
            aim = aim.add(miss);
        }
        return Optional.ofNullable(solution);
    }

    /** The farthest a shell fired from {@code muzzle} comes back down to the muzzle's height, blocks, as {@link #solve} can lay it. */
    public static double farthest(ShotModel model, Vec3 muzzle, double speed) {
        double best = 0;
        for (int elevation = 1; elevation <= 60; elevation++) {
            double up = Math.toRadians(elevation);
            Vec3 pos = muzzle, vel = new Vec3(Math.cos(up) * speed, Math.sin(up) * speed, 0);
            for (int t = 0; t < MAX_TICKS && vel.x > 0 && !spent(vel) && model.alive(vel); t++) {
                Vec3 accel = model.accel(t, pos, vel), next = pos.add(model.move(vel, accel));
                if (next.y < muzzle.y && vel.y < 0) break;
                pos = next;
                vel = vel.add(accel);
            }
            best = Math.max(best, pos.x - muzzle.x);
        }
        return best;
    }

    /**
     * The point of the flight {@code range} away from {@code eye}, where the shell crosses that distance going out;
     * null when it comes down before.
     */
    public static Vec3 at(ShotModel model, Vec3 muzzle, Vec3 velocity, Vec3 eye, double range) {
        Vec3 pos = muzzle;
        Vec3 vel = velocity;
        double before = pos.distanceTo(eye);
        for (int t = 0; t < MAX_TICKS; t++) {
            if (vel.lengthSqr() < 1e-8 || spent(vel) || !model.alive(vel)) return null;
            Vec3 accel = model.accel(t, pos, vel);
            Vec3 next = pos.add(model.move(vel, accel));
            double after = next.distanceTo(eye);
            if (after >= range && after > before) {
                double k = Math.max(0, (range - before) / Math.max(1e-9, after - before));
                return pos.add(next.subtract(pos).scale(Math.min(1, k)));
            }
            pos = next;
            vel = vel.add(accel);
            before = after;
        }
        return null;
    }

    /**
     * A flight from the muzzle, seen from the eye, every {@code step} of distance from the eye up to {@code count} of
     * them: how far below the eye's line along the launch it passes and how far to its right, as angles, radians, so
     * a sight standing aside from the barrel is in it; and when, ticks. NaN where it no longer gets.
     */
    public record Flight(float[] drops, float[] sides, float[] ticks) {}

    public static Flight flight(ShotModel model, Vec3 eye, Vec3 muzzle, Vec3 velocity, double step, int count) {
        float[] drops = new float[count];
        float[] sides = new float[count];
        float[] ticks = new float[count];
        java.util.Arrays.fill(drops, Float.NaN);
        java.util.Arrays.fill(sides, Float.NaN);
        java.util.Arrays.fill(ticks, Float.NaN);
        Vec3 along = velocity.normalize();
        Vec3 right = new Vec3(-along.z, 0, along.x).normalize();
        Vec3 pos = muzzle;
        Vec3 vel = velocity;
        double before = muzzle.subtract(eye).dot(along);
        int next = 0;
        for (int t = 0; t < MAX_TICKS && next < count; t++) {
            if (vel.lengthSqr() < 1e-8 || spent(vel) || !model.alive(vel)) break;
            Vec3 accel = model.accel(t, pos, vel);
            Vec3 end = pos.add(model.move(vel, accel));
            double after = end.subtract(eye).dot(along);
            if (after <= before) break;
            while (next < count && after >= (next + 1) * step) {
                double k = ((next + 1) * step - before) / (after - before);
                Vec3 at = pos.add(end.subtract(pos).scale(k)).subtract(eye);
                double ahead = at.dot(along);
                double below = -at.subtract(along.scale(ahead)).y;
                drops[next] = (float) Math.atan2(below, ahead);
                sides[next] = (float) Math.atan2(at.dot(right), ahead);
                ticks[next++] = (float) (t + k);
            }
            pos = end;
            vel = vel.add(accel);
            before = after;
        }
        return new Flight(drops, sides, ticks);
    }

    /** Where the flight crosses the target's distance along the line from the muzzle to the target, or null. */
    private static Crossing reach(ShotModel model, Vec3 muzzle, Vec3 velocity, Vec3 target) {
        Vec3 line = target.subtract(muzzle);
        double range = line.length();
        Vec3 along = line.scale(1 / range);
        Vec3 pos = muzzle;
        Vec3 vel = velocity;
        for (int t = 0; t < MAX_TICKS; t++) {
            if (vel.dot(along) <= 0 || spent(vel) || !model.alive(vel)) return null;
            Vec3 accel = model.accel(t, pos, vel);
            Vec3 next = pos.add(model.move(vel, accel));
            double before = pos.subtract(muzzle).dot(along);
            double after = next.subtract(muzzle).dot(along);
            if (after >= range) {
                double k = (range - before) / Math.max(1e-9, after - before);
                return new Crossing(pos.add(next.subtract(pos).scale(k)), t + k);
            }
            pos = next;
            vel = vel.add(accel);
        }
        return null;
    }

    private static boolean spent(Vec3 vel) {
        return vel.y < -STEEPEST * vel.length();
    }

    private Ballistics() {}
}
