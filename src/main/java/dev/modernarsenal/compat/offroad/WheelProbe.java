package dev.modernarsenal.compat.offroad;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * What a round tire touches, in the frame of the body its mount stands on: the ground under the whole arc of the tire
 * and across its width, and walls ahead, behind and outside. Bodies of the same vehicle are seen through.
 */
final class WheelProbe {

    /** A touched point; {@code normal} is the face's, {@code other} the body hit (null: the world). */
    record Hit(Vector3d point, Vector3d normal, SubLevel other, Vec3 otherPoint, BlockPos block, boolean inside) {}

    /** {@code depth}: how far the tire is into the wall. */
    record Wall(Hit hit, double depth) {}

    /** {@code extension}: how far the axle drops until the tire meets the ground, blocks; {@code ground} null in the air. */
    record Result(double extension, Hit ground, List<Wall> walls) {}

    /** The axle's lowest drop still felt as ground, as in offroad. */
    static final double REACH = 0.9;
    /** Stations along the tire, share of the radius. */
    private static final double[] ALONG = {0.0, -0.5, 0.5, -0.9, 0.9};

    private final Level level;
    private final Pose3dc pose;
    private final Collection<SubLevel> crew;

    WheelProbe(Level level, Pose3dc pose, Collection<SubLevel> crew) {
        this.level = level;
        this.pose = pose;
        this.crew = crew;
    }

    /**
     * {@code axle} is the wheel's centre at zero extension, {@code last} its extension a step ago; {@code forward} and
     * {@code outward} are the steered wheel's directions.
     */
    Result probe(Vector3d axle, double last, double radius, Vector3d forward, Vector3d outward) {
        double halfWidth = Math.min(0.45, 0.3 * radius);
        double top = 0.25 * radius + ArsenalWheelBlockEntity.STOP;
        double best = Double.MAX_VALUE;
        Hit ground = null;
        int buried = 0;
        for (double along : ALONG) {
            double x = along * radius;
            double arc = Math.sqrt(radius * radius - x * x);
            // higher than this against the axle it is a wall to the tire, not ground
            double limit = radius * (0.25 - 0.39 * Math.abs(along)) - last;
            for (int side = -1; side <= 1; side += 2) {
                Vector3d from = new Vector3d(axle).fma(x, forward).fma(side * halfWidth, outward).add(0, top, 0);
                Hit hit = cast(from, new Vector3d(from).sub(0, top + REACH + arc + 0.05, 0));
                if (hit == null) continue;
                if (hit.inside()) {
                    if (along == 0 && ++buried == 2) {
                        return new Result(-top - arc, new Hit(hit.point(), new Vector3d(0, 1, 0), hit.other(),
                                hit.otherPoint(), hit.block(), true), List.of());
                    }
                    continue;
                }
                double height = hit.point().y - axle.y;
                if (hit.normal().y < 0.5 || height > limit) continue;
                double extension = -height - arc;
                if (extension < best) {
                    best = extension;
                    ground = hit;
                }
            }
        }
        if (best > REACH) ground = null;

        List<Wall> walls = new ArrayList<>(2);
        Vector3d centre = new Vector3d(axle).sub(0, last, 0);
        wall(walls, centre, forward, radius);
        wall(walls, centre, new Vector3d(forward).negate(), radius);
        wall(walls, centre, outward, halfWidth);
        return new Result(best, ground, walls);
    }

    private void wall(List<Wall> walls, Vector3d centre, Vector3d direction, double length) {
        Hit hit = cast(centre, new Vector3d(centre).fma(length, direction));
        if (hit == null || hit.inside() || Math.abs(hit.normal().y) >= 0.5) return;
        double depth = (length - hit.point().distance(centre)) * -hit.normal().dot(direction);
        if (depth > 0) walls.add(new Wall(hit, depth));
    }

    private Hit cast(Vector3d from, Vector3d to) {
        ClipContext clip = new ClipContext(new Vec3(from.x, from.y, from.z), new Vec3(to.x, to.y, to.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        ((ClipContextExtension) clip).sable$setSubLevelIgnoring(crew::contains);
        BlockHitResult result = level.clip(clip);
        if (result.getType() == HitResult.Type.MISS) return null;
        Vec3 at = result.getLocation();
        SubLevel other = Sable.HELPER.getContaining(level, at);
        Vec3 world = other == null ? at : other.logicalPose().transformPosition(at);
        Vec3 local = pose.transformPositionInverse(world);
        Direction face = result.getDirection();
        Vector3d normal = new Vector3d(face.getStepX(), face.getStepY(), face.getStepZ());
        if (other != null) other.logicalPose().transformNormal(normal);
        pose.transformNormalInverse(normal);
        return new Hit(new Vector3d(local.x, local.y, local.z), normal, other, at, result.getBlockPos(), result.isInside());
    }
}
