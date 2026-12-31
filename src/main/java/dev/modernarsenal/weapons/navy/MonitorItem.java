package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.offset.OffsetBlock;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Used on a monitor, it goes beside it on the side clicked: the screen grows that way. */
public class MonitorItem extends BlockItem {

    private static final int FAR = 8;

    public MonitorItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        boolean grows = context.getPlayer() != null && !context.getPlayer().isShiftKeyDown()
                && context.getLevel().getBlockState(context.getClickedPos()).is(getBlock());
        return grows ? useOn(context) : InteractionResult.PASS;
    }

    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos().relative(context.getClickedFace().getOpposite());
        if (context.isSecondaryUseActive() || !level.getBlockState(clicked).is(getBlock())) return context;
        Direction side = side(context, clicked, level.getBlockState(clicked).getValue(OffsetBlock.FACING).getClockWise());
        BlockPos pos = clicked;
        for (int i = 0; i < FAR && level.getBlockState(pos).is(getBlock()); i++) pos = pos.relative(side);
        return level.getBlockState(pos).canBeReplaced() ? BlockPlaceContext.at(context, pos, side) : null;
    }

    /** The edge of the block closest to the click. */
    private static Direction side(BlockPlaceContext context, BlockPos clicked, Direction right) {
        Vec3 middle = Vec3.atCenterOf(clicked), at = context.getClickLocation();
        SubLevel body = Sable.HELPER.getContaining(context.getLevel(), clicked);
        if (body != null && at.distanceTo(middle) > 2) at = body.logicalPose().transformPositionInverse(at);
        Vec3 way = at.subtract(middle);
        double across = way.x * right.getStepX() + way.z * right.getStepZ();
        if (Math.abs(way.y) > Math.abs(across)) return way.y > 0 ? Direction.UP : Direction.DOWN;
        return across > 0 ? right : right.getOpposite();
    }
}
