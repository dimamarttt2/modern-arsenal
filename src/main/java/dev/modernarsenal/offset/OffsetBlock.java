package dev.modernarsenal.offset;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.ContraptionWorld;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A block whose part is drawn by its renderer, moved by the block entity's offset. The outline and the collision follow
 * the offset, see SolidParts.
 */
public abstract class OffsetBlock extends BaseEntityBlock {

    /** Where the part looks: set to where the player faces when placing. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    protected OffsetBlock(BlockBehaviour.Properties properties) {
        super(properties.dynamicShape());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    /** The part at zero offset, in its own cell (it may reach out of it). */
    public abstract VoxelShape partShape(BlockState state);

    /** As {@link #partShape(BlockState)}, for a part whose settings change its shape. */
    public VoxelShape partShape(BlockState state, @Nullable BlockEntity part) {
        return partShape(state);
    }

    /** A shape drawn facing north, turned to each horizontal facing about the cell's centre. */
    public static Map<Direction, VoxelShape> byFacing(VoxelShape north) {
        Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape turned = Shapes.empty();
            for (AABB box : north.toAabbs()) turned = Shapes.or(turned, Shapes.create(turn(box, facing)));
            shapes.put(facing, turned.optimize());
        }
        return shapes;
    }

    private static AABB turn(AABB box, Direction facing) {
        return switch (facing) {
            case SOUTH -> new AABB(1 - box.maxX, box.minY, 1 - box.maxZ, 1 - box.minX, box.maxY, 1 - box.minZ);
            case EAST -> new AABB(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX);
            case WEST -> new AABB(box.minZ, box.minY, 1 - box.maxX, box.maxZ, box.maxY, 1 - box.minX);
            default -> box;
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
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
        // a contraption's world passes block entity lookups on to the real level at the same position
        if (level instanceof ContraptionWorld) return partShape(state);
        BlockEntity entity = level.getBlockEntity(pos);
        VoxelShape shape = partShape(state, entity);
        return entity instanceof OffsetBlockEntity part
                ? moved(turned(shape, part.turn()), part.offset()) : shape;
    }

    private static VoxelShape moved(VoxelShape shape, Vec3 offset) {
        return shape.move(offset.x, offset.y, offset.z);
    }

    /** Past this many boxes a turned shape is made of one: joining boxes that share no planes costs their count cubed. */
    private static final int MAX_TURNED = 24;

    /** A shape turned about the cell's centre; each box becomes the box around its turned corners. */
    public static VoxelShape turned(VoxelShape shape, Quaternionf turn) {
        if (Math.abs(turn.w) > 0.99999F) return shape;
        VoxelShape out = Shapes.empty();
        Vector3f c = new Vector3f();
        List<AABB> boxes = shape.toAabbs();
        for (AABB b : boxes.size() > MAX_TURNED ? List.of(shape.bounds()) : boxes) {
            Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
            for (int i = 0; i < 8; i++) {
                c.set((float) ((i & 1) == 0 ? b.minX : b.maxX) - 0.5F, (float) ((i & 2) == 0 ? b.minY : b.maxY) - 0.5F,
                        (float) ((i & 4) == 0 ? b.minZ : b.maxZ) - 0.5F);
                turn.transform(c);
                min.min(c);
                max.max(c);
            }
            out = Shapes.or(out, Shapes.create(new AABB(min.x, min.y, min.z, max.x, max.y, max.z).move(0.5, 0.5, 0.5)));
        }
        return out;
    }

    /**
     * Projectiles meet the whole part from here; everything else meets what of it lies in this cell, and the rest in the
     * colliders beside it.
     */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Projectile) {
            return getShape(state, level, pos, context);
        }
        return !(level instanceof ContraptionWorld) && level.getBlockEntity(pos) instanceof OffsetBlockEntity part
                ? part.solid().shape() : Shapes.empty();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof OffsetBlockEntity part) SolidParts.drop(level, pos, part.solid());
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    /**
     * As on a copycat: a full block from the hand covers the part's paint with its texture, the same one again turns it. It
     * only changes the look, so the block stays in the hand; Create's wrench takes the cover off in one click.
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof OffsetBlockEntity part)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        BlockState old = part.material();
        if (AllItems.WRENCH.isIn(stack)) {
            if (old == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                part.setMaterial(null);
                SoundType sound = old.getSoundType();
                level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        BlockState material = CoverBlock.of(stack, level, pos, null);
        if (material != null && old != null && old.is(material.getBlock())) material = CoverBlock.turned(old);
        // the guns and the channels are drawn without glass
        if (material == null || material.equals(old) || !material.isSolidRender(level, pos)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            part.setMaterial(material);
            SoundType sound = material.getSoundType();
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
