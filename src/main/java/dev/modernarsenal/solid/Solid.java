package dev.modernarsenal.solid;

import dev.modernarsenal.core.CellVoxels;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Boxes in a block's cell, turned about the cell's centre and then moved. */
public record Solid(List<AABB> boxes, Quaternionf turn, Vec3 move) {

    private static final int RES = CellVoxels.RES;

    public Solid(VoxelShape shape, Quaternionf turn, Vec3 move) {
        this(shape.toAabbs(), turn, move);
    }

    /** Where a carrier holds it now, {@code centre} being that of its block's cell. */
    Solid carried(Pose pose, Vec3 centre) {
        return new Solid(boxes, pose.turn(1).mul(turn), pose.move(centre.add(move), 1).subtract(centre));
    }

    /** The voxels the shapes fill, by cell (an offset from the block). */
    public static Map<BlockPos, long[]> voxels(List<Solid> solids) {
        Map<BlockPos, long[]> cells = new HashMap<>();
        for (Solid solid : solids) {
            for (AABB box : solid.boxes) fill(cells, box, solid);
        }
        return cells;
    }

    /** Marks each voxel whose centre lies in the box; a box thinner than a voxel is taken as thick as one. */
    private static void fill(Map<BlockPos, long[]> cells, AABB box, Solid solid) {
        Vector3d centre = new Vector3d(box.getCenter().x - 0.5, box.getCenter().y - 0.5, box.getCenter().z - 0.5);
        Vector3d half = new Vector3d(box.getXsize(), box.getYsize(), box.getZsize()).mul(0.5).max(new Vector3d(0.5 / RES));
        solid.turn.transform(centre).add(0.5 + solid.move.x, 0.5 + solid.move.y, 0.5 + solid.move.z);
        Vector3d reach = new Vector3d();
        for (int i = 0; i < 4; i++) {
            Vector3d corner = new Vector3d(half.x, (i & 1) == 0 ? half.y : -half.y, (i & 2) == 0 ? half.z : -half.z);
            reach.max(solid.turn.transform(corner).absolute());
        }
        Quaternionf back = new Quaternionf(solid.turn).conjugate();
        Vector3d p = new Vector3d();
        for (int x = floor(centre.x - reach.x); x <= floor(centre.x + reach.x); x++) {
            for (int y = floor(centre.y - reach.y); y <= floor(centre.y + reach.y); y++) {
                for (int z = floor(centre.z - reach.z); z <= floor(centre.z + reach.z); z++) {
                    back.transform(p.set(x + 0.5, y + 0.5, z + 0.5).div(RES).sub(centre));
                    if (Math.abs(p.x) > half.x + 1e-4 || Math.abs(p.y) > half.y + 1e-4 || Math.abs(p.z) > half.z + 1e-4) continue;
                    CellVoxels.set(cells.computeIfAbsent(new BlockPos(Math.floorDiv(x, RES), Math.floorDiv(y, RES),
                                    Math.floorDiv(z, RES)), k -> new long[CellVoxels.WORDS]),
                            Math.floorMod(x, RES), Math.floorMod(y, RES), Math.floorMod(z, RES));
                }
            }
        }
    }

    private static int floor(double blocks) {
        return (int) Math.floor(blocks * RES);
    }

    /** One cell's voxels as a collision shape. */
    public static VoxelShape shape(long[] voxels) {
        VoxelShape out = Shapes.empty();
        for (int[] b : CellVoxels.boxes(voxels)) {
            out = Shapes.or(out, Shapes.box(b[0] / 16.0, b[1] / 16.0, b[2] / 16.0, b[3] / 16.0, b[4] / 16.0, b[5] / 16.0));
        }
        return out;
    }
}
