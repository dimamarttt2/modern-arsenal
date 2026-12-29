package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Comparator;
import java.util.List;

/**
 * An errand of an arm beyond its own points: take {@code count} of an item ({@code item}: id or name, empty for any)
 * at {@code from}, put what it holds at {@code to}; either may be null. Places are in the space of the body they are
 * on, so they move with it. {@code toss}: drop it there whatever is in the way.
 */
public record ArmJob(Vec3 from, Vec3 to, String item, int count, boolean toss) {

    /** How near an item lies to a place to be picked up there, blocks. */
    private static final double PICKUP = 1;

    public ArmJob(Vec3 from, Vec3 to, String item, int count) {
        this(from, to, item, count, false);
    }

    /** The same errand asked again, the places a little off since the vehicle has moved. */
    public boolean sameAs(ArmJob other) {
        return other != null && near(from, other.from) && near(to, other.to) && item.equals(other.item) && count == other.count;
    }

    private static boolean near(Vec3 a, Vec3 b) {
        return a == null || b == null ? a == b : a.distanceToSqr(b) < 1;
    }

    /**
     * The place a script means by a point: a block there, on whatever body, else the air, kept in the arm's own body.
     * A point in a body's block space already is taken as it is.
     */
    public static Vec3 place(ServerLevel level, BlockPos arm, Vec3 point) {
        if (Sable.HELPER.getContaining(level, BlockPos.containing(point)) != null) return point;
        for (SubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (body.isRemoved() || !body.boundingBox().toMojang().inflate(1).contains(point)) continue;
            Vec3 local = body.logicalPose().transformPositionInverse(point);
            if (!level.getBlockState(BlockPos.containing(local)).isAir()) return local;
        }
        SubLevel own = Sable.HELPER.getContaining(level, arm);
        return own == null || !level.getBlockState(BlockPos.containing(point)).isAir() ? point
                : own.logicalPose().transformPositionInverse(point);
    }

    static Vec3 world(ServerLevel level, Vec3 place) {
        SubLevel body = Sable.HELPER.getContaining(level, BlockPos.containing(place));
        return body == null ? place : body.logicalPose().transformPosition(place);
    }

    /** The place in the arm's own space, for its joints. */
    public static Vec3 forArm(ServerLevel level, BlockPos arm, Vec3 place) {
        SubLevel own = Sable.HELPER.getContaining(level, arm);
        if (own == Sable.HELPER.getContaining(level, BlockPos.containing(place))) return place;
        Vec3 world = world(level, place);
        return own == null ? world : own.logicalPose().transformPositionInverse(world);
    }

    public static boolean inReach(ServerLevel level, BlockPos arm, Vec3 place) {
        return forArm(level, arm, place).distanceTo(Vec3.atCenterOf(arm)) <= ArmBlockEntity.getRange() + 1;
    }

    /** What the arm gets at the place: out of the block there, a spent cartridge out of a breech, or off the ground. */
    public ItemStack take(ServerLevel level, ArmBlockEntity arm) {
        BlockPos pos = BlockPos.containing(from);
        ItemStack spent = Propellant.get().takeSpent(level, pos, true);
        if (!spent.isEmpty() && Loaders.matches(spent, item)) return Propellant.get().takeSpent(level, pos, false);
        ArmInteractionPoint point = ArmInteractionPoint.create(level, pos, level.getBlockState(pos));
        if (point != null) {
            for (int slot = 0; slot < point.getSlotCount(arm); slot++) {
                ItemStack found = point.extract(arm, slot, count, true);
                if (!found.isEmpty() && Loaders.matches(found, item)) return point.extract(arm, slot, count, false);
            }
        } else if (handler(level, pos) instanceof IItemHandler handler) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack found = handler.extractItem(slot, count, true);
                if (!found.isEmpty() && Loaders.matches(found, item)) return handler.extractItem(slot, count, false);
            }
        }
        Vec3 world = world(level, from);
        List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(world, 2 * PICKUP, 2 * PICKUP, 2 * PICKUP),
                e -> e.isAlive() && Loaders.matches(e.getItem(), item));
        ItemEntity nearest = lying.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(world))).orElse(null);
        if (nearest == null) return ItemStack.EMPTY;
        ItemStack rest = nearest.getItem().copy();
        ItemStack taken = rest.split(count);
        if (rest.isEmpty()) nearest.discard();
        else nearest.setItem(rest);
        return taken;
    }

    /** Puts the stack into the block at the place, or drops it where nothing is in the way; what is left over. */
    public ItemStack put(ServerLevel level, ArmBlockEntity arm, ItemStack stack) {
        BlockPos pos = BlockPos.containing(to);
        if (!toss) {
            ArmInteractionPoint point = ArmInteractionPoint.create(level, pos, level.getBlockState(pos));
            if (point != null) return point.insert(arm, stack.copy(), false);
            if (handler(level, pos) instanceof IItemHandler handler) return ItemHandlerHelper.insertItem(handler, stack.copy(), false);
            if (!open(level, pos)) return stack;
        }
        Vec3 world = world(level, to);
        ItemEntity dropped = new ItemEntity(level, world.x, world.y, world.z, stack.copy(), 0, 0, 0);
        dropped.setDefaultPickUpDelay();
        return level.addFreshEntity(dropped) ? ItemStack.EMPTY : stack;
    }

    private static IItemHandler handler(ServerLevel level, BlockPos pos) {
        IItemHandler any = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        return any != null ? any : level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(SolidParts.PART_COLLIDER) || state.getCollisionShape(level, pos).isEmpty();
    }

    /** Drops what the arm holds beside it: away from {@code weapon} if there is room, else to a side, else above. */
    public static ArmJob toss(ServerLevel level, BlockPos arm, BlockPos weapon) {
        Direction away = weapon == null ? Direction.NORTH
                : Direction.getNearest(arm.getX() - weapon.getX(), 0, arm.getZ() - weapon.getZ());
        if (away.getAxis().isVertical()) away = Direction.NORTH;
        for (Direction side : new Direction[]{away, away.getClockWise(), away.getCounterClockWise(), Direction.UP}) {
            if (open(level, arm.relative(side)) && open(level, arm.relative(side, 2))) return toss(arm.relative(side, 2));
        }
        return toss(arm.above());
    }

    private static ArmJob toss(BlockPos pos) {
        return new ArmJob(null, Vec3.atCenterOf(pos), "", 0, true);
    }
}
