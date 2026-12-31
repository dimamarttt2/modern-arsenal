package dev.modernarsenal.weapons.navy;

import com.mojang.serialization.MapCodec;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.settings.SettingsPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** A screen for the bridge. Right-click opens the display of the station it shows, sneaking its settings. */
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

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor) {
            Station station = monitor.shown();
            if (player.isShiftKeyDown()) SettingsPacket.open(server, pos);
            else if (station != null) {
                station.monitored(server);
                station.show(server);
            } else server.displayClientMessage(Component.translatable("block.modernarsenal.monitor.nothing"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
