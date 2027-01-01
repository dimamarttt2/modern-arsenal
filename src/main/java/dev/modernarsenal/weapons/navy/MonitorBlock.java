package dev.modernarsenal.weapons.navy;

import com.mojang.serialization.MapCodec;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.weapons.navy.client.Monitors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.net.ManagerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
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

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** A screen for the bridge, larger with more of them side by side. A touch of the glass works it, sneaking opens its settings. */
public class MonitorBlock extends OffsetBlock {

    public static final MapCodec<MonitorBlock> CODEC = simpleCodec(MonitorBlock::new);

    /** By the sides joined to more of the screen: there it reaches the edge of the block. */
    private static final List<Map<Direction, VoxelShape>> SHAPES = IntStream.range(0, 16).mapToObj(joined -> byFacing(Block.box(
            (joined & 1) != 0 ? 0 : 0.5, (joined & 4) != 0 ? 0 : 0.5, 0, (joined & 2) != 0 ? 16 : 15.5, (joined & 8) != 0 ? 16 : 15.5, 3.5))).toList();

    public MonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return SHAPES.getFirst().get(state.getValue(FACING));
    }

    @Override
    public VoxelShape partShape(BlockState state, BlockEntity part) {
        return SHAPES.get(part instanceof MonitorBlockEntity monitor ? monitor.joined() : 0).get(state.getValue(FACING));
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
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.is(OpticsRegistries.OPTICS_CONNECTOR.get()) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) {
            if (player.isShiftKeyDown()) {
                MonitorBlockEntity main = monitor.main();
                if (player instanceof ServerPlayer server) {
                    if (main.stations().isEmpty()) SettingsPacket.open(server, main.getBlockPos());
                    else ManagerPacket.send(server, main, true);
                }
            } else if (level.isClientSide) Monitors.touch(monitor);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
