package dev.modernarsenal.compat.distanthorizons;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiRaycastResult;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The rangefinder past the loaded chunks: the server holds the world only as far as its view distance, DH keeps the
 * terrain beyond it. The ray goes on through DH's terrain data of the same level.
 */
final class DhRange {

    /** DH keeps the terrain it reads for the ray here; without one its repo refuses to ray at all. */
    private static IDhApiTerrainDataCache cache;

    static Vec3 hit(ServerLevel level, Vec3 from, Vec3 dir, double max) {
        IDhApiLevelWrapper wrapper = wrapper(level);
        if (wrapper == null) return null;
        DhApiResult<DhApiRaycastResult> result = DhApi.Delayed.terrainRepo.raycast(wrapper, from.x, from.y, from.z,
                (float) dir.x, (float) dir.y, (float) dir.z, (int) max, cache());
        if (!result.success || result.payload == null || result.payload.pos == null) return null;
        BlockPos pos = new BlockPos(result.payload.pos.x, result.payload.pos.y, result.payload.pos.z);
        Vec3 to = from.add(dir.scale(max));
        // the entry point into the block hit, or the point of the ray nearest to it
        return new AABB(pos).clip(from, to).orElseGet(() -> from.add(dir.scale(Vec3.atCenterOf(pos).subtract(from).dot(dir))));
    }

    private static IDhApiTerrainDataCache cache() {
        if (cache == null) cache = DhApi.Delayed.terrainRepo.createSoftCache();
        return cache;
    }

    private static IDhApiLevelWrapper wrapper(ServerLevel level) {
        if (DhApi.Delayed.worldProxy == null || DhApi.Delayed.terrainRepo == null) return null;
        try {
            for (IDhApiLevelWrapper wrapper : DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()) {
                if (wrapper.getWrappedMcObject() == level) return wrapper;
            }
        } catch (IllegalStateException e) {
            // no world loaded in DH yet
        }
        return null;
    }

    private DhRange() {}
}
