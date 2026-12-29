package dev.modernarsenal.compat.qmodeling.mixin;

import dev.modernarsenal.compat.qmodeling.MountBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwxon.qmodeling.menu.WorkspaceMenu;

/** The editor closes itself on any block but qModeling's own four. */
@Mixin(value = WorkspaceMenu.class, remap = false)
public abstract class WorkspaceMenuMixin {

    @Shadow
    @Final
    private BlockPos workspacePos;

    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$mount(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (player.level().getBlockState(workspacePos).getBlock() instanceof MountBlock) {
            cir.setReturnValue(player.distanceToSqr(workspacePos.getCenter()) <= 256);
        }
    }
}
