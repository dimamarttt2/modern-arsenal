package dev.modernarsenal.weapons.navy.client;

import com.mojang.math.Axis;
import dev.modernarsenal.MAConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

/** What the round displays draw with; azimuths are degrees right of straight up. */
final class Scope {

    /** The server speaks four times a second: shown azimuths glide to what it said. */
    static final class Glide {

        private static final double PER_SECOND = 9;
        private final Map<Integer, Float> shown = new HashMap<>();
        private long last = System.nanoTime();
        private float step, range;

        void frame() {
            long now = System.nanoTime();
            step = (float) (1 - Math.exp(-PER_SECOND * (now - last) / 1e9));
            last = now;
        }

        float to(int key, float azimuth) {
            return shown.merge(key, azimuth, (was, to) -> was + Mth.wrapDegrees(to - was) * step);
        }

        /** The scale on its way to another one, as fast for each doubling. */
        float range(float to) {
            double left = range == 0 ? 0 : Math.log(to / range);
            range = Math.abs(left) < 0.004 ? to : (float) (range * Math.exp(left * step));
            return range;
        }

        boolean zooms(float to) {
            return range != to;
        }
    }

    static int x(int cx, float azimuth, double distance) {
        return (int) Math.round(cx + Math.sin(Math.toRadians(azimuth)) * distance);
    }

    static int y(int cy, float azimuth, double distance) {
        return (int) Math.round(cy - Math.cos(Math.toRadians(azimuth)) * distance);
    }

    /** From {@code from} to {@code to} pixels off the centre. */
    static void line(GuiGraphics g, int cx, int cy, float azimuth, float from, float to, int colour) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(azimuth));
        g.fill(0, -Math.round(to), 1, -Math.round(from), colour);
        g.pose().popPose();
    }

    static void ring(GuiGraphics g, int cx, int cy, float r, int colour) {
        int steps = Math.max(24, (int) (r * 4));
        for (int i = 0; i < steps; i++) {
            float a = 360f * i / steps;
            int x = x(cx, a, r), y = y(cy, a, r);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    static int fade(int colour, float alpha) {
        return colour & 0xFFFFFF | Math.clamp((int) (alpha * 255), 8, 255) << 24;
    }

    /** An azimuth in words: how far to the right or left of the bow. */
    static Component side(float azimuth) {
        int degrees = Math.round(azimuth);
        String key = "screen.modernarsenal.scope.";
        if (Math.abs(degrees) <= 2) return Component.translatable(key + "ahead");
        if (Math.abs(degrees) >= 178) return Component.translatable(key + "astern");
        return Component.translatable(key + (degrees > 0 ? "right" : "left"), Math.abs(degrees));
    }

    /** How full the energy store is, ending at {@code right}; nothing where stations need no energy. */
    static void charge(GuiGraphics g, Font font, int right, int y, float charge) {
        if (!MAConfig.POWER_ENABLED.get()) return;
        String text = "⚡ " + Math.round(charge * 100) + "%";
        g.drawString(font, text, right - font.width(text), y, charge < 0.2f ? 0xFFFFB040 : 0xFF6FA58A, false);
    }

    private Scope() {}
}
