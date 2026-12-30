package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.core.era.EraCells;
import dev.modernarsenal.core.era.EraPanels;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;


import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Collectors;

/**
 * Holds the ERA modules and stands of its body within its workspace ({@link EraWorkspace}), so that they ride, turn and
 * are saved with the body and its schematic, and keeps their colliders. Parts are in the node's block space, from the
 * node block's corner.
 */
public class EraNodeBlockEntity extends BlockEntity {

    private static final Map<Level, Set<EraNodeBlockEntity>> LOADED = new WeakHashMap<>();

    private final List<EraPart> parts = new ArrayList<>();
    /** Collider cells, as offsets from the node; null until built once for parts saved before colliders. */
    @Nullable
    private Set<BlockPos> colliders;
    @Nullable
    private AABB bounds;
    private boolean measured;

    public EraNodeBlockEntity(BlockPos pos, BlockState state) {
        super(ArmorRegistries.ERA_NODE_BE.get(), pos, state);
    }

    /** Whether any node is loaded in the level: rounds look for modules only then. */
    public static boolean any(Level level) {
        Set<EraNodeBlockEntity> set = LOADED.get(level);
        return set != null && !set.isEmpty();
    }

    public static Collection<EraNodeBlockEntity> loaded(Level level) {
        Set<EraNodeBlockEntity> set = LOADED.get(level);
        return set == null ? List.of() : List.copyOf(set);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        LOADED.computeIfAbsent(level, l -> new HashSet<>()).add(this);
        // nodes saved when stands still had colliders drop those
        if (level.getServer() != null && (colliders == null || parts.stream().anyMatch(EraPart::stand))) {
            level.getServer().execute(() -> {
                if (!isRemoved()) EraColliders.sync(this);
            });
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        forget();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        forget();
    }

    private void forget() {
        Set<EraNodeBlockEntity> set = level == null ? null : LOADED.get(level);
        if (set != null) set.remove(this);
    }

    public List<EraPart> parts() {
        return Collections.unmodifiableList(parts);
    }

    public void add(EraPart part) {
        parts.add(part);
        commit();
    }

    public Optional<EraPart> find(UUID id) {
        for (EraPart part : parts) if (part.id.equals(id)) return Optional.of(part);
        return Optional.empty();
    }

    /** The parts to change in place, for a batch of edits; {@link #commit()} after. */
    public List<EraPart> editable() {
        return parts;
    }

    /** Puts a stretched module's tiles in its place as modules of their own, joined; nothing is won or lost by it. */
    public void split(UUID id) {
        EraPart part = find(id).orElse(null);
        if (part == null || level == null || !EraPreset.stretches(level.registryAccess(), part)) return;
        EraSpec spec = EraPreset.spec(level.registryAccess(), part);
        if (spec == null || part.pieces(spec) < 2) return;
        int at = parts.indexOf(part);
        parts.remove(at);
        for (int i = 0, n = part.pieces(spec); i < n; i++) parts.add(at + i, part.piece(spec, i));
        regroup();
    }

    /** Joined modules of one make are as strong as one module of their whole area. */
    private void regroup() {
        measured = false;
        Map<List<Object>, Float> areas = new HashMap<>();
        for (EraPart part : parts) {
            if (!part.groups.isEmpty() && !part.stand()) areas.merge(List.of(part.groups.getFirst(), part.preset), part.size.x * part.size.y, Float::sum);
        }
        for (EraPart part : parts) {
            part.joined = part.groups.isEmpty() || part.stand() ? 1
                    : areas.get(List.of(part.groups.getFirst(), part.preset)) / (part.size.x * part.size.y);
        }
    }

    /** The parts' places changed: rebuild colliders and tell the clients. */
    public void commit() {
        regroup();
        changed();
        EraColliders.sync(this);
    }

    /** A client moved parts for a preview: the cached bounds and joined areas go stale. */
    public void previewed() {
        regroup();
        bounds = null;
    }

    /** Measures the panels of the covered parts ({@link EraPart#runs}) once after the parts changed. */
    public void panels() {
        if (measured || level == null) return;
        measured = true;
        List<EraShape> shapes = new ArrayList<>();
        List<Object> covers = new ArrayList<>();
        for (EraPart part : parts) {
            EraSpec spec = EraPreset.spec(level.registryAccess(), part);
            shapes.add(part.shape(spec));
            // a spent module is lower than it was: whole ones do not go on into it
            covers.add(part.material == null || part.apart ? null : List.of(part.material, part.dead(spec)));
        }
        EraPanels.Run[][] runs = EraPanels.of(shapes, covers);
        for (int i = 0; i < runs.length; i++) parts.get(i).runs = runs[i];
    }

    Set<BlockPos> colliders() {
        return colliders == null ? Set.of() : colliders;
    }

    void setColliders(Set<BlockPos> colliders) {
        this.colliders = Set.copyOf(colliders);
        setChanged();
    }

    /** {@code layers} more of the cell are gone. */
    public void spendCell(EraPart part, EraSpec spec, int cell, int layers) {
        boolean alive = !part.dead(spec);
        part.spent = EraCells.spend(part.spent, cell, spec.cells(), part.layers, layers);
        if (alive && part.dead(spec)) commit();
        else changed();
    }

    /**
     * The cover takes {@code power} at {@code cell}; worn through, it loses that cell, without going off, and the rest of
     * the module stands. The client hears of it only at quarter steps, so a burst of fragments does not flood it.
     */
    public void damage(EraPart part, EraSpec spec, int cell, float power) {
        if (power <= 0 || part.dead(spec)) return;
        float strength = spec.coverStrength();
        int before = (int) (part.damage / strength * 4);
        part.damage += power;
        if (part.damage >= strength) {
            part.damage = 0;
            spendCell(part, spec, cell, part.layers);
        } else if ((int) (part.damage / strength * 4) != before) changed();
        else setChanged();
    }

    private void changed() {
        bounds = null;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** The node and all its parts, in its block space. */
    public AABB bounds() {
        if (bounds == null) {
            AABB box = new AABB(worldPosition);
            for (EraPart part : parts) {
                float r = part.size.length() / 2;
                Vec3 c = corner().add(part.centre.x, part.centre.y, part.centre.z);
                box = box.minmax(new AABB(c, c).inflate(r));
            }
            bounds = box;
        }
        return bounds;
    }

    // Frames: "local" is the node's block space from its corner; "world" is where things fly.

    public @Nullable SubLevel body() {
        return level == null ? null : Sable.HELPER.getContaining(level, worldPosition);
    }

    private Vec3 corner() {
        return Vec3.atLowerCornerOf(worldPosition);
    }

    public Vec3 toLocal(Vec3 world) {
        SubLevel body = body();
        return (body == null ? world : body.logicalPose().transformPositionInverse(world)).subtract(corner());
    }

    public Vec3 toWorld(Vec3 local) {
        SubLevel body = body();
        Vec3 block = local.add(corner());
        return body == null ? block : body.logicalPose().transformPosition(block);
    }

    public Vec3 normalToLocal(Vec3 world) {
        SubLevel body = body();
        return body == null ? world : body.logicalPose().transformNormalInverse(world);
    }

    public Vec3 normalToWorld(Vec3 local) {
        SubLevel body = body();
        return body == null ? local : body.logicalPose().transformNormal(local);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (EraPart part : parts) list.add(part.save());
        tag.put("parts", list);
        if (colliders != null) tag.putLongArray("colliders", colliders.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        parts.clear();
        for (Tag t : tag.getList("parts", Tag.TAG_COMPOUND)) {
            EraPart part = EraPart.load((CompoundTag) t);
            if (part != null) parts.add(part);
        }
        regroup();
        colliders = tag.contains("colliders") ? Arrays.stream(tag.getLongArray("colliders")).mapToObj(BlockPos::of)
                .collect(Collectors.toUnmodifiableSet()) : null;
        bounds = null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
