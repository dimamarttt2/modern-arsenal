package dev.modernarsenal.compat.distanthorizons;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiRaycastResult;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The rangefinder past the loaded chunks: the server holds the world only as far as its view distance, DH keeps the
 * terrain beyond it. The ray goes on through DH's terrain data of the same level.
 */
final class DhRange {

    /** DH keeps the terrain it reads for the ray here; without one its repo refuses to ray at all. */
    private static IDhApiTerrainDataCache cache;

    /** DH reads its terrain from disk and waits for each piece, so a ray runs here, never in the server tick. */
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Modern Arsenal DH ranging");
        thread.setDaemon(true);
        return thread;
    });
    /** A ray over terrain DH already holds answers within this. */
    private static final long WAIT_MS = 5;
    private static final int KEPT = 32;

    private static final Map<Ray, CompletableFuture<Vec3>> ASKED = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Ray, CompletableFuture<Vec3>> eldest) {
            return size() > KEPT;
        }
    };
    private static CompletableFuture<Vec3> running;

    private record Ray(IDhApiLevelWrapper level, Vec3 from, Vec3 dir, int max) {}

    static CompletableFuture<Vec3> hit(ServerLevel level, Vec3 from, Vec3 dir, double max) {
        IDhApiLevelWrapper wrapper = wrapper(level);
        if (wrapper == null) return CompletableFuture.completedFuture(null);
        Ray ray = new Ray(wrapper, from, dir, (int) max);
        CompletableFuture<Vec3> asked = ASKED.get(ray);
        if (asked != null) return asked;
        // one ray at a time: another one is asked again when the reader is free
        if (running != null && !running.isDone()) return CompletableFuture.supplyAsync(() -> null, READER);
        running = CompletableFuture.supplyAsync(() -> read(wrapper, from, dir, max), READER).exceptionally(e -> {
            ModernArsenal.LOGGER.warn("DH ranging failed", e);
            return null;
        });
        ASKED.put(ray, running);
        try {
            running.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // still reading: the answer comes later
        }
        return running;
    }

    private static Vec3 read(IDhApiLevelWrapper wrapper, Vec3 from, Vec3 dir, double max) {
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
