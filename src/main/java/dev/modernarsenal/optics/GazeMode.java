package dev.modernarsenal.optics;

import net.minecraft.network.chat.Component;

/**
 * Where the gaze is held. LOCAL: on the hull, it turns with the vehicle. WORLD: in the world, the drives catch the
 * hull's turns at their own rates. STABILIZED: in the world, and the drives take out the hull's turns at once, their
 * rates go to laying only.
 */
public enum GazeMode {
    LOCAL, WORLD, STABILIZED;

    public static GazeMode of(int index) {
        return values()[Math.floorMod(index, values().length)];
    }

    public boolean world() {
        return this != LOCAL;
    }

    public Component label() {
        return Component.translatable("optics.modernarsenal.gaze_mode." + name().toLowerCase());
    }
}
