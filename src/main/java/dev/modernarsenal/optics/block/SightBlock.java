package dev.modernarsenal.optics.block;

import com.mojang.serialization.MapCodec;
import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.client.SightSession;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/** Right-click looks through the sight, sneak + right-click with an empty hand opens its Synaxis settings. */
public class SightBlock extends BaseEntityBlock implements NetworkBlockEntityBlockUi {

    public static final MapCodec<SightBlock> CODEC = simpleCodec(SightBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    // Model bounds (block/sight) in 1/16 blocks, facing north: x 2.26..13.74, z 0..9.4
    private static final VoxelShape NORTH = Block.box(2.26, 1, 0, 13.74, 14, 9.4);
    private static final VoxelShape EAST = Block.box(6.6, 1, 2.26, 16, 14, 13.74);
    private static final VoxelShape SOUTH = Block.box(2.26, 1, 6.6, 13.74, 14, 16);
    private static final VoxelShape WEST = Block.box(0, 1, 2.26, 9.4, 14, 13.74);

    // Collision as Vestalihy's AimingBlock: a 3 px plate on the back wall and a foot under it,
    // so a player standing up from a seat in front of the sight does not hit it
    private static final VoxelShape SOLID_NORTH = Shapes.or(Block.box(5.5, 0, 0, 10.5, 3, 3), Block.box(2.5, 3, 0, 13.5, 15, 3));
    private static final VoxelShape SOLID_SOUTH = Shapes.or(Block.box(5.5, 0, 13, 10.5, 3, 16), Block.box(2.5, 3, 13, 13.5, 15, 16));
    private static final VoxelShape SOLID_EAST = Shapes.or(Block.box(13, 0, 5.5, 16, 3, 10.5), Block.box(13, 3, 2.5, 16, 15, 13.5));
    private static final VoxelShape SOLID_WEST = Shapes.or(Block.box(0, 0, 5.5, 3, 3, 10.5), Block.box(0, 3, 2.5, 3, 15, 13.5));

    public SightBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> SOLID_EAST;
            case SOUTH -> SOLID_SOUTH;
            case WEST -> SOLID_WEST;
            default -> SOLID_NORTH;
        };
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SightBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, OpticsRegistries.SIGHT_BE.get(), (l, p, s, sight) -> sight.tick());
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // let the connector item handle the click instead of the block's own use
        return stack.is(OpticsRegistries.OPTICS_CONNECTOR.get())
                ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SightBlockEntity sight)) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer server) ManagerPacket.send(server, sight, true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide && !SightSession.enter(level, pos, sight)) {
            player.displayClientMessage(Component.translatable("optics.modernarsenal.sight.no_module"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
