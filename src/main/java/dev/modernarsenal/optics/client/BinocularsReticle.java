package dev.modernarsenal.optics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

/**
 * A field-binocular reticle after the Soviet B-8: a horizontal angle scale of ±0-40 in steps of 0-05, a short
 * vertical one, a stadia scale for a 2.7 m target (a tank) from 200 to 1000 m, and a red readout of azimuth and
 * elevation in thousandths with the last lased range. One thousandth is a 6000th of a turn; the scales follow the
 * frame's field of view, so they stay true at every zoom.
 */
final class BinocularsReticle {

    private static final double THOUSANDTH = 2 * Math.PI / 6000;
    private static final int INK = 0xE0141414;
    private static final int LED = 0xFFFF3A2A;
    private static final double TARGET_HEIGHT = 2.7;
    private static final int[] STADIA_HUNDREDS = {2, 3, 4, 6, 8, 10};

    static void draw(GuiGraphics g, int w, int h, double fovDegrees) {
        Minecraft mc = Minecraft.getInstance();
        double vfov = Math.toRadians(fovDegrees);
        double px = h / 2.0 / Math.tan(vfov / 2) * THOUSANDTH;
        int cx = w / 2;
        int cy = h / 2;
        Font font = mc.font;

        hLine(g, cx + x(-40, px), cx + x(40, px), cy);
        for (int t = -40; t <= 40; t += 5) {
            if (t == 0) continue;
            int len = t % 10 == 0 ? 4 : 2;
            vLine(g, cx + x(t, px), cy - len, cy);
            if (t % 10 == 0) label(g, font, Integer.toString(Math.abs(t)), cx + x(t, px), cy - len - 9);
        }
        vLine(g, cx, cy - x(10, px), cy + x(20, px));
        for (int t = -10; t <= 20; t += 5) {
            if (t != 0) hLine(g, cx - (t % 10 == 0 ? 4 : 2), cx, cy + x(t, px));
        }

        int base = cy + x(25, px);
        int left = cx - x(38, px);
        int right = cx - x(8, px);
        hLine(g, left, right, base);
        for (int i = 0; i < STADIA_HUNDREDS.length; i++) {
            int hundreds = STADIA_HUNDREDS[i];
            int sx = left + (right - left) * i / (STADIA_HUNDREDS.length - 1);
            double mils = TARGET_HEIGHT * 1000 / (hundreds * 100) / (THOUSANDTH * 1000);
            vLine(g, sx, base - Math.max(1, (int) Math.round(mils * px)), base);
            label(g, font, Integer.toString(hundreds), sx, base + 3);
        }

        readout(g, font, mc.player, w, h);
    }

    private static void readout(GuiGraphics g, Font font, LocalPlayer player, int w, int h) {
        if (player == null) return;
        double azimuth = ((player.getYRot() + 180) % 360 + 360) % 360;
        MutableComponent text = Component.translatable("item.modernarsenal.binoculars.readout",
                thousandths(azimuth / 360 * 6000, false), thousandths(-player.getXRot() / 360.0 * 6000, true));
        long range = BinocularsRangeClient.lastEye();
        if (range >= 0) text.append("   ").append(Component.translatable("item.modernarsenal.binoculars.readout_range", range));
        g.drawCenteredString(font, text, w / 2, h - 34, LED);
    }

    /** 5230 as "52-30", the way thousandths are written. */
    private static String thousandths(double value, boolean signed) {
        long v = Math.round(value);
        String sign = signed ? (v < 0 ? "-" : "+") : "";
        v = Math.abs(v) % 6000;
        return String.format(Locale.ROOT, "%s%d-%02d", sign, v / 100, v % 100);
    }

    private static int x(double mils, double px) {
        return (int) Math.round(mils * px);
    }

    private static void hLine(GuiGraphics g, int x0, int x1, int y) {
        g.fill(Math.min(x0, x1), y, Math.max(x0, x1) + 1, y + 1, INK);
    }

    private static void vLine(GuiGraphics g, int x, int y0, int y1) {
        g.fill(x, Math.min(y0, y1), x + 1, Math.max(y0, y1) + 1, INK);
    }

    private static void label(GuiGraphics g, Font font, String text, int x, int y) {
        g.drawString(font, text, x - font.width(text) / 2, y, INK, false);
    }

    private BinocularsReticle() {}
}
