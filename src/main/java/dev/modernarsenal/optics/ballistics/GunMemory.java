package dev.modernarsenal.optics.ballistics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * The last shot each cannon of a level was laid for, kept over restarts: an empty barrel still has its ballistics.
 * Also the last shot of each kind of gun (its block id, and its block id with the projectile), with the muzzle taken
 * from the gun block's centre: a gun of that kind that has never fired starts from it.
 */
final class GunMemory extends SavedData {

    private static final String NAME = "modernarsenal_gun_memory";

    private static final String KINDS = "kinds";

    private final Map<Long, Shot> shots = new HashMap<>();
    private final Map<String, Shot> kinds = new HashMap<>();

    static GunMemory get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(GunMemory::new, GunMemory::load, null), NAME);
    }

    Shot shot(BlockPos cannon) {
        return shots.get(cannon.asLong());
    }

    void put(BlockPos cannon, Shot shot) {
        if (shot == null || shot.equals(shots.get(cannon.asLong()))) return;
        shots.put(cannon.asLong(), shot);
        setDirty();
    }

    /** The last shot of a kind of gun: with a projectile type, of that projectile only. */
    Shot kind(String block, ResourceLocation type) {
        return kinds.get(type == null ? block : block + "|" + type);
    }

    /** A shot of a gun of this kind, its muzzle from the gun block's centre. */
    void putKind(String block, Shot shot) {
        if (shot == null) return;
        boolean changed = !shot.equals(kinds.put(block, shot));
        changed |= !shot.equals(kinds.put(block + "|" + shot.type(), shot));
        if (changed) setDirty();
    }

    private static GunMemory load(CompoundTag tag, HolderLookup.Provider registries) {
        GunMemory memory = new GunMemory();
        CompoundTag kinds = tag.getCompound(KINDS);
        for (String key : kinds.getAllKeys()) {
            Shot shot = Shot.load(kinds.getCompound(key));
            if (shot != null) memory.kinds.put(key, shot);
        }
        for (String key : tag.getAllKeys()) {
            if (key.equals(KINDS)) continue;
            Shot shot = Shot.load(tag.getCompound(key));
            if (shot != null) memory.shots.put(Long.parseLong(key), shot);
        }
        return memory;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        shots.forEach((pos, shot) -> tag.put(Long.toString(pos), shot.save()));
        CompoundTag byKind = new CompoundTag();
        kinds.forEach((key, shot) -> byKind.put(key, shot.save()));
        tag.put(KINDS, byKind);
        return tag;
    }
}
