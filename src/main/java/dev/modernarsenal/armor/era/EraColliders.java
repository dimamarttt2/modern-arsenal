package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gives a node's modules and stands a solid: each block cell they cross gets an invisible collider block holding the
 * 1/16-block voxels they fill. Only empty cells take one; a cell with a block in it is solid already.
 */
public final class EraColliders {

    private static final int RES = 16;
    static final int WORDS = RES * RES * RES / 64;

    /** Rebuilds the node's colliders to match its parts (server side). */
    public static void sync(EraNodeBlockEntity node) {
        Level level = node.getLevel();
        if (level == null || level.isClientSide) return;
        BlockPos origin = node.getBlockPos();
        Map<BlockPos, long[]> want = voxels(level, node.parts());
        Set<BlockPos> placed = new HashSet<>();
        for (BlockPos offset : node.colliders()) {
            if (!want.containsKey(offset)) clear(level, origin.offset(offset));
        }
        BlockState collider = ArmorRegistries.ERA_COLLIDER.get().defaultBlockState();
        want.forEach((offset, bits) -> {
            BlockPos pos = origin.offset(offset);
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.is(SolidParts.PART_COLLIDER)) level.setBlock(pos, collider, Block.UPDATE_ALL);
            else if (!state.is(collider.getBlock())) return;
            if (level.getBlockEntity(pos) instanceof EraColliderBlockEntity be) {
                be.set(bits);
                placed.add(offset);
            }
        });
        node.setColliders(placed);
    }

    /** Takes every collider of the node away, as the node goes. */
    public static void clearAll(EraNodeBlockEntity node) {
        Level level = node.getLevel();
        if (level == null || level.isClientSide) return;
        for (BlockPos offset : node.colliders()) clear(level, node.getBlockPos().offset(offset));
        node.setColliders(Set.of());
    }

    private static void clear(Level level, BlockPos pos) {
        if (level.getBlockState(pos).is(ArmorRegistries.ERA_COLLIDER.get())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /** The voxels each cell (offset from the node) gets from the parts. */
    static Map<BlockPos, long[]> voxels(Level level, List<EraPart> parts) {
        Map<BlockPos, long[]> out = new HashMap<>();
        for (EraPart part : parts) {
            if (part.stand()) continue;
            EraSpec spec = EraPreset.spec(level.registryAccess(), part);
            if (part.gone(spec)) continue;
            EraShape shape = part.shape(spec);
            Vector3f min = new Vector3f(Float.MAX_VALUE);
            Vector3f max = new Vector3f(-Float.MAX_VALUE);
            for (Vector3f c : shape.corners()) {
                min.min(c);
                max.max(c);
            }
            int x0 = (int) Math.floor(min.x * RES), x1 = (int) Math.ceil(max.x * RES);
            int y0 = (int) Math.floor(min.y * RES), y1 = (int) Math.ceil(max.y * RES);
            int z0 = (int) Math.floor(min.z * RES), z1 = (int) Math.ceil(max.z * RES);
            for (int x = x0; x < x1; x++) {
                for (int y = y0; y < y1; y++) {
                    for (int z = z0; z < z1; z++) {
                        Vector3d lo = new Vector3d(x, y, z).div(RES);
                        if (!shape.touches(lo, new Vector3d(lo).add(1.0 / RES, 1.0 / RES, 1.0 / RES))) continue;
                        long[] bits = out.computeIfAbsent(new BlockPos(Math.floorDiv(x, RES), Math.floorDiv(y, RES),
                                Math.floorDiv(z, RES)), k -> new long[WORDS]);
                        int i = index(Math.floorMod(x, RES), Math.floorMod(y, RES), Math.floorMod(z, RES));
                        bits[i >> 6] |= 1L << (i & 63);
                    }
                }
            }
        }
        return out;
    }

    /** The voxels as a shape, runs along z merged into boxes. */
    static VoxelShape shape(long[] bits) {
        List<VoxelShape> boxes = new ArrayList<>();
        for (int x = 0; x < RES; x++) {
            for (int y = 0; y < RES; y++) {
                int start = -1;
                for (int z = 0; z <= RES; z++) {
                    boolean full = z < RES && (bits[index(x, y, z) >> 6] >>> (index(x, y, z) & 63) & 1) != 0;
                    if (full && start < 0) start = z;
                    if (!full && start >= 0) {
                        boxes.add(Shapes.box(x / 16.0, y / 16.0, start / 16.0, (x + 1) / 16.0, (y + 1) / 16.0, z / 16.0));
                        start = -1;
                    }
                }
            }
        }
        if (boxes.isEmpty()) return Shapes.empty();
        return Shapes.or(boxes.getFirst(), boxes.subList(1, boxes.size()).toArray(VoxelShape[]::new)).optimize();
    }

    private static int index(int x, int y, int z) {
        return (x * RES + y) * RES + z;
    }

    private EraColliders() {}
}
