package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.Loaded;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** The Sable bodies above the water, as radio waves find them. */
final class RadarTargets {

    enum Kind { AIR, SHIP, GROUND }

    /** @param reach how much of a radar's range it is seen at, by its size */
    record Target(SubLevel body, AABB box, Vec3 at, Kind kind, double reach) {}

    private record Known(long tick, List<Target> targets) {}

    /** Smaller bodies are debris; at this size and above one is seen from the full range. */
    private static final double LEAST = 3, FULL = 10, LEAST_REACH = 0.4;
    /** So high over what is under it, a body flies. */
    private static final double FLIES = 6;
    /** Blocks a ray steps over a chunk that is not loaded. */
    private static final int SKIP = 8;

    private static final Map<ServerLevel, Known> KNOWN = new WeakHashMap<>();

    /** Every vehicle of the level by its largest body; the list is made once a tick for all radars. */
    static List<Target> all(ServerLevel level) {
        Known known = KNOWN.get(level);
        if (known != null && known.tick == level.getGameTime()) return known.targets;
        List<SubLevel> bodies = new ArrayList<>(SubLevelContainer.getContainer(level).getAllSubLevels());
        bodies.removeIf(SubLevel::isRemoved);
        bodies.sort(Comparator.comparingDouble(b -> -b.boundingBox().toMojang().getSize()));
        Set<SubLevel> counted = new HashSet<>();
        List<Target> out = new ArrayList<>();
        for (SubLevel body : bodies) {
            AABB box = body.boundingBox().toMojang();
            if (box.getSize() < LEAST) break;
            if (counted.contains(body)) continue;
            counted.addAll(SubLevelHelper.getConnectedChain(body));
            Vec3 at = box.getCenter();
            // under the water: that is what sonars are for
            if (Water.at(level, new Vec3(at.x, box.maxY - 0.1, at.z))) continue;
            out.add(new Target(body, box, at, kind(level, box, at), Math.clamp(Math.sqrt(box.getSize() / FULL), LEAST_REACH, 1)));
        }
        KNOWN.put(level, new Known(level.getGameTime(), out));
        return out;
    }

    private static Kind kind(ServerLevel level, AABB box, Vec3 at) {
        BlockPos under = BlockPos.containing(at);
        if (Loaded.at(level, under.getX(), under.getZ()) && box.minY - level.getHeight(Heightmap.Types.MOTION_BLOCKING, under.getX(), under.getZ()) > FLIES) return Kind.AIR;
        for (double y = box.minY + 0.2; y <= at.y; y++) if (Water.at(level, new Vec3(at.x, y, at.z))) return Kind.SHIP;
        return Kind.GROUND;
    }

    /** Its middle or its top is in sight past the land. */
    static boolean open(ServerLevel level, Vec3 from, Target target) {
        return open(level, from, target.at) || open(level, from, new Vec3(target.at.x, target.box.maxY - 0.2, target.at.z));
    }

    /**
     * No land or water between two points; bodies do not count, and what is not loaded is taken for air. A radar's rays
     * are thousands of blocks long, so blocks are only looked at below the ground's height.
     */
    static boolean open(ServerLevel level, Vec3 from, Vec3 to) {
        double length = from.distanceTo(to);
        Vec3 step = to.subtract(from).scale(1 / Math.max(1, length));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        long chunkAt = Long.MIN_VALUE;
        for (double d = 1; d < length - 1; d++) {
            pos.set(from.x + step.x * d, from.y + step.y * d, from.z + step.z * d);
            long at = (long) (pos.getX() >> 4) << 32 ^ (pos.getZ() >> 4) & 0xFFFFFFFFL;
            if (at != chunkAt) {
                chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                chunkAt = at;
            }
            if (chunk == null) d += SKIP - 1;
            else if (pos.getY() <= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15)
                    && (chunk.getBlockState(pos).blocksMotion() || !chunk.getFluidState(pos).isEmpty())) return false;
        }
        return true;
    }

    private RadarTargets() {}
}
