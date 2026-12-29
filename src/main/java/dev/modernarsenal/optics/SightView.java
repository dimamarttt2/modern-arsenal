package dev.modernarsenal.optics;

import net.minecraft.network.chat.Component;

/**
 * How the gunner's sight shows the shot. IMPACT: the view looks where the shell comes down, the reticle centre is
 * always the impact point. FIXED: the view and the reticle stay on the module's axis. RISING: the view stays on the
 * axis and the reticle moves onto the impact point (the T-72's TPD-K1 and its kind).
 */
public enum SightView {
    IMPACT, FIXED, RISING;

    public static SightView of(int index) {
        return values()[Math.floorMod(index, values().length)];
    }

    public Component label() {
        return Component.translatable("optics.modernarsenal.sight_view." + name().toLowerCase());
    }
}
