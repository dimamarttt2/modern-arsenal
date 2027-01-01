package dev.modernarsenal.mixin;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;

/** The saved hotbars are no display items of their tab: FancyTabSections 6.0 refills every tab opened with those and leaves this one empty. */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeHotbarMixin {

    @Shadow private static CreativeModeTab selectedTab;

    @Inject(method = "refreshCurrentTabContents", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$keepHotbars(Collection<ItemStack> items, CallbackInfo ci) {
        if (selectedTab.getType() == CreativeModeTab.Type.HOTBAR) ci.cancel();
    }
}
