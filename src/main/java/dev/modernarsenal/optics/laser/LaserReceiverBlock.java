package dev.modernarsenal.optics.laser;

import com.mojang.serialization.MapCodec;
import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.optics.OpticsRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** The laser receiver: it sees the half of the world in front of it. Sneak + right-click opens its settings. */
public class LaserReceiverBlock extends OffsetBlock implements NetworkBlockEntityBlockUi {

    public static final MapCodec<LaserReceiverBlock> CODEC = simpleCodec(LaserReceiverBlock::new);

    private static final Map<Direction, VoxelShape> SHAPES = byFacing(Shapes.or(
            Block.box(5, 4, 5, 11, 5, 11), Block.box(7, 5, 7, 9, 7, 9),
            Block.box(6, 7, 6, 10, 11, 10), Block.box(5, 11, 5, 11, 12, 10)));

    public LaserReceiverBlock(BlockBehaviour.Properties properties) {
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

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LaserReceiverBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, OpticsRegistries.LASER_RECEIVER_BE.get(), (l, p, s, receiver) -> receiver.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !(level.getBlockEntity(pos) instanceof LaserReceiverBlockEntity receiver)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer server) receiver.openSettings(server);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
