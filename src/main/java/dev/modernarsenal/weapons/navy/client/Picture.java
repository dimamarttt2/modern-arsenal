package dev.modernarsenal.weapons.navy.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/** A station's round display, drawn the same in its window and on a monitor. */
abstract class Picture {

    /** One contact in words. */
    record Line(Component text, int colour) {}

    protected final Scope.Glide glide = new Scope.Glide();

    abstract Component title();

    abstract List<Line> lines();

    abstract int back();

    abstract int text();

    abstract void draw(GuiGraphics g, int cx, int cy, int r);

    protected void number(GuiGraphics g, int id, int x, int y, int colour) {
        Font font = Minecraft.getInstance().font;
        String text = String.valueOf(id);
        int half = font.width(text) / 2;
        g.fill(x - half - 1, y - 5, x + half + 2, y + 5, back());
        g.drawString(font, text, x - half, y - 4, colour, false);
    }
}
