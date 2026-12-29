package dev.modernarsenal.optics.client;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.binoculars.BinocularsRangePacket;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;

/** The ranges of the last lase over the hotbar, as a table: what is measured from, and the metres in a column. */
public final class BinocularsRangeClient {

    private static final ResourceLocation LAYER = ModernArsenal.id("binoculars_range");
    private static final long SHOW_MS = 4000;
    private static final long FADE_MS = 1000;
    private static final int GAP = 12;

    private static List<Component[]> rows = List.of();
    private static long shownAt;
    private static long lastEye = -1;

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, BinocularsRangeClient::render));
    }

    public static void accept(BinocularsRangePacket packet) {
        List<Component[]> next = new ArrayList<>();
        next.add(row(Component.translatable("item.modernarsenal.binoculars.range_eye"), packet.eye()));
        for (BinocularsRangePacket.Gun g : packet.guns()) {
            next.add(row(Component.translatable("item.modernarsenal.binoculars.range_gun", g.channel(), g.gun()), g.metres()));
        }
        rows = next;
        lastEye = packet.eye();
        shownAt = System.currentTimeMillis();
    }

    /** The range of the last lase from the eye, or -1. */
    static long lastEye() {
        return lastEye;
    }

    private static Component[] row(Component label, long metres) {
        return new Component[]{label, Component.translatable("item.modernarsenal.binoculars.metres", metres)};
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long age = System.currentTimeMillis() - shownAt;
        if (rows.isEmpty() || age > SHOW_MS || mc.options.hideGui) return;
        int alpha = (int) (255 * Mth.clamp((SHOW_MS - age) / (float) FADE_MS, 0, 1));
        if (alpha < 8) return;
        Font font = mc.font;
        int labelW = 0;
        int valueW = 0;
        for (Component[] r : rows) {
            labelW = Math.max(labelW, font.width(r[0]));
            valueW = Math.max(valueW, font.width(r[1]));
        }
        int left = (graphics.guiWidth() - labelW - GAP - valueW) / 2;
        int y = graphics.guiHeight() - 62 - rows.size() * (font.lineHeight + 1);
        int color = alpha << 24 | 0x55FF55;
        for (Component[] r : rows) {
            graphics.drawString(font, r[0], left, y, color);
            graphics.drawString(font, r[1], left + labelW + GAP + valueW - font.width(r[1]), y, color);
            y += font.lineHeight + 1;
        }
    }

    private BinocularsRangeClient() {}
}
