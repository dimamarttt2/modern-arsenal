package dev.modernarsenal.weapons.navy;

import com.mojang.serialization.MapCodec;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.weapons.navy.client.Monitors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** A screen for the bridge, larger with more of them side by side. A touch of the glass works it, sneaking opens its settings. */
public class MonitorBlock extends OffsetBlock {

    public static final MapCodec<MonitorBlock> CODEC = simpleCodec(MonitorBlock::new);

    private static final Map<Direction, VoxelShape> SHAPES = byFacing(Block.box(0.5, 0.5, 0, 15.5, 15.5, 3.5));

    public MonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MonitorBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, Navy.MONITOR_BE.get(), (l, p, s, monitor) -> monitor.tick());
    }

    /** One added to a screen looks where the screen does. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        BlockState beside = context.getLevel().getBlockState(context.getClickedPos().relative(context.getClickedFace().getOpposite()));
        return beside.is(this) && beside.getValue(FACING).getAxis() != context.getClickedFace().getAxis() ? state.setValue(FACING, beside.getValue(FACING)) : state;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!level.isClientSide && !state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) monitor.leave();
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) {
            if (player.isShiftKeyDown()) {
                if (player instanceof ServerPlayer server) SettingsPacket.open(server, monitor.main().getBlockPos());
            } else if (level.isClientSide) Monitors.touch(monitor);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
