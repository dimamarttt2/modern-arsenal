package dev.modernarsenal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Whether the world can be read without loading it. On the server {@code hasChunkAt} is also true for a chunk that is
 * still on its way, and reading a block there makes the tick wait until it is generated.
 */
public final class Loaded {

    public static boolean at(Level level, int x, int z) {
        return level instanceof ServerLevel server ? server.getChunkSource().getChunkNow(x >> 4, z >> 4) != null
                : level.hasChunk(x >> 4, z >> 4);
    }

    /** Every chunk a short stretch of a ray may cross. */
    public static boolean between(Level level, Vec3 from, Vec3 to) {
        for (int x = Mth.floor(Math.min(from.x, to.x)) >> 4; x <= Mth.floor(Math.max(from.x, to.x)) >> 4; x++) {
            for (int z = Mth.floor(Math.min(from.z, to.z)) >> 4; z <= Mth.floor(Math.max(from.z, to.z)) >> 4; z++) {
                if (!at(level, x << 4, z << 4)) return false;
            }
        }
        return true;
    }

    private Loaded() {}
}
