package dev.modernarsenal.weapons.navy;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.settings.SettingsPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Locale;
import java.util.Map;

/** A search or tracking radar, or the receiver that hears them. Right-click opens its display, sneaking its settings. */
public class RadarBlock extends OffsetBlock {

    public enum Mode implements StringRepresentable {

        SEARCH(Shapes.or(Block.box(3, 0, 3, 13, 7, 13), Block.box(5.5, 7, 5.5, 10.5, 11, 10.5), Block.box(1, 11, 1, 15, 16, 15))),
        TRACK(Shapes.or(Block.box(3, 0, 3, 13, 3, 13), Block.box(1, 3, 3, 15, 16, 12))),
        WARNER(Shapes.or(Block.box(6, 0, 6, 10, 5, 10), Block.box(3.5, 5, 3.5, 12.5, 11, 12.5)));

        private final Map<Direction, VoxelShape> shapes;

        Mode(VoxelShape north) {
            shapes = byFacing(north);
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Radiating; the receiver never does. */
    public static final BooleanProperty ON = BlockStateProperties.ENABLED;

    public static final MapCodec<RadarBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(b -> b.mode), propertiesCodec()).apply(i, RadarBlock::new));

    public final Mode mode;

    public RadarBlock(Mode mode, Properties properties) {
        super(properties);
        this.mode = mode;
        registerDefaultState(defaultBlockState().setValue(ON, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return mode.shapes.get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return mode == Mode.WARNER ? new WarnerBlockEntity(pos, state) : new RadarBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return mode == Mode.WARNER ? createTickerHelper(type, Navy.WARNER_BE.get(), (l, p, s, warner) -> warner.tick())
                : createTickerHelper(type, Navy.RADAR_BE.get(), (l, p, s, radar) -> radar.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof Station station) {
            if (player.isShiftKeyDown()) SettingsPacket.open(server, pos);
            else station.show(server);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
