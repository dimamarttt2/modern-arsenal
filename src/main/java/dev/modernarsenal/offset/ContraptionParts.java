package dev.modernarsenal.offset;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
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

/**
 * Offset parts carried by an assembled Create contraption (a coaxial gun on a CBC barrel). They are ordinary blocks of
 * the contraption: they turn with it, are saved with it and land in the world with it when it disassembles.
 * Create only syncs changes of blocks a contraption already has, so adding and removing goes through our own packet.
 */
public final class ContraptionParts {

    public static final double REACH = 6.0;

    /** Puts the part held in {@code hand} onto the contraption, next to {@code clicked} on its {@code face}. */
    public static void place(ServerPlayer player, AbstractContraptionEntity entity, BlockPos clicked, Direction face,
                             InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof OffsetBlock block)) return;
        Contraption contraption = entity.getContraption();
        BlockPos local = clicked.relative(face);
        if (!contraption.getBlocks().containsKey(clicked) || contraption.getBlocks().containsKey(local)) return;
        if (!near(player, entity, Vec3.atCenterOf(local))) return;

        BlockState state = block.defaultBlockState().setValue(OffsetBlock.FACING, facing(entity, player.getLookAngle()));
        BlockEntity be = block.newBlockEntity(local, state);
        if (be != null) be.applyComponentsFromItemStack(stack);
        CompoundTag nbt = be == null ? null : be.saveWithFullMetadata(player.registryAccess());
        if (nbt != null) {
            nbt.remove("x");
            nbt.remove("y");
            nbt.remove("z");
        }
        put(entity, local, state, nbt);
        if (!player.getAbilities().instabuild) stack.shrink(1);
    }

    /**
     * Where a part put on the contraption looks: along the barrel of a cannon (the way an oriented contraption was
     * assembled), else the horizontal way the player looks, in the contraption's block space.
     */
    public static Direction facing(AbstractContraptionEntity entity, Vec3 look) {
        if (entity instanceof OrientedContraptionEntity oriented && oriented.isInitialOrientationPresent()
                && oriented.getInitialOrientation().getAxis().isHorizontal()) {
            return oriented.getInitialOrientation();
        }
        Vec3 local = entity.reverseRotation(toPlot(entity, look), 1F);
        return Direction.getNearest(local.x, 0, local.z);
    }

    /** Takes a part off the contraption into the player's inventory, with whatever it holds. */
    public static void remove(ServerPlayer player, AbstractContraptionEntity entity, BlockPos local) {
        StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
        if (info == null || !(info.state().getBlock() instanceof OffsetBlock)) return;
        if (!near(player, entity, Vec3.atCenterOf(local))) return;
        put(entity, local, null, null);
        ItemStack item = new ItemStack(info.state().getBlock());
        if (info.nbt() != null && BlockEntity.loadStatic(local, info.state(), info.nbt(), player.registryAccess())
                instanceof OffsetBlockEntity part) {
            item.applyComponents(part.collectComponents());
            give(player, item);
            part.contents().forEach(s -> give(player, s.copy()));
        } else {
            give(player, item);
        }
    }

    /** Moves a carried part, as the adjuster does with one in the world. */
    public static void setOffset(ServerPlayer player, AbstractContraptionEntity entity, BlockPos local, int x, int y, int z,
                                 Quaternionf turn, int piece) {
        StructureBlockInfo info = entity.getContraption().getBlocks().get(local);
        if (info == null || !(info.state().getBlock() instanceof OffsetBlock) || info.nbt() == null) return;
        if (!near(player, entity, Vec3.atCenterOf(local))) return;
        CompoundTag nbt = info.nbt().copy();
        if (piece < 0) {
            OffsetBlockEntity.writeOffset(nbt, x, y, z);
            OffsetBlockEntity.writeTurn(nbt, new Quaternionf(turn).normalize());
        } else {
            Assembly.writePiece(nbt, piece, x, y, z, new Quaternionf(turn).normalize());
        }
        put(entity, local, info.state(), nbt);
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

    /** A world direction in the space of the Sable body the contraption rides on. */
    private static Vec3 toPlot(Entity entity, Vec3 direction) {
        SubLevel body = Sable.HELPER.getContaining(entity.level(), entity.position());
        return body == null ? direction : body.logicalPose().transformNormalInverse(direction);
    }

    private static boolean near(ServerPlayer player, AbstractContraptionEntity entity, Vec3 local) {
        Level level = player.level();
        return entity.level() == level && entity.isAlive()
                && player.getEyePosition().distanceToSqr(toWorld(entity, local, 1F)) <= REACH * REACH;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private ContraptionParts() {}
}
