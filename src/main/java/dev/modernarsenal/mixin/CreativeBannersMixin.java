package dev.modernarsenal.mixin;

import dev.modernarsenal.client.TabBanners;
import dev.modernarsenal.registry.MARegistries;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeBannersMixin {

    @Inject(method = "render", at = @At("TAIL"))
    private void modernarsenal$banners(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (CreativeTabAccessor.modernarsenal$selectedTab() != MARegistries.MAIN_TAB.get()) return;
        CreativeModeInventoryScreen screen = (CreativeModeInventoryScreen) (Object) this;
        TabBanners.render(graphics, screen.getGuiLeft(), screen.getGuiTop(), mouseX, mouseY);
    }
}
