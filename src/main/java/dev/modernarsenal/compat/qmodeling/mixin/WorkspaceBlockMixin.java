package dev.modernarsenal.compat.qmodeling.mixin;

import dev.modernarsenal.compat.qmodeling.MountBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwxon.qmodeling.block.WorkspaceBlock;

/** A workspace breaks only with its key; a mount with anything, its item keeps the model. */
@Mixin(WorkspaceBlock.class)
public abstract class WorkspaceBlockMixin {

    @Inject(method = "blocksSurvivalBreaking", at = @At("HEAD"), cancellable = true)
    private static void modernarsenal$breakMount(BlockState state, Player player, CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof MountBlock) cir.setReturnValue(false);
    }
}
