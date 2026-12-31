package dev.modernarsenal.offset;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Offset parts carried by an assembled Create contraption (a coaxial gun on a CBC barrel). They are ordinary blocks of
 * the contraption: they turn with it, are saved with it and land in the world with it when it disassembles.
 * Create only syncs changes of blocks a contraption already has, so adding and removing goes through our own packet.
 */
public final class ContraptionParts {

    public static final double REACH = 6.0;

    /** The block entities a contraption keeps for its blocks on the server, or null; set by the mods that keep them. */
    private static Function<Contraption, Map<BlockPos, BlockEntity>> live = c -> null;

    /**
     * A contraption that keeps live block entities writes them over its block data when saved, so a part it carries
     * must be that entity, not a copy.
     */
    public static void registerLive(Function<Contraption, Map<BlockPos, BlockEntity>> kept) {
        live = kept;
    }

    /** A carried part: the one the contraption keeps, else one loaded from its data; null when there is none. */
    @Nullable
    public static OffsetBlockEntity part(Level level, AbstractContraptionEntity entity, BlockPos local) {
        StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
        if (info == null || !(info.state().getBlock() instanceof OffsetBlock)) return null;
        Map<BlockPos, BlockEntity> kept = live.apply(entity.getContraption());
        if (kept != null && kept.get(local) instanceof OffsetBlockEntity part) return part;
        BlockEntity part = info.nbt() == null ? ((OffsetBlock) info.state().getBlock()).newBlockEntity(local, info.state())
                : BlockEntity.loadStatic(local, info.state(), info.nbt(), level.registryAccess());
        return part instanceof OffsetBlockEntity offset ? offset : null;
    }

    /** Puts a part on the contraption, at its own position. */
    public static void add(AbstractContraptionEntity entity, OffsetBlockEntity part) {
        Map<BlockPos, BlockEntity> kept = live.apply(entity.getContraption());
        if (kept != null) {
            part.setLevel(entity.level());
            kept.put(part.getBlockPos(), part);
        }
        put(entity, part.getBlockPos(), part.getBlockState(), data(part, entity.level().registryAccess()));
    }

    /** Takes a part off the contraption: its item and whatever it holds. */
    public static List<ItemStack> take(Level level, AbstractContraptionEntity entity, BlockPos local) {
        OffsetBlockEntity part = part(level, entity, local);
        if (part == null) return List.of();
        Map<BlockPos, BlockEntity> kept = live.apply(entity.getContraption());
        if (kept != null) kept.remove(local);
        put(entity, local, null, null);
        ItemStack item = new ItemStack(part.getBlockState().getBlock());
        item.applyComponents(part.collectComponents());
        List<ItemStack> all = new ArrayList<>(List.of(item));
        part.contents().forEach(s -> all.add(s.copy()));
        return all;
    }

    /** Takes a part off the contraption into the player's inventory. */
    public static void remove(ServerPlayer player, AbstractContraptionEntity entity, BlockPos local) {
        if (near(player, entity, Vec3.atCenterOf(local))) take(player.level(), entity, local).forEach(s -> give(player, s));
    }

    /** Moves a carried part, as the adjuster does with one in the world. */
    public static void setOffset(ServerPlayer player, AbstractContraptionEntity entity, BlockPos local, int x, int y, int z,
                                 Quaternionf turn, int piece) {
        OffsetBlockEntity part = part(player.level(), entity, local);
        if (part == null || !near(player, entity, Vec3.atCenterOf(local))) return;
        CompoundTag nbt = data(part, player.registryAccess());
        if (piece < 0) {
            OffsetBlockEntity.writeOffset(nbt, x, y, z);
            OffsetBlockEntity.writeTurn(nbt, new Quaternionf(turn).normalize());
        } else {
            Assembly.writePiece(nbt, piece, x, y, z, new Quaternionf(turn).normalize());
        }
        part.loadWithComponents(nbt, player.registryAccess());
        put(entity, local, part.getBlockState(), nbt);
    }

    /** A part's data as a contraption keeps it, without a position. */
    public static CompoundTag data(BlockEntity part, HolderLookup.Provider registries) {
        CompoundTag nbt = part.saveWithFullMetadata(registries);
        nbt.remove("x");
        nbt.remove("y");
        nbt.remove("z");
        return nbt;
    }

    /** Sets or (with a null state) clears a block of the contraption on the server and on every client tracking it. */
    public static void put(AbstractContraptionEntity entity, BlockPos local, @Nullable BlockState state, @Nullable CompoundTag nbt) {
        apply(entity, local, state, nbt);
        PacketDistributor.sendToPlayersTrackingEntity(entity, new ContraptionPartSyncPacket(entity.getId(), local,
                java.util.Optional.ofNullable(state), nbt == null ? new CompoundTag() : nbt));
    }

    static void apply(AbstractContraptionEntity entity, BlockPos local, @Nullable BlockState state, @Nullable CompoundTag nbt) {
        Contraption contraption = entity.getContraption();
        if (state == null) {
            contraption.getBlocks().remove(local);
        } else {
            contraption.getBlocks().put(local, new StructureBlockInfo(local, state, nbt == null || nbt.isEmpty() ? null : nbt));
            contraption.bounds = contraption.bounds.minmax(new AABB(local));
        }
        contraption.invalidateColliders();
        if (entity.level().isClientSide) contraption.resetClientContraption();
    }

    /** A point of the contraption, in its block space, in the world (out of the Sable body it rides on). */
    public static Vec3 toWorld(AbstractContraptionEntity entity, Vec3 local, float partialTick) {
        Vec3 plot = entity.toGlobalVector(local, partialTick);
        SubLevel body = Sable.HELPER.getContaining(entity.level(), entity.position());
        return body == null ? plot : body.logicalPose().transformPosition(plot);
    }

    /** A world point in the contraption's block space. */
    public static Vec3 toLocal(AbstractContraptionEntity entity, Vec3 world, float partialTick) {
        SubLevel body = Sable.HELPER.getContaining(entity.level(), entity.position());
        return entity.toLocalVector(body == null ? world : body.logicalPose().transformPositionInverse(world), partialTick);
    }

    public static boolean near(ServerPlayer player, AbstractContraptionEntity entity, Vec3 local) {
        Level level = player.level();
        return entity.level() == level && entity.isAlive()
                && player.getEyePosition().distanceToSqr(toWorld(entity, local, 1F)) <= REACH * REACH;
    }

    public static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private ContraptionParts() {}
}
