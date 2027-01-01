package dev.modernarsenal.registry;

import dev.modernarsenal.ModernArsenal;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Sections of the creative tab, in the order shown; each has its own animated banner strip. */
public enum TabSection {

    OPTICS, SENSORS, MACHINE_GUNS, ATGM, ARMOR, VEHICLE;

    /** Modules append their items here during init; the tab reads the lists when it is built. */
    public final List<Supplier<? extends ItemLike>> items = new ArrayList<>();

    public String titleKey() {
        return "itemGroup." + ModernArsenal.MOD_ID + ".section." + name().toLowerCase(Locale.ROOT);
    }

    /** GUI sprite of the banner, 162x18 per frame ({@code scripts/banners.py}). */
    public ResourceLocation banner() {
        return ResourceLocation.fromNamespaceAndPath(ModernArsenal.MOD_ID, "section/" + name().toLowerCase(Locale.ROOT));
    }
}
