package dev.modernarsenal.compat.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How far bullets have worn each block, as a share of it: the cracks show like mining, and the block goes without
 * drops once worn through. Only the most recently hit blocks are remembered; a block that changed starts afresh.
 */
public final class BulletChips {

    private static final int REMEMBERED = 4096;

    private record Chip(BlockState state, float worn) {}

    private static final Map<ResourceKey<Level>, Map<BlockPos, Chip>> CHIPS = new HashMap<>();

    public static void chip(ServerLevel level, BlockPos pos, BlockState state, float share) {
        Map<BlockPos, Chip> chips = CHIPS.computeIfAbsent(level.dimension(), k -> new LinkedHashMap<>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<BlockPos, Chip> eldest) {
                return size() > REMEMBERED;
            }
        });
        Chip old = chips.get(pos);
        float worn = (old != null && old.state == state ? old.worn : 0) + share;
        int breaker = breaker(pos);
        if (worn >= 1) {
            chips.remove(pos);
            level.destroyBlockProgress(breaker, pos, -1);
            level.destroyBlock(pos, false);
            return;
        }
        chips.put(pos, new Chip(state, worn));
        level.destroyBlockProgress(breaker, pos, (int) (worn * 10));
    }

    /** A breaker id of the block's own, apart from entity ids, so cracks on many blocks show at once. */
    private static int breaker(BlockPos pos) {
        return Integer.MIN_VALUE + (Long.hashCode(pos.asLong()) & 0x3FFFFFFF);
    }

    private BulletChips() {}
}
