package dev.modernarsenal.weapons.navy;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The land as the channels of a monitor have seen it: map colour, height and what saw it, by cells of the world,
 * saved with the world in a file of the monitor's own. Chunks in the sectors before the lenses are painted whole, the
 * nearest first, over and over, the new ones faster; those not loaded are read from the save once.
 */
final class Terrain extends SavedData {

    /** Blocks to a cell and cells to the side of a tile, as powers of two. */
    static final int CELL = 1, SIDE = 4;
    static final int TILE = 1 << SIDE;
    /** What has seen a cell, and whether it is warm. */
    static final int DAY = 1, THERMAL = 2, HOT = 4;
    /** Sights a map tells apart by their looks; 0 is the usual one. */
    private static final int MOST_LOOKS = 256;
    private static final int MOST = 16384, STEP = 1 << CELL;
    /** Places for a chunk looked at in a tick, loaded or not; chunks being read from the save at once. */
    private static final int PLACES = 8192, READS = 192, LAID_AT_ONCE = 4;
    /** A lens moved this far or turned past this cosine looks at new land. */
    private static final double MOVED = 32, TURNED = Math.cos(Math.toRadians(10));
    /** The same for the looks, which follow more closely, and not more often than every so many ticks. */
    private static final double SWEPT_BY = 8, SWUNG = Math.cos(Math.toRadians(3));
    private static final int DRESS_EVERY = 5, RESTART_EVERY = 200, RETRY_EVERY = 200;
    private static final int BEARINGS = 180;

    /** A chunk's columns, loaded or saved; coordinates within the chunk, heights of the highest block. */
    private interface Columns {

        int top(int x, int z);

        int floor(int x, int z);

        BlockState block(int x, int y, int z);
    }

    private static final class Tile {

        private final byte[] colours = new byte[TILE * TILE], flags = new byte[TILE * TILE];
        /** The looks that saw each cell, places in {@link Terrain#looks}. */
        private final byte[] day = new byte[TILE * TILE], heat = new byte[TILE * TILE];
        private final short[] heights = new short[TILE * TILE];
        private int change;
    }

    /** By the last change, the latest at the end. */
    private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>();
    private int changes;
    private final List<String> looks = new ArrayList<>(List.of(""));
    /** The square of chunks around the first camera gone round now, and the place on it. */
    private int ring, place = -1;
    /** The lenses as they were when the walk last began from the middle. */
    private List<Lens> walked = List.of();
    /** The lenses the map is dressed by, and the tick when it last was. */
    private List<Lens> faced = List.of();
    private long dressedAt, restartedAt = -RESTART_EVERY;
    /**
     * By bearing from {@link #sweptFrom}, two degrees each: the channel that last looked that way, its place plus one,
     * 0 for none. The walk comes to a chunk when it comes, and a turning lens is rarely there at that very tick.
     */
    private final byte[] sweptDay = new byte[BEARINGS], sweptHeat = new byte[BEARINGS];
    private Vec3 sweptFrom = Vec3.ZERO;
    /** The channels of the last {@link #sweep}, that the bearings point at. */
    private List<Lens> sweeping = List.of();
    /** The change at which all was wiped. */
    private int wiped;
    /** Chunks asked of the save, and how many of them have not answered. */
    private final Set<Long> asked = new HashSet<>();
    private int reading;
    /** Those that gave nothing to paint, to be asked again: not laid yet then, or the lens gone by. */
    private final Set<Long> missed = new HashSet<>();
    private long retriedAt;
    /** Chunks the save holds only the start of, their land still to be laid, and how many are being laid. */
    private final Set<Long> unlaid = new LinkedHashSet<>();
    private int laying;

    static Terrain of(ServerLevel level, UUID map) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(Terrain::new, (tag, registries) -> load(tag)), "modernarsenal_map_" + map);
    }

    private static Terrain load(CompoundTag tag) {
        Terrain terrain = new Terrain();
        for (Tag look : tag.getList("looks", Tag.TAG_STRING)) {
            if (!look.getAsString().isEmpty()) terrain.looks.add(look.getAsString());
        }
        for (Tag entry : tag.getList("tiles", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            byte[] colours = saved.getByteArray("colours"), flags = saved.getByteArray("flags"), heights = saved.getByteArray("heights");
            if (colours.length != TILE * TILE || flags.length != TILE * TILE || heights.length != 2 * TILE * TILE) continue;
            Tile tile = new Tile();
            System.arraycopy(colours, 0, tile.colours, 0, colours.length);
            System.arraycopy(flags, 0, tile.flags, 0, flags.length);
            ByteBuffer.wrap(heights).asShortBuffer().get(tile.heights);
            byte[] day = saved.getByteArray("day"), heat = saved.getByteArray("heat");
            if (day.length == TILE * TILE) System.arraycopy(day, 0, tile.day, 0, day.length);
            if (heat.length == TILE * TILE) System.arraycopy(heat, 0, tile.heat, 0, heat.length);
            tile.change = ++terrain.changes;
            terrain.tiles.put(saved.getLong("at"), tile);
        }
        return terrain;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        tiles.forEach((at, tile) -> {
            CompoundTag saved = new CompoundTag();
            saved.putLong("at", at);
            // copies: the file is written while the game goes on
            saved.putByteArray("colours", tile.colours.clone());
            saved.putByteArray("flags", tile.flags.clone());
            ByteBuffer heights = ByteBuffer.allocate(2 * TILE * TILE);
            heights.asShortBuffer().put(tile.heights);
            saved.putByteArray("heights", heights.array());
            saved.putByteArray("day", tile.day.clone());
            saved.putByteArray("heat", tile.heat.clone());
            list.add(saved);
        });
        tag.put("tiles", list);
        ListTag keys = new ListTag();
        looks.forEach(key -> keys.add(StringTag.valueOf(key)));
        tag.put("looks", keys);
        return tag;
    }

    /** Paints up to so many loaded chunks that lie before any of the cameras; {@code saved} reads the others too. */
    void look(ServerLevel level, List<Lens> cameras, int chunks, double range, boolean saved) {
        dress(cameras, level.getGameTime());
        sweep(cameras);
        // or what was just turned to would wait for the walk to come round from the far rings; not over and over, or a
        // lens that keeps turning never lets it get there
        if (level.getGameTime() - restartedAt >= RESTART_EVERY && moved(cameras, walked, MOVED, TURNED)) {
            restartedAt = level.getGameTime();
            walked = List.copyOf(cameras);
            ring = 0;
            place = -1;
        }
        if (level.getGameTime() - retriedAt >= RETRY_EVERY) {
            retriedAt = level.getGameTime();
            asked.removeAll(missed);
            missed.clear();
        }
        for (var next = unlaid.iterator(); saved && laying < LAID_AT_ONCE && next.hasNext(); next.remove()) {
            lay(level, new ChunkPos(next.next()), cameras);
        }
        Vec3 middle = cameras.getFirst().eye();
        int most = (int) Math.ceil(range / 16), again = chunks / 4;
        // unwatched, only what is loaded is painted, and that can be found at leisure
        int places = saved ? PLACES : PLACES / 4;
        for (int i = 0; i < places && chunks > 0; i++) {
            if (++place >= Math.max(1, 8 * ring)) {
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
            if (lensAt(cameras, DAY, x * 16 + 8, z * 16 + 8) == null && lensAt(cameras, THERMAL, x * 16 + 8, z * 16 + 8) == null) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk != null) {
                // what is on the map already is only freshened, a few chunks at a time
                if (height(x * 16 + 8, z * 16 + 8).isEmpty()) chunks--;
                else if (again-- <= 0) continue;
                paint(level, x, z, columns(chunk, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR), cameras);
            } else if (saved && !asked.contains(ChunkPos.asLong(x, z))) {
                // the walk waits here, or the chunks would fill in by scraps of far rings
                if (reading >= READS) {
                    place--;
                    break;
                }
                asked.add(ChunkPos.asLong(x, z));
                read(level, x, z, cameras);
            }
        }
    }

    private void sweep(List<Lens> cameras) {
        List<Lens> channels = Lens.channels(cameras);
        sweeping = channels;
        if (channels.isEmpty()) return;
        // driven away: the bearings of before point elsewhere from here
        if (channels.getFirst().eye().distanceToSqr(sweptFrom) > MOVED * MOVED) {
            sweptFrom = channels.getFirst().eye();
            forget();
        }
        // backwards, so that the first in the list has the last word
        for (int c = Math.min(channels.size(), Byte.MAX_VALUE) - 1; c >= 0; c--) {
            Lens lens = channels.get(c);
            int middle = bearing(lens.way().x, lens.way().z), half = Lens.HALF_SECTOR * BEARINGS / 360;
            for (int i = middle - half; i <= middle + half; i++) {
                if ((lens.sight() & DAY) != 0) sweptDay[Math.floorMod(i, BEARINGS)] = (byte) (c + 1);
                if ((lens.sight() & THERMAL) != 0) sweptHeat[Math.floorMod(i, BEARINGS)] = (byte) (c + 1);
            }
        }
    }

    private static int bearing(double x, double z) {
        return Math.floorMod((int) Math.round(Math.atan2(z, x) * BEARINGS / (2 * Math.PI)), BEARINGS);
    }

    private void forget() {
        Arrays.fill(sweptDay, (byte) 0);
        Arrays.fill(sweptHeat, (byte) 0);
    }

    /** What draws a point for a kind of sight: the lens that sees it now, or else the one that swept it last; null for none. */
    private Lens lensAt(List<Lens> cameras, int kind, double x, double z) {
        Lens now = Lens.best(cameras, kind, x, z);
        if (now != null) return now;
        int last = (kind == DAY ? sweptDay : sweptHeat)[bearing(x - sweptFrom.x, z - sweptFrom.z)];
        if (last == 0) return null;
        return last <= sweeping.size() && (sweeping.get(last - 1).sight() & kind) != 0 ? sweeping.get(last - 1) : null;
    }

    /**
     * The looks follow the lenses, see {@link Lens#dress}: a viewer dresses its own copy the same way, so nothing is
     * sent. A palette or a sight switched forgets the map, to be rendered anew, not tinted over.
     */
    private void dress(List<Lens> lenses, long tick) {
        List<Lens> channels = Lens.channels(lenses);
        if (channels.isEmpty()) return;
        // channels coming and going are no switch, nor is the first look after a load
        if (channels.size() == faced.size() && !Lens.looks(channels).equals(Lens.looks(faced))) wipe();
        else if (tick - dressedAt < DRESS_EVERY || !moved(channels, faced, SWEPT_BY, SWUNG)) return;
        faced = channels;
        dressedAt = tick;
        tiles.forEach((at, tile) -> {
            if (Lens.dress(at, tile.flags, tile.day, tile.heat, channels, this::look)) setDirty();
        });
    }

    /** Whether any lens has gone so many blocks from where it was, or turned past this cosine. */
    private static boolean moved(List<Lens> cameras, List<Lens> before, double blocks, double cosine) {
        if (cameras.size() != before.size()) return true;
        for (int i = 0; i < cameras.size(); i++) {
            Lens now = cameras.get(i), then = before.get(i);
            if (now.eye().distanceToSqr(then.eye()) > blocks * blocks || now.way().normalize().dot(then.way().normalize()) < cosine) return true;
        }
        return false;
    }

    private void read(ServerLevel level, int x, int z, List<Lens> cameras) {
        reading++;
        level.getChunkSource().chunkMap.read(new ChunkPos(x, z))
                // unpacked off the server's thread: the palettes of many chunks a tick stall it
                .thenApplyAsync(tag -> tag.map(t -> Optional.ofNullable(columns(level, t))), Util.backgroundExecutor())
                .whenCompleteAsync((found, error) -> {
                    reading--;
                    if (error == null && found.isPresent() && found.get().isEmpty()) unlaid.add(ChunkPos.asLong(x, z));
                    else if (error != null || found.isEmpty() || !paint(level, x, z, found.get().get(), cameras)) missed.add(ChunkPos.asLong(x, z));
                }, level.getServer());
    }

    /** Lays the land of a chunk the world only began, as far as its surface, and paints it. */
    private void lay(ServerLevel level, ChunkPos at, List<Lens> cameras) {
        laying++;
        // asked from another thread, the chunk source does not hold the server's until the chunk is made
        CompletableFuture.supplyAsync(() -> level.getChunkSource().getChunkFuture(at.x, at.z, ChunkStatus.CARVERS, true), Util.backgroundExecutor())
                .thenCompose(future -> future)
                .whenCompleteAsync((result, error) -> {
                    laying--;
                    ChunkAccess chunk = error == null ? result.orElse(null) : null;
                    if (chunk == null || !paint(level, at.x, at.z, columns(chunk, Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG), cameras)) {
                        missed.add(at.toLong());
                    }
                }, level.getServer());
    }

    private static Columns columns(ChunkAccess chunk, Heightmap.Types surface, Heightmap.Types floor) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return new Columns() {
            public int top(int x, int z) {
                return chunk.getHeight(surface, x, z);
            }

            public int floor(int x, int z) {
                return chunk.getHeight(floor, x, z);
            }

            public BlockState block(int x, int y, int z) {
                return chunk.getBlockState(pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z));
            }
        };
    }

    /**
     * The columns of a chunk as it was saved, null when its land was not laid yet. Far out most are saved half made: with
     * their land but no light or creatures, and the map wants no more than that.
     */
    private static Columns columns(ServerLevel level, CompoundTag tag) {
        int low = level.getMinBuildHeight(), bits = Mth.ceillog2(level.getHeight() + 1);
        CompoundTag maps = tag.getCompound("Heightmaps");
        SimpleBitStorage surface = storage(bits, 256, maps.getLongArray("WORLD_SURFACE"));
        SimpleBitStorage floor = storage(bits, 256, maps.getLongArray("OCEAN_FLOOR"));
        if (surface == null || floor == null) return null;
        Map<Integer, BlockState[]> palettes = new java.util.HashMap<>();
        Map<Integer, SimpleBitStorage> blocks = new java.util.HashMap<>();
        for (Tag entry : tag.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) entry;
            CompoundTag states = section.getCompound("block_states");
            ListTag palette = states.getList("palette", Tag.TAG_COMPOUND);
            if (palette.isEmpty()) continue;
            int y = section.getByte("Y");
            palettes.put(y, palette.stream().map(p -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(((CompoundTag) p).getString("Name")))
                    .defaultBlockState()).toArray(BlockState[]::new));
            if (palette.size() > 1) blocks.put(y, storage(Math.max(4, Mth.ceillog2(palette.size())), 4096, states.getLongArray("data")));
        }
        return new Columns() {
            public int top(int x, int z) {
                return low + surface.get(z << 4 | x) - 1;
            }

            public int floor(int x, int z) {
                return low + floor.get(z << 4 | x) - 1;
            }

            public BlockState block(int x, int y, int z) {
                BlockState[] palette = palettes.get(y >> 4);
                if (palette == null) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                SimpleBitStorage storage = blocks.get(y >> 4);
                int index = storage == null ? 0 : storage.get((y & 15) << 8 | z << 4 | x);
                return palette[index < palette.length ? index : 0];
            }
        };
    }

    private static SimpleBitStorage storage(int bits, int size, long[] data) {
        return data.length == (size + 64 / bits - 1) / (64 / bits) ? new SimpleBitStorage(bits, size, data) : null;
    }

    /** As on a map: lit by the slope to the north, water by its depth. */
    private boolean paint(ServerLevel level, int chunkX, int chunkZ, Columns columns, List<Lens> cameras) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // whole: a chunk read from the save is not read again for the columns past a sector's edge
        Lens day = lensAt(cameras, DAY, chunkX * 16 + 8, chunkZ * 16 + 8);
        Lens thermal = lensAt(cameras, THERMAL, chunkX * 16 + 8, chunkZ * 16 + 8);
        if (day == null && thermal == null) return false;
        int seen = (day == null ? 0 : DAY) | (thermal == null ? 0 : THERMAL);
        byte dayLook = look(day == null ? "" : day.day()), heatLook = look(thermal == null ? "" : thermal.heat());
        for (int dx = 0; dx < 16; dx += STEP) for (int dz = 0; dz < 16; dz += STEP) {
            int x = chunkX * 16 + dx, z = chunkZ * 16 + dz;
            int sight = seen;
            int top = columns.top(dx, dz), y = top;
            BlockState state = columns.block(dx, y, dz);
            while (state.getMapColor(level, pos.set(x, y, z)) == MapColor.NONE && y > level.getMinBuildHeight()) state = columns.block(dx, --y, dz);
            MapColor colour = state.getMapColor(level, pos);
            int rise;
            if (colour == MapColor.WATER) {
                int depth = top - columns.floor(dx, dz);
                rise = depth < 4 ? 1 : depth < 12 ? 0 : -1;
            } else {
                // the row on the northern edge takes the slope to the south of it
                rise = Integer.signum(dz == 0 ? columns.top(dx, dz + STEP) - top : top - columns.top(dx, dz - STEP));
            }
            if (state.getLightEmission() >= 7) sight |= HOT;
            put(x >> CELL, z >> CELL, colour.getPackedId(rise > 0 ? MapColor.Brightness.HIGH : rise < 0 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL),
                    (short) y, sight, dayLook, heatLook);
        }
        return true;
    }

    private static int index(int x, int z) {
        return (z & TILE - 1) << SIDE | x & TILE - 1;
    }

    private byte look(String key) {
        int at = looks.indexOf(key);
        if (at < 0 && looks.size() < MOST_LOOKS) {
            at = looks.size();
            looks.add(key);
            setDirty();
        }
        return (byte) Math.max(0, at);
    }

    private void put(int x, int z, byte colour, short height, int flags, byte day, byte heat) {
        long key = ChunkPos.asLong(x >> SIDE, z >> SIDE);
        Tile tile = tiles.get(key);
        int at = index(x, z);
        if (tile != null) {
            if (tile.heights[at] != height) setDirty();
            tile.heights[at] = height;
            if (tile.colours[at] == colour && tile.flags[at] == flags && tile.day[at] == day && tile.heat[at] == heat) return;
            if (tile.change != changes) tiles.remove(key);
        } else tile = new Tile();
        tile.colours[at] = colour;
        tile.flags[at] = (byte) flags;
        tile.day[at] = day;
        tile.heat[at] = heat;
        tile.heights[at] = height;
        // the last one changed again keeps its place, but is news all the same
        tile.change = ++changes;
        setDirty();
        tiles.put(key, tile);
        if (tiles.size() > MOST) tiles.pollFirstEntry();
    }

    /** Forgets all that was seen, to be painted anew. */
    void wipe() {
        tiles.clear();
        asked.clear();
        missed.clear();
        unlaid.clear();
        forget();
        ring = 0;
        place = -1;
        wiped = ++changes;
        setDirty();
    }

    boolean empty() {
        return tiles.isEmpty();
    }

    /** The height of the land at a point of the world, if it has been seen. */
    OptionalInt height(int x, int z) {
        Tile tile = tiles.get(ChunkPos.asLong(x >> CELL >> SIDE, z >> CELL >> SIDE));
        int at = index(x >> CELL, z >> CELL);
        return tile == null || tile.colours[at] == 0 ? OptionalInt.empty() : OptionalInt.of(tile.heights[at]);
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
        return new MonitorTerrain(monitor, sent.isEmpty() ? changes : sent.getLast().getValue().change, seen < wiped, List.copyOf(looks), sent.stream().map(e -> new MonitorTerrain.Tile(
                e.getKey(), Arrays.copyOf(e.getValue().colours, TILE * TILE), Arrays.copyOf(e.getValue().flags, TILE * TILE),
                Arrays.copyOf(e.getValue().day, TILE * TILE), Arrays.copyOf(e.getValue().heat, TILE * TILE))).toList());
    }
}
