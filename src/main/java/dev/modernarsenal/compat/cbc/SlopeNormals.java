package dev.modernarsenal.compat.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The true surface under a hit on a shaped block (a copycat slope or wedge, a framed collapsible block): CBC takes the
 * face of the cell that was hit, so a slope counts as flat armour. The shape is probed along the face's normal a few
 * pixels to each side of the hit, and the plane through those surface points is the armour's slope. Block space.
 */
public final class SlopeNormals {

    /** How far to each side of the hit the surface is probed, blocks. */
    private static final double PROBE = 4 / 16.0;
    /** Below this tilt the face itself is kept. */
    private static final double FLAT = 0.999;

    /** The surface normal at the hit, facing out; null on a flat face or where the shape gives no surface. */
    @Nullable
    public static Vec3 surface(Level level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        if (shape.isEmpty()) return null;
        Direction face = hit.getDirection();
        Vec3 out = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 at = hit.getLocation();
        Vec3[] across = tangents(face.getAxis());
        Vec3 a = slope(shape, pos, at, out, across[0]);
        Vec3 b = slope(shape, pos, at, out, across[1]);
        if (a == null || b == null) return null;
        Vec3 normal = a.cross(b);
        if (normal.lengthSqr() < 1e-8) return null;
        normal = normal.normalize();
        if (normal.dot(out) < 0) normal = normal.reverse();
        return normal.dot(out) >= FLAT ? null : normal;
    }

    /** The surface's run along {@code dir} through the hit, from points probed on both sides (or one, at an edge). */
    @Nullable
    private static Vec3 slope(VoxelShape shape, BlockPos pos, Vec3 at, Vec3 out, Vec3 dir) {
        Vec3 plus = surfaceAt(shape, pos, at.add(dir.scale(PROBE)), out);
        Vec3 minus = surfaceAt(shape, pos, at.subtract(dir.scale(PROBE)), out);
        if (plus != null && minus != null) return plus.subtract(minus);
        if (plus != null) return plus.subtract(at);
        if (minus != null) return at.subtract(minus);
        return null;
    }

    /** Where a ray coming in against {@code out} through {@code point} meets the shape. */
    @Nullable
    private static Vec3 surfaceAt(VoxelShape shape, BlockPos pos, Vec3 point, Vec3 out) {
        BlockHitResult hit = shape.clip(point.add(out), point.subtract(out), pos);
        return hit == null ? null : hit.getLocation();
    }

    private static Vec3[] tangents(Direction.Axis axis) {
        return switch (axis) {
            case X -> new Vec3[]{new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
            case Y -> new Vec3[]{new Vec3(1, 0, 0), new Vec3(0, 0, 1)};
            case Z -> new Vec3[]{new Vec3(1, 0, 0), new Vec3(0, 1, 0)};
        };
    }

    private SlopeNormals() {}
}
