package dev.modernarsenal.weapons;

import java.util.List;
import java.util.Comparator;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.MachineGunBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Machine guns carried by a contraption (a coaxial PKT on a CBC barrel) fire here, on the server: a contraption's
 * blocks do not tick. While the trigger is held, every gun of the contraption is run as a block entity loaded from
 * the contraption's data, in the contraption's frame; rounds, boxes and heat are written back to that data.
 * The trigger is held by an optics module's button or the cannon mount's bus input, renewed every tick.
 */
public final class CoaxFire {

    private static final int SAVE_INTERVAL = 10;
    private static final double ASSEMBLED_RANGE = 16;

    /** Finds the contraption a block (a cannon mount) carries; set by the mods that have such mounts. */
    private static final Set<Function<BlockEntity, AbstractContraptionEntity>> MOUNTS = new HashSet<>();

    /** The live block entity a contraption keeps for one of its blocks, if its mod keeps them (CBC does). */
    private static final Set<BiFunction<AbstractContraptionEntity, BlockPos, BlockEntity>> PRESENT = new HashSet<>();

    private static final Map<AbstractContraptionEntity, Long> HELD = new WeakHashMap<>();
    private static final Map<AbstractContraptionEntity, Map<BlockPos, MachineGunBlockEntity>> GUNS = new WeakHashMap<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(CoaxFire::onTick);
    }

    public static void registerMount(Function<BlockEntity, AbstractContraptionEntity> mount) {
        MOUNTS.add(mount);
    }

    /**
     * A contraption that keeps live block entities writes them over its block data when saved, so a carried gun
     * must be that entity, not a copy.
     */
    public static void registerPresent(BiFunction<AbstractContraptionEntity, BlockPos, BlockEntity> present) {
        PRESENT.add(present);
    }

    /** The contraption the block carries, or null. */
    public static AbstractContraptionEntity contraptionOf(BlockEntity mount) {
        for (Function<BlockEntity, AbstractContraptionEntity> f : MOUNTS) {
            AbstractContraptionEntity entity = f.apply(mount);
            if (entity != null) return entity;
        }
        return null;
    }

    /** Holds the trigger of the guns on the contraption the block carries, for this tick. */
    public static void hold(BlockEntity mount) {
        hold(contraptionOf(mount));
    }

    /**
     * Holds the trigger of the guns on the contraption at a linked block: a mount that carries one, or a block of
     * the contraption itself where it stood when assembled. Returns the contraption, or null.
     */
    public static AbstractContraptionEntity holdAt(Level level, BlockPos pos) {
        AbstractContraptionEntity entity = contraptionAt(level, pos);
        hold(entity);
        return entity;
    }

    /** The contraption at a linked block: one a mount there carries, or one assembled from it. Null when none. */
    public static AbstractContraptionEntity contraptionAt(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        AbstractContraptionEntity entity = contraptionOf(level.getBlockEntity(pos));
        return entity != null ? entity : assembledFrom(level, pos);
    }

    /** Whether the cannon at a linked block carries any machine gun. */
    public static boolean carriesGuns(Level level, BlockPos pos) {
        AbstractContraptionEntity entity = contraptionAt(level, pos);
        return entity != null && entity.getContraption() != null && entity.getContraption().getBlocks().values().stream()
                .anyMatch(info -> info.state().getBlock() instanceof MachineGunBlock);
    }

    /** The machine guns a contraption carries, by local position, in a stable order. */
    public static List<BlockPos> carried(AbstractContraptionEntity entity) {
        if (entity == null || entity.getContraption() == null) return List.of();
        return entity.getContraption().getBlocks().entrySet().stream()
                .filter(e -> e.getValue().state().getBlock() instanceof MachineGunBlock).map(e -> e.getKey())
                .sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ))
                .toList();
    }

    /** Reads a carried gun: the one firing now, or one loaded from the contraption's data. */
    public static <T> T read(ServerLevel level, AbstractContraptionEntity entity, BlockPos local, Function<Gun, T> get, T fallback) {
        if (entity.getContraption() == null) return fallback;
        StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
        if (info == null || !(info.state().getBlock() instanceof MachineGunBlock)) return fallback;
        Map<BlockPos, MachineGunBlockEntity> guns = GUNS.get(entity);
        MachineGunBlockEntity gun = guns == null ? null : guns.get(local);
        if (gun == null) gun = load(level, entity, local, info);
        return gun == null ? fallback : get.apply(gun.gun());
    }

    private static void hold(AbstractContraptionEntity entity) {
        if (entity != null && !entity.level().isClientSide) HELD.put(entity, entity.level().getGameTime());
    }

    private static AbstractContraptionEntity assembledFrom(Level level, BlockPos pos) {
        for (AbstractContraptionEntity e : level.getEntitiesOfClass(AbstractContraptionEntity.class,
                new AABB(pos).inflate(ASSEMBLED_RANGE))) {
            Contraption c = e.getContraption();
            if (c != null && c.anchor != null && c.getBlocks().containsKey(pos.subtract(c.anchor))) return e;
        }
        return null;
    }

    /**
     * Changes a carried gun (its belt) and saves it into the contraption at once. The gun that is firing right now
     * is the one changed, so a running burst does not write over the change.
     */
    public static void edit(ServerLevel level, AbstractContraptionEntity entity, BlockPos local,
                            Consumer<Gun> change) {
        if (entity.getContraption() == null) return;
        StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
        if (info == null || !(info.state().getBlock() instanceof MachineGunBlock)) return;
        Map<BlockPos, MachineGunBlockEntity> guns = GUNS.get(entity);
        MachineGunBlockEntity gun = guns == null ? null : guns.get(local);
        if (gun == null) gun = load(level, entity, local, info);
        if (gun == null) return;
        change.accept(gun.gun());
        if (gun.gun().takeDirty()) save(level, entity, info, gun);
    }

    private static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        Set<AbstractContraptionEntity> entities = new HashSet<>(HELD.keySet());
        entities.addAll(GUNS.keySet());
        for (AbstractContraptionEntity entity : entities) {
            if (entity.level() != level) continue;
            if (!entity.isAlive() || entity.getContraption() == null) {
                HELD.remove(entity);
                GUNS.remove(entity);
                continue;
            }
            boolean trigger = HELD.getOrDefault(entity, Long.MIN_VALUE) >= now - 1;
            Map<BlockPos, MachineGunBlockEntity> guns = GUNS.computeIfAbsent(entity, e -> new HashMap<>());
            if (trigger) load(level, entity, guns);
            for (BlockPos local : new ArrayList<>(guns.keySet())) {
                StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
                MachineGunBlockEntity gun = guns.get(local);
                if (info == null || !(info.state().getBlock() instanceof MachineGunBlock)) {
                    guns.remove(local);
                    continue;
                }
                gun.gun().profile().ifPresent(p -> gun.gun().fireTick(level, p, trigger));
                boolean idle = !trigger && gun.gun().heat() <= 0;
                if ((idle || now % SAVE_INTERVAL == 0) && gun.gun().takeDirty()) save(level, entity, info, gun);
                if (idle) guns.remove(local);
            }
            if (!trigger) HELD.remove(entity);
            if (guns.isEmpty()) GUNS.remove(entity);
        }
    }

    private static void load(ServerLevel level, AbstractContraptionEntity entity, Map<BlockPos, MachineGunBlockEntity> guns) {
        entity.getContraption().getBlocks().forEach((local, info) -> {
            if (!(info.state().getBlock() instanceof MachineGunBlock) || guns.containsKey(local)) return;
            MachineGunBlockEntity gun = load(level, entity, local, info);
            if (gun != null) guns.put(local, gun);
        });
    }

    private static MachineGunBlockEntity load(ServerLevel level, AbstractContraptionEntity entity, BlockPos local,
                                              StructureBlockInfo info) {
        MachineGunBlockEntity gun = present(entity, local);
        if (gun == null) gun = create(level, local, info.state(), info.nbt());
        if (gun == null) return null;
        gun.setLevel(level);
        gun.gun().carry(frame(entity));
        return gun;
    }

    private static MachineGunBlockEntity present(AbstractContraptionEntity entity, BlockPos local) {
        for (BiFunction<AbstractContraptionEntity, BlockPos, BlockEntity> f : PRESENT) {
            if (f.apply(entity, local) instanceof MachineGunBlockEntity gun) return gun;
        }
        return null;
    }

    private static MachineGunBlockEntity create(ServerLevel level, BlockPos local, BlockState state, CompoundTag nbt) {
        if (nbt == null) {
            BlockEntityType<?> type = WeaponsRegistries.MACHINE_GUN_BE.get();
            return type.create(local, state) instanceof MachineGunBlockEntity gun ? gun : null;
        }
        return BlockEntity.loadStatic(local, state, nbt, level.registryAccess()) instanceof MachineGunBlockEntity gun ? gun : null;
    }

    private static void save(ServerLevel level, AbstractContraptionEntity entity, StructureBlockInfo info, MachineGunBlockEntity gun) {
        CompoundTag nbt = gun.saveWithFullMetadata(level.registryAccess());
        nbt.remove("x");
        nbt.remove("y");
        nbt.remove("z");
        ContraptionParts.put(entity, info.pos(), info.state(), nbt);
    }

    /** The contraption's block space in the world, through the Sable body it rides on. */
    private static Gun.Frame frame(AbstractContraptionEntity entity) {
        return new Gun.Frame() {
            @Override
            public Vec3 position(Vec3 local) {
                return ContraptionParts.toWorld(entity, local, 1F);
            }

            @Override
            public Vector3f direction(Vector3f local) {
                Vec3 origin = position(Vec3.ZERO);
                Vec3 tip = position(new Vec3(local.x, local.y, local.z));
                return new Vector3f((float) (tip.x - origin.x), (float) (tip.y - origin.y), (float) (tip.z - origin.z));
            }
        };
    }

    private CoaxFire() {}
}
