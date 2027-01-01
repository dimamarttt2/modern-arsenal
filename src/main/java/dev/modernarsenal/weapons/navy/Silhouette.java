package dev.modernarsenal.weapons.navy;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A vehicle as it is seen from above: the squares {@code dot} half blocks across that cover it, their places east and
 * south of a point in turn, half blocks.
 */
record Silhouette(int dot, short[] cells) {

    /** A body's blocks are gone through this often, ticks. */
    private static final int AGAIN = 100;

    private record Known(long tick, List<Vec3> columns) {}

    private static final Map<SubLevel, Known> KNOWN = new WeakHashMap<>();

    /**
     * Of the vehicle of {@code body} about {@code at}, at most {@code most} squares. A small one is gone over four times a
     * block, for its outline to show however it is turned; a large one once, with wider squares.
     */
    static Silhouette of(SubLevel body, Vec3 at, long tick, int most) {
        Collection<SubLevel> parts = SubLevelHelper.getConnectedChain(body);
        int columns = 0;
        for (SubLevel part : parts) columns += columns(part, tick).size();
        boolean fine = 4 * columns <= most;
        double[] offsets = fine ? new double[]{-0.25, 0.25} : new double[]{0};
        Set<Long> cells = new LinkedHashSet<>();
        for (SubLevel part : parts) {
            for (Vec3 column : columns(part, tick)) {
                for (double dx : offsets) for (double dz : offsets) {
                    Vec3 world = part.logicalPose().transformPosition(column.add(dx, 0, dz));
                    cells.add(BlockPos.asLong((int) Math.floor(2 * (world.x - at.x)), 0, (int) Math.floor(2 * (world.z - at.z))));
                }
            }
        }
        // too many to tell: every so many of them, which keeps the outline
        int step = (cells.size() + most - 1) / Math.max(1, most), i = 0, n = 0;
        short[] out = new short[2 * Math.min(cells.size(), most)];
        for (long cell : cells) {
            if (i++ % Math.max(1, step) != 0 || n >= out.length) continue;
            out[n++] = (short) BlockPos.getX(cell);
            out[n++] = (short) BlockPos.getZ(cell);
        }
        return new Silhouette(fine ? 2 : 3, n == out.length ? out : java.util.Arrays.copyOf(out, n));
    }

    /** One point in the middle of every column of the body's own space that has a block. */
    private static List<Vec3> columns(SubLevel body, long tick) {
        Known known = KNOWN.get(body);
        if (known != null && tick - known.tick < AGAIN) return known.columns;
        List<Vec3> columns = new ArrayList<>();
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int y = highest(chunk, x, z);
                    if (y != Integer.MIN_VALUE) columns.add(new Vec3(chunk.getPos().getMinBlockX() + x + 0.5, y + 0.5, chunk.getPos().getMinBlockZ() + z + 0.5));
                }
            }
        }
        KNOWN.put(body, new Known(tick, columns));
        return columns;
    }

    private static int highest(LevelChunk chunk, int x, int z) {
        for (int i = chunk.getSections().length - 1; i >= 0; i--) {
            LevelChunkSection section = chunk.getSections()[i];
            if (section.hasOnlyAir()) continue;
            for (int y = 15; y >= 0; y--) {
                if (!section.getBlockState(x, y, z).isAir()) return chunk.getSectionYFromSectionIndex(i) * 16 + y;
            }
        }
        return Integer.MIN_VALUE;
    }
}
