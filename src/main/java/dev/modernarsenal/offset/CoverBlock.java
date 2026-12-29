package dev.modernarsenal.offset;

import com.simibubi.create.AllTags.AllBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** The blocks that can cover a part, by the rules of a Create copycat, and the ways they turn on it. */
public final class CoverBlock {

    /** The block an item covers a part with, turned to the {@code face} clicked on the part; null if it cannot. */
    public static @Nullable BlockState of(ItemStack stack, BlockGetter level, BlockPos pos, @Nullable Direction face) {
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        BlockState state = item.getBlock().defaultBlockState();
        if (!accepts(state, level, pos)) return null;
        if (face == null) return state;
        boolean side = face.getAxis() != Direction.Axis.Y;
        if (state.hasProperty(FACING)) state = state.setValue(FACING, face);
        if (state.hasProperty(HORIZONTAL_FACING) && side) state = state.setValue(HORIZONTAL_FACING, face);
        if (state.hasProperty(AXIS)) state = state.setValue(AXIS, face.getAxis());
        if (state.hasProperty(HORIZONTAL_AXIS) && side) state = state.setValue(HORIZONTAL_AXIS, face.getAxis());
        return state;
    }

    public static boolean accepts(BlockState state, BlockGetter level, BlockPos pos) {
        if (AllBlockTags.COPYCAT_ALLOW.matches(state.getBlock())) return true;
        if (AllBlockTags.COPYCAT_DENY.matches(state.getBlock()) || state.getBlock() instanceof EntityBlock
                || state.getBlock() instanceof StairBlock) return false;
        VoxelShape shape = state.getShape(level, pos);
        return !shape.isEmpty() && shape.bounds().equals(Shapes.block().bounds()) && !state.getCollisionShape(level, pos).isEmpty();
    }

    /** The block turned one step on, as another click with it turns a copycat's; the same if it has no ways to turn. */
    public static BlockState turned(BlockState state) {
        if (state.hasProperty(FACING)) return state.cycle(FACING);
        if (state.hasProperty(HORIZONTAL_FACING)) return state.setValue(HORIZONTAL_FACING, state.getValue(HORIZONTAL_FACING).getClockWise());
        if (state.hasProperty(AXIS)) return state.cycle(AXIS);
        if (state.hasProperty(HORIZONTAL_AXIS)) return state.cycle(HORIZONTAL_AXIS);
        return state.hasProperty(LIT) ? state.cycle(LIT) : state;
    }

    private CoverBlock() {}
}
