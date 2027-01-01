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
 * monitor is unloaded. Loaded chunks in the sectors before the lenses are painted whole, the nearest first, over and over.
 */
final class Terrain {

    /** Blocks to a cell and cells to the side of a tile, as powers of two. */
    static final int CELL = 1, SIDE = 4;
    static final int TILE = 1 << SIDE;
    private static final int MOST = 4096, STEP = 1 << CELL;
    /** Half the sector a channel maps, as a cosine: wider than its sight, as a survey camera's. */
    private static final double CONE = Math.cos(Math.toRadians(35));
    /** Places for a chunk looked at in a tick, loaded or not. */
    private static final int PLACES = 256;

    /** A channel's lens in the world. */
    record Camera(Vec3 eye, Vec3 way) {

        private boolean sees(int x, int z) {
            double dx = x - eye.x, dz = z - eye.z;
            return dx * way.x + dz * way.z >= CONE * Math.sqrt((dx * dx + dz * dz) * (way.x * way.x + way.z * way.z));
        }
    }

    private static final class Tile {

        private final byte[] colours = new byte[TILE * TILE];
        private int change;
    }

    /** By the last change, the latest at the end. */
    private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>();
    private int changes;
    /** The square of chunks around the first camera gone round now, and the place on it. */
    private int ring, place;

    /** Paints up to so many chunks that lie before any of the cameras. */
    void look(ServerLevel level, List<Camera> cameras, int chunks, double range) {
        Vec3 middle = cameras.getFirst().eye();
        int most = (int) Math.ceil(range / 16);
        for (int i = 0; i < PLACES && chunks > 0; i++) {
            if (++place >= 8 * ring) {
                place = 0;
                ring = ring >= most ? 0 : ring + 1;
            }
            int along = ring == 0 ? 0 : place % (2 * ring), side = ring == 0 ? 0 : place / (2 * ring);
            int x = (Mth.floor(middle.x) >> 4) + switch (side) {
                case 0 -> along - ring;
                case 1 -> ring;
                case 2 -> ring - along;
                default -> -ring;
            };
            int z = (Mth.floor(middle.z) >> 4) + switch (side) {
                case 0 -> -ring;
                case 1 -> along - ring;
                case 2 -> ring;
                default -> ring - along;
            };
            if (Math.hypot(x * 16 + 8 - middle.x, z * 16 + 8 - middle.z) > range) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk != null && paint(level, chunk, cameras)) chunks--;
        }
    }

    /** False when no camera sees any of it. */
    private boolean paint(ServerLevel level, LevelChunk chunk, List<Camera> cameras) {
        boolean seen = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx += STEP) for (int dz = 0; dz < 16; dz += STEP) {
            int x = chunk.getPos().getMinBlockX() + dx, z = chunk.getPos().getMinBlockZ() + dz;
            if (cameras.stream().noneMatch(c -> c.sees(x, z))) continue;
            seen = true;
            put(x >> CELL, z >> CELL, colour(level, chunk, pos.set(x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz), z)));
        }
        return seen;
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
