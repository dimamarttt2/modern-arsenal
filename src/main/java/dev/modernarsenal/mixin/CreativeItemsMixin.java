package dev.modernarsenal.mixin;

import dev.modernarsenal.client.TabBanners;
import dev.modernarsenal.registry.MARegistries;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
public abstract class CreativeItemsMixin {

    @Shadow @Final public NonNullList<ItemStack> items;

    @Shadow protected abstract int getRowIndexForScroll(float scrollOffs);

    @Inject(method = "scrollTo", at = @At("HEAD"))
    private void modernarsenal$sections(float scrollOffs, CallbackInfo ci) {
        if (CreativeTabAccessor.modernarsenal$selectedTab() != MARegistries.MAIN_TAB.get()) return;
        TabBanners.layout(items);
        TabBanners.scrolled(getRowIndexForScroll(scrollOffs));
    }
}
