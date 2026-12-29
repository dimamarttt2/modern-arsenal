package dev.modernarsenal.compat.qmodeling.mixin;

import dev.modernarsenal.compat.qmodeling.MountFolders;
import dev.modernarsenal.compat.qmodeling.client.AxisButton;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwxon.qmodeling.block.entity.WorkspacePartData;
import qwxon.qmodeling.client.screen.WorkspaceScreen;
import qwxon.qmodeling.menu.WorkspaceMenu;

/** A mount's editor: the delete button is off for its own folders, and two buttons put its axes. */
@Mixin(value = WorkspaceScreen.class, remap = false)
public abstract class WorkspaceScreenMixin extends AbstractContainerScreen<WorkspaceMenu> {

    private WorkspaceScreenMixin(WorkspaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Shadow
    private WorkspacePartData getPrimarySelectedPart() {
        throw new AssertionError();
    }

    @Inject(method = "resolveFolderForDelete", at = @At("RETURN"), cancellable = true)
    private void modernarsenal$keep(CallbackInfoReturnable<String> cir) {
        if (MountFolders.fixed(cir.getReturnValue())) cir.setReturnValue("");
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void modernarsenal$axes(CallbackInfo ci) {
        AxisButton.of(menu.getWorkspacePos(), width, () -> getPrimarySelectedPart() != null).forEach(this::addRenderableWidget);
    }
}
