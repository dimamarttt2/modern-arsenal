package dev.modernarsenal.mixin.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.modernarsenal.core.CellVoxels;
import dev.modernarsenal.solid.SolidBody;
import dev.modernarsenal.solid.SolidCell;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.physics.impl.rapier.Rapier3D;
import dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Sable bakes one collider per block state, with no block entity at hand. A {@link SolidCell} gets its own by position,
 * put over the state's once Sable has uploaded that.
 */
@Mixin(value = RapierPhysicsPipeline.class, remap = false)
public abstract class RapierPhysicsPipelineMixin {

    /** Sable never frees a collider, so equal cells share one. */
    @Unique
    private static final Map<LongBuffer, RapierVoxelColliderData> modernarsenal$COLLIDERS = new HashMap<>();

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    protected abstract long getSceneHandle();

    @Shadow
    private static int packBlockState(VoxelNeighborhoodState state, int colliderID) {
        throw new AssertionError();
    }

    @Inject(method = "handleChunkSectionAddition", at = @At("TAIL"))
    private void modernarsenal$solidCells(LevelChunkSection section, int x, int y, int z, boolean upload, CallbackInfo ci) {
        if (!section.maybeHas(BlockState::hasBlockEntity)) return;
        for (int i = 0; i < 4096; i++) {
            int bx = i & 15, bz = i >> 4 & 15, by = i >> 8;
            if (section.getBlockState(bx, by, bz).hasBlockEntity()) {
                modernarsenal$solidCell(new BlockPos((x << 4) + bx, (y << 4) + by, (z << 4) + bz));
            }
        }
    }

    // Sable writes over its own x, y, z arguments: only their low bits are the same at both ends of the method
    @Inject(method = "handleBlockChange", at = @At("TAIL"))
    private void modernarsenal$solidCellChanged(SectionPos section, LevelChunkSection chunk, int x, int y, int z,
                                                BlockState oldState, BlockState newState, CallbackInfo ci) {
        BlockPos pos = section.origin().offset(x & 15, y & 15, z & 15);
        modernarsenal$solidCell(pos);
        for (Direction side : Direction.values()) modernarsenal$solidCell(pos.relative(side));
    }

    @Unique
    private void modernarsenal$solidCell(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.hasBlockEntity() || !(level.getBlockEntity(pos) instanceof SolidCell cell)) return;
        long[] voxels = cell.solidVoxels();
        if (voxels == null) return;
        Rapier3D.changeBlock(getSceneHandle(), pos.getX(), pos.getY(), pos.getZ(),
                packBlockState(VoxelNeighborhoodState.CORNER, modernarsenal$collider(voxels, state).handle() + 1));
    }

    /** A {@link SolidBody} has voxels of its own too, in a frame that turns with it. */
    @WrapOperation(method = "add(Ldev/ryanhcode/sable/api/sublevel/KinematicContraption;)V", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderBakery;getPhysicsDataForBlock(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/physics/impl/rapier/collider/RapierVoxelColliderData;"))
    private RapierVoxelColliderData modernarsenal$bodyCell(RapierVoxelColliderBakery bakery, BlockState state,
            Operation<RapierVoxelColliderData> original, @Local(argsOnly = true) KinematicContraption contraption, @Local BlockPos.MutableBlockPos cell) {
        return contraption instanceof SolidBody body ? modernarsenal$collider(body.voxels(cell), state) : original.call(bakery, state);
    }

    @Unique
    private static RapierVoxelColliderData modernarsenal$collider(long[] voxels, BlockState state) {
        return modernarsenal$COLLIDERS.computeIfAbsent(LongBuffer.wrap(voxels.clone()), k -> {
            RapierVoxelColliderData made = Rapier3D.createVoxelColliderEntry(PhysicsBlockPropertyHelper.getFriction(state),
                    PhysicsBlockPropertyHelper.getVolume(state), PhysicsBlockPropertyHelper.getRestitution(state), false,
                    (BlockSubLevelCollisionCallback) null);
            for (int[] b : CellVoxels.colliderBoxes(voxels)) {
                made.addBox(new Vector3d(b[0], b[1], b[2]).div(16), new Vector3d(b[3], b[4], b[5]).div(16));
            }
            return made;
        });
    }
}
