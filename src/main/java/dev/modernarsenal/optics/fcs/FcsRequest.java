package dev.modernarsenal.optics.fcs;

import net.minecraft.world.phys.Vec3;

/**
 * One {@code fcs} call from a script: the function, the key its answer is kept under (the function and its device
 * names, so the latest arguments replace the earlier ones), and its arguments ({@code String}, {@code Vec3},
 * {@code Double}).
 */
record FcsRequest(String fn, String key, Object[] args) {

    String text(int i) {
        return (String) args[i];
    }

    Vec3 vec(int i) {
        return (Vec3) args[i];
    }

    double number(int i, double fallback) {
        return i < args.length && args[i] instanceof Double d ? d : fallback;
    }
}
