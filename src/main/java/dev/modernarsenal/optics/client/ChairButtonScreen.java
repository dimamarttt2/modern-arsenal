package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.ButtonBindings;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBinding;
import com.verr1.synaxis.foundation.input.ControlChairBindingsProfile.DigitalBindingType;
import com.verr1.synaxis.foundation.input.ControlChairBindingsStore;
import com.verr1.synaxis.foundation.input.ControlChairButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * The choice of a control chair button: all of them with the keys the player's chair has on them, the ones the
 * channel already uses marked. A key pressed here picks the button it stands on.
 */
public final class ChairButtonScreen extends Screen {

    private static final int COLUMNS = 4, CELL_W = 92, CELL_H = 22, PAD = 8, HEAD = 34, FOOT = 40;
    private static final int TEXT = 0xE0E0E0, DIM = 0x808080, ACCENT = 0xFFD060;

    private final Screen parent;
    private final int current;
    /** What else of the channel a button is on, by the button's number. */
    private final Map<Integer, List<String>> used;
    private final IntConsumer choose;
    private Component notice;

    public ChairButtonScreen(Screen parent, Component title, int current, Map<Integer, List<String>> used, IntConsumer choose) {
        super(title);
        this.parent = parent;
        this.current = current;
        this.used = used;
        this.choose = choose;
    }

    /** The keys of a button in the player's chair, empty when it has none. */
    public static String keys(int button) {
        if (button < 0) return "";
        ButtonBindings b = ControlChairBindingsStore.current().buttonBindings(ControlChairButton.values()[button]);
        String first = name(b.primary()), second = name(b.secondary());
        return first.isEmpty() ? second : second.isEmpty() ? first : first + " / " + second;
    }

    private static String name(DigitalBinding binding) {
        return switch (binding.type()) {
            case NONE -> "";
            case KEYBOARD_KEY -> modifiers(binding.modifiers())
                    + InputConstants.Type.KEYSYM.getOrCreate(binding.code()).getDisplayName().getString();
            case MOUSE_BUTTON -> InputConstants.Type.MOUSE.getOrCreate(binding.code()).getDisplayName().getString();
            case MOUSE_WHEEL -> Component.translatable(binding.code() > 0
                    ? "gui.synaxis.control_chair.bindings.binding.wheel_up"
                    : "gui.synaxis.control_chair.bindings.binding.wheel_down").getString();
            case GAMEPAD_BUTTON -> Component.translatable("optics.modernarsenal.buttons.gamepad", binding.code()).getString();
        };
    }

    private static String modifiers(int mask) {
        return ((mask & GLFW.GLFW_MOD_CONTROL) != 0 ? "Ctrl+" : "") + ((mask & GLFW.GLFW_MOD_SHIFT) != 0 ? "Shift+" : "")
                + ((mask & GLFW.GLFW_MOD_ALT) != 0 ? "Alt+" : "");
    }

    private int rows() {
        return (ControlChairButton.values().length + COLUMNS - 1) / COLUMNS;
    }

    private int cellHeight() {
        return Math.min(CELL_H, (height - HEAD - FOOT - 8) / rows());
    }

    private int panelWidth() {
        return COLUMNS * CELL_W + 2 * PAD;
    }

    private int panelHeight() {
        return HEAD + rows() * cellHeight() + FOOT;
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    private int top() {
        return (height - panelHeight()) / 2;
    }

    @Override
    protected void init() {
        int y = top() + panelHeight() - 22, right = left() + panelWidth() - PAD;
        addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.ui.no_button"), b -> pick(-1))
                .bounds(right - 164, y, 80, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(right - 80, y, 80, 18).build());
    }

    private int buttonAt(double x, double y) {
        int column = (int) Math.floor((x - left() - PAD) / CELL_W), row = (int) Math.floor((y - top() - HEAD) / cellHeight());
        int at = row * COLUMNS + column;
        return column >= 0 && column < COLUMNS && row >= 0 && at < ControlChairButton.values().length ? at : -1;
    }

    private void pick(int button) {
        if (button != current) choose.accept(button);
        onClose();
    }

    /** Picks the button that carries what was just pressed. */
    private void pressed(DigitalBindingType type, int code) {
        for (ControlChairButton button : ControlChairButton.values()) {
            ButtonBindings b = ControlChairBindingsStore.current().buttonBindings(button);
            for (DigitalBinding d : new DigitalBinding[]{b.primary(), b.secondary()}) {
                if (d.type() == type && d.code() == code) {
                    pick(button.ordinal());
                    return;
                }
            }
        }
        notice = Component.translatable("optics.modernarsenal.buttons.unbound");
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) {
            pressed(DigitalBindingType.MOUSE_BUTTON, button);
            return true;
        }
        int at = buttonAt(x, y);
        if (at >= 0) {
            pick(at);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        pressed(DigitalBindingType.KEYBOARD_KEY, key);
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
        g.drawString(font, fit((notice != null ? notice : Component.translatable("optics.modernarsenal.buttons.press")).getString(),
                panelWidth() - 2 * PAD), left() + PAD, top() + 20, notice != null ? 0xFF8060 : DIM);
        int over = buttonAt(mouseX, mouseY), tall = cellHeight();
        for (int i = 0; i < ControlChairButton.values().length; i++) {
            int x = left() + PAD + i % COLUMNS * CELL_W, y = top() + HEAD + i / COLUMNS * tall;
            boolean taken = used.containsKey(i);
            String keys = keys(i);
            g.fill(x, y, x + CELL_W - 2, y + tall - 2, i == current ? 0xC0355A3A : i == over ? 0xA0484848 : 0x80101010);
            if (taken) g.fill(x, y, x + 2, y + tall - 2, 0xFFFF9040);
            g.drawString(font, "b" + i, x + 5, y + (tall - 10) / 2 + 1, keys.isEmpty() ? DIM : ACCENT);
            g.drawString(font, fit(keys.isEmpty() ? "—" : keys, CELL_W - 32), x + 27, y + (tall - 10) / 2 + 1, keys.isEmpty() ? DIM : TEXT);
        }
        if (over >= 0 && used.containsKey(over)) {
            g.renderTooltip(font, font.split(Component.translatable("optics.modernarsenal.buttons.used",
                    String.join(", ", used.get(over))), 200), mouseX, mouseY);
        }
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }
}
