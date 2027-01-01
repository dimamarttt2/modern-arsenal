package dev.modernarsenal.optics;

import net.minecraft.network.chat.Component;

/** How the thermal imager colours heat. GREEN is the look of 1st/2nd generation imagers: a green phosphor screen with scan lines; RED the "red monochrome" of hunting imagers, dark but for the hottest. */
public enum ThermalPalette {
    WHITE_HOT, IRONBOW, GREEN, RED;

    public static ThermalPalette byName(String name) {
        for (ThermalPalette p : values()) if (p.name().equals(name)) return p;
        return WHITE_HOT;
    }

    public static ThermalPalette of(int index) {
        return values()[Math.floorMod(index, values().length)];
    }

    public ThermalPalette next() {
        return of(ordinal() + 1);
    }

    public Component label() {
        return Component.translatable("optics.modernarsenal.thermal." + name().toLowerCase());
    }
}
