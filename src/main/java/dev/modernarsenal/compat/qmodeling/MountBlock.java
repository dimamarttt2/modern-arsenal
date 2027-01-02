package dev.modernarsenal.compat.qmodeling;

import dev.modernarsenal.settings.SettingsPacket;
import com.mojang.serialization.MapCodec;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import qwxon.qmodeling.block.WorkspaceBlock;
import qwxon.qmodeling.block.entity.WorkspaceCollisionMode;

import java.util.List;

/**
 * A mount: a qModeling workspace whose folders turn. Its key opens the model editor, as on any workspace; sneak +
 * right-click with an empty hand opens the mount's settings with the assembly button.
 */
public class MountBlock extends WorkspaceBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** Turns and lifts; a vertical one only lifts. */
    public final boolean full;

    public MountBlock(boolean full) {
        this.full = full;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(ignored -> new MountBlock(full));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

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

    /** Solid as its model is; a collision chosen in the editor goes first. Projectiles pass the model. */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        boolean modelled = state.getValue(COLLISION_MODE) == WorkspaceCollisionMode.NONE
                && !(context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Projectile);
        if (!modelled) return super.getCollisionShape(state, level, pos, context);
        // Sable asks with no block entity for the mass: empty there, and a body of mounts alone is thrown away
        return level.getBlockEntity(pos) instanceof MountBlockEntity mount ? mount.solid().shape() : MountSolids.foot(full);
    }

    /** Its renderer draws it all. */
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MountBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, QModelingMounts.MOUNT_BE.get(), MountBlockEntity::tick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof MountBlockEntity mount) {
            SolidParts.drop(level, pos, mount.solid());
            mount.mount().takeApart();
        }
        super.onRemove(state, level, pos, now, moved);
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, @Nullable BlockEntity be, ItemStack tool) {
        player.awardStat(Stats.BLOCK_MINED.get(this));
        player.causeFoodExhaustion(0.005F);
        if (!level.isClientSide && be instanceof MountBlockEntity mount) popResource(level, pos, mount.toItem());
    }

    /** Blown up, it still leaves its item: the model in it is the player's work. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MountBlockEntity mount ? List.of(mount.toItem()) : List.of();
    }

    /** Creative drops nothing by itself, but a model is not to be lost to a stray hit. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && level.getBlockEntity(pos) instanceof MountBlockEntity mount
                && !mount.getPartsView().isEmpty()) popResource(level, pos, mount.toItem());
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !(level.getBlockEntity(pos) instanceof MountBlockEntity mount)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) SettingsPacket.open(server, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
