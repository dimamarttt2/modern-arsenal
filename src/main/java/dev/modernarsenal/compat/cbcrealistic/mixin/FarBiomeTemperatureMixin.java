package dev.modernarsenal.compat.cbcrealistic.mixin;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Realistic Ballistics takes the air temperature from the biome, but in an unloaded chunk it takes plains (0.8). The
 * fire control solves a long shot while the far chunks are unloaded, and the shell loads them on its way, so in any
 * other biome the two flew through different air: in a cold one the shell fell short. In an unloaded chunk the biome
 * now comes from the world generator, read without loading, the same for the solver and the shell.
 */
@Mixin(targets = "dev.cbcrealisticballistics.RealisticFlightModel$LevelRuntime")
public abstract class FarBiomeTemperatureMixin {

    /** Unloaded air is read in cells of this many blocks: the biome changes slower, and a flight crosses few. */
    @Unique
    private static final int CELL_SHIFT = 4;
    @Unique
    private static final int CACHE_SIZE = 65536;

    @Unique
    private final Long2FloatOpenHashMap modernarsenal$farTemperatures = new Long2FloatOpenHashMap();

    @Inject(method = "biomeTemperature", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$generatedBiome(Level level, Vec3 pos, CallbackInfoReturnable<Float> result) {
        if (!(level instanceof ServerLevel server)) return;
        int x = (int) Math.floor(pos.x);
        int y = (int) Math.floor(pos.y);
        int z = (int) Math.floor(pos.z);
        if (server.getChunkSource().getChunkNow(x >> 4, z >> 4) != null) return;
        long cell = BlockPos.asLong(x >> CELL_SHIFT, y >> CELL_SHIFT, z >> CELL_SHIFT);
        if (modernarsenal$farTemperatures.containsKey(cell)) {
            result.setReturnValue(modernarsenal$farTemperatures.get(cell));
            return;
        }
        if (modernarsenal$farTemperatures.size() >= CACHE_SIZE) modernarsenal$farTemperatures.clear();
        int half = 1 << (CELL_SHIFT - 1);
        // block to quart: the noise biome of the cell's centre; getNoiseBiome loads nothing
        float temperature = server.getNoiseBiome(((x >> CELL_SHIFT << CELL_SHIFT) + half) >> 2,
                ((y >> CELL_SHIFT << CELL_SHIFT) + half) >> 2, ((z >> CELL_SHIFT << CELL_SHIFT) + half) >> 2)
                .value().getBaseTemperature();
        modernarsenal$farTemperatures.put(cell, temperature);
        result.setReturnValue(temperature);
    }
}
