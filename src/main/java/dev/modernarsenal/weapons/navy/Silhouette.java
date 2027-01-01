package dev.modernarsenal.weapons.navy;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** A vehicle as it is seen from above: which blocks of the map it covers. */
final class Silhouette {

    /** A body's blocks are gone through this often, ticks. */
    private static final int AGAIN = 100;

    private record Known(long tick, List<Vec3> columns) {}

    private static final Map<SubLevel, Known> KNOWN = new WeakHashMap<>();

    /** East and south of {@code at} in turn, blocks, of every cell the vehicle of {@code body} covers; at most {@code most} cells. */
    static short[] of(SubLevel body, Vec3 at, long tick, int most) {
        Set<Long> cells = new LinkedHashSet<>();
        for (SubLevel part : SubLevelHelper.getConnectedChain(body)) {
            for (Vec3 column : columns(part, tick)) {
                Vec3 world = part.logicalPose().transformPosition(column);
                cells.add(BlockPos.asLong((int) Math.floor(world.x - at.x), 0, (int) Math.floor(world.z - at.z)));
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
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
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

    private Silhouette() {}
}
