package dev.modernarsenal.weapons.atgm.launcher;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;
import dev.modernarsenal.offset.OffsetBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.Map;

/**
 * One bare launch tube for one kind of missile (and those the item tag {@code atgm_tube/<kind>} adds), without a stand;
 * loaded by hand, hopper or arm, it fires along its facing. Linked to an optics channel as a cannon it is laid and
 * switched like one; a redstone pulse (a Synaxis wire gives one) fires it. The adjuster moves it like any other part.
 */
public class AtgmTubeBlock extends OffsetBlock {

    public static final IntegerProperty LOADED = IntegerProperty.create("ammo", 0, 1);

    private final DeferredItem<?> round;
    private final TagKey<Item> alsoTakes;
    /** The muzzle, in pixels of a north-facing tube (negative: ahead of its cell). */
    private final int muzzleZ;
    private final int width;
    private final Map<Direction, VoxelShape> shapes;

    /** A tube {@code width} px across from {@code z0} to {@code z1}, as its model in scripts/item_models.py. */
    AtgmTubeBlock(Properties properties, String kind, DeferredItem<?> round, int width, int z0, int z1) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LOADED, 0));
        this.round = round;
        this.alsoTakes = ItemTags.create(ModernArsenal.id("atgm_tube/" + kind));
        this.muzzleZ = z0;
        this.width = width;
        double h = width / 2.0 + 1;
        this.shapes = byFacing(Block.box(8 - h, 8 - h, z0, 8 + h, 8 + h, z1));
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtgmLaunchers.LAUNCHER_BE.get(), (l, p, s, mount) -> mount.tick());
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        // never decoded: tubes are only made by AtgmLaunchers
        return MapCodec.unit(this);
    }

    boolean takes(ItemStack missile) {
        return missile.is(round.get()) || missile.is(alsoTakes);
    }

    int width() {
        return width;
    }

    /** Where a north-facing tube lets its missile out, in blocks from the centre: right of the facing, up, ahead. */
    Vec3 muzzle() {
        return new Vec3(0, 0, (8 - muzzleZ) / 16.0 + 0.05);
    }

    @Override
    public VoxelShape partShape(BlockState state) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    public VoxelShape partShape(BlockState state, @Nullable BlockEntity part) {
        return part instanceof AtgmLauncherBlockEntity bundle ? bundle.shape() : partShape(state);
    }

    /** All the tubes of a bundle as one shape. */
    static VoxelShape shape(AtgmLauncherBlockEntity bundle) {
        VoxelShape all = Shapes.empty();
        for (int i = 0; i < bundle.count(); i++) {
            int[] at = bundle.at(i);
            VoxelShape tube = turned(((AtgmTubeBlock) bundle.tubeState(i).getBlock()).partShape(bundle.tubeState(i)), bundle.turnOf(i));
            all = Shapes.or(all, tube.move(at[0] / 16.0, at[1] / 16.0, at[2] / 16.0));
        }
        return all;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LOADED);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AtgmLauncherBlockEntity(pos, state);
    }

    /** Another tube in hand joins the bundle (sneak places it instead); a wrench takes the tube looked at out. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity bundle)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof AtgmTubeBlock kind) {
            if (!level.isClientSide && bundle.addTube(kind) && !player.getAbilities().instabuild) stack.shrink(1);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (AllItems.WRENCH.isIn(stack) && bundle.count() > 1) {
            if (!level.isClientSide) {
                Vec3 eye = player.getEyePosition();
                int looked = bundle.tubeAt(eye, eye.add(player.getViewVector(1).scale(24)));
                bundle.removeTube(looked).forEach(out -> {
                    if (!player.getInventory().add(out)) player.drop(out, false);
                });
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!bundle.accepts(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && bundle.load(stack.copyWithCount(1)) && !player.getAbilities().instabuild) stack.shrink(1);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity launcher)) return InteractionResult.PASS;
        // an empty hand without sneaking sends the command to a remote torpedo
        if (!player.isShiftKeyDown()) return launcher.detonate() ? InteractionResult.SUCCESS : InteractionResult.PASS;
        if (!level.isClientSide) {
            ItemStack out = launcher.unload();
            if (!out.isEmpty() && !player.getInventory().add(out)) player.drop(out, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity launcher) {
            launcher.redstone(level.hasNeighborSignal(pos));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity launcher) {
            launcher.dropContents();
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
