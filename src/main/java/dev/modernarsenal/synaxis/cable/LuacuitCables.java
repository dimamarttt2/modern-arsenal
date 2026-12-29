package dev.modernarsenal.synaxis.cable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The cables of one level: each runs from a Luacuit or a CC computer (the {@code luacuit} end) to a face of a block
 * whose CC peripheral the script sees under the cable's name. Positions are plot positions, so a cable may cross Sable bodies; they follow the blocks when
 * Sable moves them into a body and when a schematic is placed.
 */
public final class LuacuitCables extends SavedData {

    public record Cable(BlockPos luacuit, BlockPos pos, Direction face, String name) {}

    public static final int MAX_PER_LUACUIT = 64;
    private static final String NAME = "modernarsenal_luacuit_cables";

    /** Off until the cable is registered: without it the level gets no cable data. */
    static volatile boolean enabled;

    private final Map<BlockPos, List<Cable>> byLuacuit = new HashMap<>();
    private int version;

    public static boolean enabled() {
        return enabled;
    }

    public static LuacuitCables get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(LuacuitCables::new, LuacuitCables::load, null), NAME);
    }

    /** Bumped on every change, so the users of the cables know when to look again. */
    public int version() {
        return version;
    }

    public List<Cable> of(BlockPos luacuit) {
        return byLuacuit.getOrDefault(luacuit, List.of());
    }

    public List<Cable> all() {
        List<Cable> all = new ArrayList<>();
        byLuacuit.values().forEach(all::addAll);
        return all;
    }

    /** The new cable, named {@code type_N} with the first N free on this Luacuit; empty if it is there already or full. */
    public Optional<Cable> add(ServerLevel level, BlockPos luacuit, BlockPos pos, Direction face, String type) {
        List<Cable> cables = byLuacuit.computeIfAbsent(luacuit.immutable(), p -> new ArrayList<>());
        if (cables.size() >= MAX_PER_LUACUIT
                || cables.stream().anyMatch(c -> c.pos().equals(pos) && c.face() == face)) return Optional.empty();
        int n = 0;
        while (taken(cables, type + "_" + n)) n++;
        Cable cable = new Cable(luacuit.immutable(), pos.immutable(), face, type + "_" + n);
        cables.add(cable);
        changed(level);
        return Optional.of(cable);
    }

    private static boolean taken(List<Cable> cables, String name) {
        return cables.stream().anyMatch(c -> c.name().equals(name));
    }

    /** Takes off every cable with an end at this block; the number removed. */
    public int removeAt(ServerLevel level, BlockPos pos) {
        return removeIf(level, c -> c.luacuit().equals(pos) || c.pos().equals(pos));
    }

    public int removeIf(ServerLevel level, Predicate<Cable> which) {
        int removed = 0;
        for (var it = byLuacuit.values().iterator(); it.hasNext(); ) {
            List<Cable> cables = it.next();
            int before = cables.size();
            cables.removeIf(which);
            removed += before - cables.size();
            if (cables.isEmpty()) it.remove();
        }
        if (removed > 0) changed(level);
        return removed;
    }

    public boolean touches(BlockPos pos) {
        return byLuacuit.containsKey(pos) || byLuacuit.values().stream().flatMap(List::stream).anyMatch(c -> c.pos().equals(pos));
    }

    /** Blocks moved (into a body, or by a placed schematic): cable ends follow, faces turn with the blocks. */
    public void move(ServerLevel level, Map<BlockPos, BlockPos> moved, Rotation rotation) {
        if (moved.isEmpty()) return;
        boolean any = false;
        Map<BlockPos, List<Cable>> next = new HashMap<>();
        for (List<Cable> cables : byLuacuit.values()) {
            for (Cable c : cables) {
                BlockPos luacuit = moved.getOrDefault(c.luacuit(), c.luacuit());
                BlockPos pos = moved.get(c.pos());
                Direction face = pos == null ? c.face() : rotation.rotate(c.face());
                Cable n = new Cable(luacuit, pos == null ? c.pos() : pos, face, c.name());
                any |= !n.equals(c);
                next.computeIfAbsent(luacuit, p -> new ArrayList<>()).add(n);
            }
        }
        if (!any) return;
        byLuacuit.clear();
        byLuacuit.putAll(next);
        changed(level);
    }

    /** Puts cables back as they were saved (a placed schematic), skipping any that would clash. */
    public void restore(ServerLevel level, Collection<Cable> cables) {
        boolean any = false;
        for (Cable c : cables) {
            List<Cable> list = byLuacuit.computeIfAbsent(c.luacuit(), p -> new ArrayList<>());
            if (list.size() >= MAX_PER_LUACUIT || taken(list, c.name())
                    || list.stream().anyMatch(o -> o.pos().equals(c.pos()) && o.face() == c.face())) continue;
            list.add(c);
            any = true;
        }
        if (any) changed(level);
    }

    private void changed(ServerLevel level) {
        version++;
        setDirty();
        CableSyncPacket.sendAll(level, this);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Cable c : all()) list.add(write(c));
        tag.put("cables", list);
        return tag;
    }

    private static LuacuitCables load(CompoundTag tag, HolderLookup.Provider registries) {
        LuacuitCables cables = new LuacuitCables();
        for (Tag t : tag.getList("cables", Tag.TAG_COMPOUND)) {
            Cable c = read((CompoundTag) t);
            cables.byLuacuit.computeIfAbsent(c.luacuit(), p -> new ArrayList<>()).add(c);
        }
        return cables;
    }

    public static CompoundTag write(Cable c) {
        CompoundTag t = new CompoundTag();
        t.putLong("luacuit", c.luacuit().asLong());
        t.putLong("pos", c.pos().asLong());
        t.putByte("face", (byte) c.face().get3DDataValue());
        t.putString("name", c.name());
        return t;
    }

    public static Cable read(CompoundTag t) {
        return new Cable(BlockPos.of(t.getLong("luacuit")), BlockPos.of(t.getLong("pos")),
                Direction.from3DDataValue(t.getByte("face")), t.getString("name"));
    }
}
