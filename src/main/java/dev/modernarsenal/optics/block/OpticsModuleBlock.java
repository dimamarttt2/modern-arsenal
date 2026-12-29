package dev.modernarsenal.optics.block;

import com.mojang.serialization.MapCodec;
import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.optics.OpticsRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** The optics module; sneak + right-click with an empty hand opens its settings. */
public class OpticsModuleBlock extends OffsetBlock implements NetworkBlockEntityBlockUi {

    public static final MapCodec<OpticsModuleBlock> CODEC = simpleCodec(OpticsModuleBlock::new);

    // The lens (optics_module model, facing north): x 6..10, y 6..10, z 5..11
    private static final VoxelShape NORTH_SOUTH = Block.box(6, 6, 5, 10, 10, 11);
    private static final VoxelShape EAST_WEST = Block.box(5, 6, 6, 11, 10, 10);

    public OpticsModuleBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? EAST_WEST : NORTH_SOUTH;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OpticsModuleBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, OpticsRegistries.OPTICS_MODULE_BE.get(), (l, p, s, module) -> module.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !(level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity module)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer server) module.openSettings(server);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
