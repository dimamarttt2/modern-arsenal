package dev.modernarsenal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.modernarsenal.registry.TabSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;

/** Lays our creative tab out in sections, each starting with a row left empty for its banner. */
public final class TabBanners {

    private static final int COLUMNS = 9, VISIBLE_ROWS = 5, CELL = 18, WIDTH = COLUMNS * CELL;

    private static final int[] ROWS = new int[TabSection.values().length];
    private static int firstRow;

    public static void layout(List<ItemStack> menu) {
        menu.clear();
        for (TabSection section : TabSection.values()) {
            ROWS[section.ordinal()] = -1;
            if (section.items.isEmpty()) continue;
            ROWS[section.ordinal()] = menu.size() / COLUMNS;
            for (int i = 0; i < COLUMNS; i++) menu.add(ItemStack.EMPTY);
            section.items.forEach(item -> menu.add(new ItemStack(item.get())));
            while (menu.size() % COLUMNS != 0) menu.add(ItemStack.EMPTY);
        }
    }

    public static void scrolled(int row) {
        firstRow = row;
    }

    /** {@code left}, {@code top}: the screen's corner. A section's name shows when its banner is hovered. */
    public static void render(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        TabSection hovered = null;
        RenderSystem.enableDepthTest();
        for (TabSection section : TabSection.values()) {
            int row = ROWS[section.ordinal()] - firstRow;
            if (ROWS[section.ordinal()] < 0 || row < 0 || row >= VISIBLE_ROWS) continue;
            int x = left + 8, y = top + 17 + row * CELL;
            graphics.blitSprite(section.banner(), x, y, WIDTH, CELL);
            if (mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + CELL) hovered = section;
        }
        if (hovered != null) {
            graphics.renderTooltip(Minecraft.getInstance().font, Component.translatable(hovered.titleKey()), mouseX, mouseY);
        }
    }

    static {
        Arrays.fill(ROWS, -1);
    }

    private TabBanners() {}
}
