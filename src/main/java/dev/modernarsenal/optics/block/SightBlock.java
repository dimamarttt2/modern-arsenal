package dev.modernarsenal.optics.block;

import com.mojang.serialization.MapCodec;
import com.verr1.synaxis.foundation.ui.ldlib.NetworkBlockEntityBlockUi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.optics.net.ManagerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Right-click looks through the sight, sneak + right-click with an empty hand opens its Synaxis settings. */
public class SightBlock extends OffsetBlock implements NetworkBlockEntityBlockUi {

    public static final MapCodec<SightBlock> CODEC = simpleCodec(SightBlock::new);

    // Model bounds (block/sight)
    private static final Map<Direction, VoxelShape> SHAPES = byFacing(Block.box(2.26, 1, 0, 13.74, 14, 9.4));

    // Collision as Vestalihy's AimingBlock: a 3 px plate on the back wall and a foot under it,
    // so a player standing up from a seat in front of the sight does not hit it
    private static final Map<Direction, VoxelShape> PLATES = byFacing(
            Shapes.or(Block.box(5.5, 0, 0, 10.5, 3, 3), Block.box(2.5, 3, 0, 13.5, 15, 3)));

    public SightBlock(BlockBehaviour.Properties properties) {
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

    static VoxelShape plate(BlockState state) {
        return PLATES.get(state.getValue(FACING));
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
        // a held block looks through the sight, it does not cover it; the connector item handles its click itself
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
