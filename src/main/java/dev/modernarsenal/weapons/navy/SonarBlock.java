package dev.modernarsenal.weapons.navy;

import com.mojang.serialization.MapCodec;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.settings.SettingsPacket;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** The sonar's dome, hung under a hull. Right-click opens its display, sneaking its settings. */
public class SonarBlock extends OffsetBlock {

    public static final MapCodec<SonarBlock> CODEC = simpleCodec(SonarBlock::new);

    private static final Map<Direction, VoxelShape> SHAPES = byFacing(Shapes.or(
            Block.box(2, 14, 2, 14, 16, 14), Block.box(3, 5, 3, 13, 14, 13), Block.box(5, 3, 5, 11, 5, 11)));

    public SonarBlock(Properties properties) {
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
        return new SonarBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, Navy.SONAR_BE.get(), (l, p, s, sonar) -> sonar.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof SonarBlockEntity sonar) {
            if (player.isShiftKeyDown()) SettingsPacket.open(server, pos);
            else sonar.show(server);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
