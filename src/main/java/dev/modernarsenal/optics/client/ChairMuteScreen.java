package dev.modernarsenal.optics.client;

import com.verr1.synaxis.foundation.input.ControlChairAxis;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.ButtonBindings;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBindingType;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DirectionBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsStore;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import dev.modernarsenal.optics.bus.ChairMask;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What an optics module takes from its operator's control chair and controllers: every axis and button with the keys
 * the player's chair has on it, and the controllers whole. Any number of them; a key pressed here switches what it
 * stands on. Closing the window keeps the choice.
 */
public final class ChairMuteScreen extends Screen {

    private static final int COLUMNS = 4, CELL_W = 92, CELL_H = 20, PAD = 8, HEAD = 34, FOOT = 30, GAP = 4;
    private static final int TEXT = 0xE0E0E0, DIM = 0x808080, ACCENT = 0xFFD060;

    /** @param row its row; @param span how many columns it takes */
    private record Cell(String name, Component label, String keys, int row, int column, int span) {}

    private final Screen parent;
    private final String before;
    private final Set<String> muted;
    private final Consumer<String> choose;
    private final List<Cell> cells = new ArrayList<>();
    private int rows;
    private Component notice;

    public ChairMuteScreen(Screen parent, Component title, String current, Consumer<String> choose) {
        super(title);
        this.parent = parent;
        this.muted = new HashSet<>(ChairMask.parse(current));
        this.before = ChairMask.format(muted);
        this.choose = choose;
    }

    /** The choice in a few words, for the row of the settings. */
    public static Component summary(String text) {
        Set<String> names = ChairMask.parse(text);
        List<String> parts = new ArrayList<>();
        String chair = ChairMask.formatChair(names);
        if (chair.equals(ChairMask.ALL)) parts.add(Component.translatable("optics.modernarsenal.mute.whole_chair").getString());
        else if (!chair.isEmpty()) parts.add(chair);
        for (String controller : new String[]{ChairMask.LINKED, ChairMask.TWEAKED}) {
            if (names.contains(controller)) parts.add(Component.translatable("optics.modernarsenal.mute." + controller).getString());
        }
        return parts.isEmpty() ? Component.translatable("optics.modernarsenal.mute.nothing") : Component.literal(String.join(", ", parts));
    }

    private static String keys(ControlChairAxis axis) {
        ControlChairBindingsProfile profile = ControlChairBindingsStore.current();
        String first = keys(profile.axisBindings(axis).positive()), second = keys(profile.axisBindings(axis).negative());
        return first.isEmpty() || first.equals(second) ? second : second.isEmpty() ? first : first + " / " + second;
    }

    private static String keys(DirectionBinding way) {
        String digital = ChairButtonScreen.name(way.buttonBinding());
        if (!digital.isEmpty() || !way.analogBinding().isBound()) return digital;
        return way.analogBinding().type().name().startsWith("MOUSE") ? Component.translatable("optics.modernarsenal.mute.mouse").getString()
                : Component.translatable("optics.modernarsenal.buttons.gamepad", way.analogBinding().code()).getString();
    }

    private int cellHeight() {
        return Math.min(CELL_H, (height - HEAD - FOOT - 2 * GAP - 8) / rows);
    }

    private int panelWidth() {
        return COLUMNS * CELL_W + 2 * PAD;
    }

    private int panelHeight() {
        return HEAD + rows * cellHeight() + 2 * GAP + FOOT;
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    private int top() {
        return (height - panelHeight()) / 2;
    }

    /** The axes, the buttons and the controllers stand a little apart. */
    private int y(Cell cell) {
        return top() + HEAD + cell.row * cellHeight() + (cell.row == 0 ? 0 : cell.row == rows - 1 ? 2 * GAP : GAP);
    }

    private int x(Cell cell) {
        return left() + PAD + cell.column * CELL_W;
    }

    @Override
    protected void init() {
        cells.clear();
        ControlChairAxis[] axes = ControlChairAxis.values();
        for (int i = 0; i < ChairMask.AXES.size(); i++) {
            String name = ChairMask.AXES.get(i);
            cells.add(new Cell(name, Component.literal(name), keys(axes[i]), 0, i, 1));
        }
        int buttons = ControlChairButton.values().length;
        for (int i = 0; i < buttons; i++) {
            cells.add(new Cell("b" + i, Component.literal("b" + i), ChairButtonScreen.keys(i), 1 + i / COLUMNS, i % COLUMNS, 1));
        }
        rows = 2 + (buttons + COLUMNS - 1) / COLUMNS;
        cells.add(new Cell(ChairMask.LINKED, Component.translatable("optics.modernarsenal.mute.linked"), null, rows - 1, 0, 2));
        if (ModList.get().isLoaded("create_tweaked_controllers")) {
            cells.add(new Cell(ChairMask.TWEAKED, Component.translatable("optics.modernarsenal.mute.tweaked"), null, rows - 1, 2, 2));
        }
        int y = top() + panelHeight() - 22, right = left() + panelWidth() - PAD;
        addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.mute.all"), b -> cells.forEach(c -> muted.add(c.name)))
                .bounds(right - 248, y, 80, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.mute.nothing"), b -> muted.clear())
                .bounds(right - 164, y, 80, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(right - 80, y, 80, 18).build());
    }

    private Cell cellAt(double mouseX, double mouseY) {
        for (Cell c : cells) {
            if (mouseX >= x(c) && mouseX < x(c) + c.span * CELL_W - 2 && mouseY >= y(c) && mouseY < y(c) + cellHeight() - 2) return c;
        }
        return null;
    }

    private void toggle(String name) {
        if (!muted.remove(name)) muted.add(name);
        notice = null;
    }

    /** Switches everything of the chair that stands on what was just pressed: the chair mutes a key wherever it is. */
    private void pressed(DigitalBindingType type, int code) {
        ControlChairBindingsProfile profile = ControlChairBindingsStore.current();
        List<String> on = new ArrayList<>();
        for (int i = 0; i < ChairMask.AXES.size(); i++) {
            var axis = profile.axisBindings(ControlChairAxis.values()[i]);
            if (is(axis.positive().buttonBinding(), type, code) || is(axis.negative().buttonBinding(), type, code)) on.add(ChairMask.AXES.get(i));
        }
        for (ControlChairButton button : ControlChairButton.values()) {
            ButtonBindings b = profile.buttonBindings(button);
            if (is(b.primary(), type, code) || is(b.secondary(), type, code)) on.add("b" + button.ordinal());
        }
        if (on.isEmpty()) {
            notice = Component.translatable("optics.modernarsenal.buttons.unbound");
            return;
        }
        notice = null;
        if (muted.containsAll(on)) on.forEach(muted::remove);
        else muted.addAll(on);
    }

    private static boolean is(DigitalBinding binding, DigitalBindingType type, int code) {
        return binding.type() == type && binding.code() == code;
    }

    @Override
    public void onClose() {
        String now = ChairMask.format(muted);
        if (!now.equals(before)) choose.accept(now);
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            pressed(DigitalBindingType.MOUSE_BUTTON, button);
            return true;
        }
        Cell at = cellAt(mouseX, mouseY);
        if (at == null) return super.mouseClicked(mouseX, mouseY, button);
        toggle(at.name);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        else pressed(DigitalBindingType.KEYBOARD_KEY, key);
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), right = x + panelWidth(), bottom = y + panelHeight();
        g.fill(x - 1, y - 1, right + 1, bottom + 1, 0xFF050505);
        g.fill(x, y, right, bottom, 0xF0202224);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, title, left() + PAD, top() + 7, ACCENT);
        g.drawString(font, fit((notice != null ? notice : Component.translatable("optics.modernarsenal.mute.hint")).getString(),
                panelWidth() - 2 * PAD), left() + PAD, top() + 20, notice != null ? 0xFF8060 : DIM);
        Cell over = cellAt(mouseX, mouseY);
        int tall = cellHeight();
        for (Cell c : cells) {
            int x = x(c), y = y(c), w = c.span * CELL_W - 2, line = y + (tall - 10) / 2 + 1;
            boolean on = muted.contains(c.name);
            g.fill(x, y, x + w, y + tall - 2, on ? c == over ? 0xE0A04438 : 0xC0803028 : c == over ? 0xA0484848 : 0x80101010);
            if (c.keys == null) {
                g.drawString(font, fit(c.label.getString(), w - 10), x + 5, line, on ? 0xFFFFFF : TEXT);
                continue;
            }
            g.drawString(font, c.label, x + 5, line, c.keys.isEmpty() ? DIM : ACCENT);
            g.drawString(font, fit(c.keys.isEmpty() ? "—" : c.keys, CELL_W - 32), x + 27, line, c.keys.isEmpty() ? DIM : TEXT);
        }
        if (over != null && over.row == 0) {
            g.renderTooltip(font, Component.translatable("optics.modernarsenal.mute.axis." + over.name), mouseX, mouseY);
        }
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }
}
