package dev.modernarsenal.weapons.navy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The land as the channels of a monitor have seen it: packed map colours by cells of the world, remembered until the
 * monitor is unloaded. Each look throws a few rays from a lens over the land; what hills hide stays blank.
 */
final class Terrain {

    /** Blocks to a cell and cells to the side of a tile, as powers of two. */
    static final int CELL = 1, SIDE = 4;
    static final int TILE = 1 << SIDE;
    private static final int MOST = 4096, STEP = 1 << CELL;
    /** Half the cone a channel maps in, degrees: wider than its sight, as a survey camera's. */
    private static final double CONE = Math.toRadians(35);
    /** Spreads the rays evenly, wherever it is stopped. */
    private static final double GOLDEN = 0.6180339887;

    private static final class Tile {

        private final byte[] colours = new byte[TILE * TILE];
        private int change;
    }

    /** By the last change, the latest at the end. */
    private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>();
    private int changes;
    private double spread;

    void look(ServerLevel level, Vec3 eye, Vec3 way, int rays, double range) {
        double flat = Math.hypot(way.x, way.z), sin = Math.sin(CONE);
        double half = flat <= sin ? Math.PI : Math.asin(sin / flat), middle = Math.atan2(way.z, way.x);
        for (int i = 0; i < rays; i++) {
            spread = (spread + GOLDEN) % 1;
            ray(level, eye, way, middle + half * (2 * spread - 1), range);
        }
    }

    private void ray(ServerLevel level, Vec3 eye, Vec3 way, double angle, double range) {
        double dx = Math.cos(angle), dz = Math.sin(angle), least = Math.cos(CONE), highest = Double.NEGATIVE_INFINITY;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        for (double d = STEP; d < range; d += STEP) {
            int x = Mth.floor(eye.x + dx * d), z = Mth.floor(eye.z + dz * d);
            if (chunk == null || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) return;
            int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
            double up = top + 1 - eye.y, slope = up / d;
            if (slope < highest) continue;
            highest = slope;
            if ((dx * d * way.x + up * way.y + dz * d * way.z) / Math.sqrt(d * d + up * up) < least) continue;
            put(x >> CELL, z >> CELL, colour(level, chunk, pos.set(x, top, z)));
        }
    }

    /** As on a map: lit by the slope to the north, water by its depth. */
    private static byte colour(ServerLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos) {
        int x = pos.getX(), z = pos.getZ(), top = pos.getY();
        BlockState state = chunk.getBlockState(pos);
        while (state.getMapColor(level, pos) == MapColor.NONE && pos.getY() > level.getMinBuildHeight()) state = chunk.getBlockState(pos.move(0, -1, 0));
        MapColor colour = state.getMapColor(level, pos);
        int rise;
        if (colour == MapColor.WATER) {
            int depth = top - chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
            rise = depth < 4 ? 1 : depth < 12 ? 0 : -1;
        } else {
            LevelChunk north = z - STEP >> 4 == z >> 4 ? chunk : level.getChunkSource().getChunkNow(x >> 4, z - STEP >> 4);
            rise = north == null ? 0 : Integer.signum(top - north.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z - STEP & 15));
        }
        return colour.getPackedId(rise > 0 ? MapColor.Brightness.HIGH : rise < 0 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL);
    }

    private void put(int x, int z, byte colour) {
        long key = ChunkPos.asLong(x >> SIDE, z >> SIDE);
        Tile tile = tiles.get(key);
        int at = (z & TILE - 1) << SIDE | x & TILE - 1;
        if (tile != null && tile.colours[at] == colour) return;
        if (tile == null) tile = new Tile();
        else if (tile.change != changes) tiles.remove(key);
        tile.colours[at] = colour;
        // the last one changed again keeps its place, but is news all the same
        tile.change = ++changes;
        tiles.put(key, tile);
        if (tiles.size() > MOST) tiles.pollFirstEntry();
    }

    /** What changed after {@code seen}, the earliest first, at most so many tiles; null for nothing. */
    MonitorTerrain since(BlockPos monitor, int seen, int most) {
        if (seen == changes) return null;
        List<Map.Entry<Long, Tile>> fresh = new ArrayList<>();
        for (Map.Entry<Long, Tile> e : tiles.sequencedEntrySet().reversed()) {
            if (e.getValue().change <= seen) break;
            fresh.add(e);
        }
        Collections.reverse(fresh);
        List<Map.Entry<Long, Tile>> sent = fresh.subList(0, Math.min(most, fresh.size()));
        return new MonitorTerrain(monitor, sent.isEmpty() ? changes : sent.getLast().getValue().change,
                sent.stream().map(e -> new MonitorTerrain.Tile(e.getKey(), Arrays.copyOf(e.getValue().colours, TILE * TILE))).toList());
    }
}
