package dev.modernarsenal.mixin.sable;

import dev.modernarsenal.offset.OffsetBlock;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sable gives mass and joins into a body only blocks with a collision shape, and a massless split-off part breaks
 * into items. It asks by block state alone, where offset parts have none, so they are counted as solid here instead.
 */
@Mixin(value = VoxelNeighborhoodState.class, remap = false)
public abstract class VoxelNeighborhoodStateMixin {

    @Inject(method = "isSolid", at = @At("HEAD"), cancellable = true)
    private static void modernarsenal$offsetPartsAreSolid(BlockGetter level, BlockPos pos, BlockState state,
                                                          CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof OffsetBlock) cir.setReturnValue(true);
    }
}
