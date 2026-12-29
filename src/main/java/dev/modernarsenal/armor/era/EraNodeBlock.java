package dev.modernarsenal.armor.era;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.BiConsumer;

/**
 * The small box that keeps a body's reactive armour; set it on the hull's centre line, since the workspace mirrors
 * across it. Unseen, walked through and passed by rounds and blasts: only its outline shows when aimed at. Right-click opens the workspace (client
 * side, ArmorClient). Broken, it gives back the elements left in the modules.
 */
public class EraNodeBlock extends BaseEntityBlock {

    public static final MapCodec<EraNodeBlock> CODEC = simpleCodec(EraNodeBlock::new);
    private static final VoxelShape SHAPE = Block.box(4, 4, 4, 12, 12, 12);

    public EraNodeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /** Seen by whoever aims at it, not by a round's ray. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Projectile) return Shapes.empty();
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /** A blast goes past it: it stays, drops nothing and shields nothing. */
    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                  BiConsumer<ItemStack, BlockPos> drops) {}

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {}

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The one who breaks it gets the elements at once, parts of them included; taken away otherwise, it drops the whole ones. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.getAbilities().instabuild && level.getBlockEntity(pos) instanceof EraNodeBlockEntity node) {
            for (EraPart part : node.parts()) EraWorkspace.refund(player, part);
            node.editable().clear();
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof EraNodeBlockEntity node) {
            for (EraPart part : node.parts()) {
                int items = EraWorkspace.worth(level, part) / EraStock.UNIT;
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), EraWorkspace.item(part).copyWithCount(items));
            }
            EraColliders.clearAll(node);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EraNodeBlockEntity(pos, state);
    }
}
