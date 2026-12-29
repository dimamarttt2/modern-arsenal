package dev.modernarsenal.mixin.synaxis;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.ui.OptionSet;
import com.verr1.synaxis.foundation.ui.UiFieldElement;
import com.verr1.synaxis.foundation.ui.ldlib.LdLibStateBindings;
import com.verr1.synaxis.foundation.ui.ldlib.UiSubscriptionBag;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The optics module's lists (sights, palettes) open tall enough to show every entry without scrolling. */
@Mixin(value = LdLibStateBindings.class, remap = false)
public abstract class LdLibStateBindingsMixin {

    private static final int ROWS = 16;
    private static final float ROW_HEIGHT = 14;

    @Inject(method = "bindOption", at = @At("HEAD"))
    private static <T> void modernarsenal$tallList(UiSubscriptionBag bag, Selector<T> selector, NetworkBlockEntityAccess access,
                                                   Player player, UiFieldElement field, OptionSet<T> options, CallbackInfo ci) {
        if (access instanceof OpticsModuleBlockEntity) {
            selector.selectorStyle(s -> s.maxItemCount(ROWS).scrollerViewHeight(ROWS * ROW_HEIGHT));
        }
    }
}
