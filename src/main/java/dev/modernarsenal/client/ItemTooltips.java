package dev.modernarsenal.client;

import com.simibubi.create.foundation.item.ItemDescription;
import com.simibubi.create.foundation.item.TooltipModifier;
import dev.modernarsenal.ModernArsenal;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Create's Shift descriptions for the mod's items: those whose {@code <item>.tooltip.summary} is in the language file. */
public final class ItemTooltips {

    public static void init(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent e) -> BuiltInRegistries.ITEM.stream()
                .filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(ModernArsenal.MOD_ID))
                .forEach(item -> TooltipModifier.REGISTRY.register(item, new ItemDescription.Modifier(item, FontHelper.Palette.STANDARD_CREATE))));
    }

    private ItemTooltips() {}
}
