package dev.modernarsenal.optics;

import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;

/** What a channel saw a piece of a monitor's map with, told as a key: its sight and thermal palette. */
public final class SightKeys {

    public static String of(OpticsModuleBlockEntity m, boolean thermal) {
        SightReticle reticle = m.reticle(thermal);
        String link = !reticle.linked() ? "" : reticle.file() != null ? reticle.file() : m.customSight(thermal);
        return reticle.name() + ";" + (thermal ? m.thermalPalette().ordinal() : 0) + ";" + link;
    }

    public static ThermalPalette palette(String key) {
        String[] parts = key.split(";", 3);
        return parts.length < 3 ? ThermalPalette.WHITE_HOT : ThermalPalette.of(Integer.parseInt(parts[1]));
    }

    private SightKeys() {}
}
