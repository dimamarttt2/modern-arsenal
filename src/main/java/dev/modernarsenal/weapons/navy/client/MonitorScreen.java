package dev.modernarsenal.weapons.navy.client;

import org.lwjgl.glfw.GLFW;
import dev.modernarsenal.weapons.navy.MonitorAsk;
import dev.modernarsenal.weapons.navy.MonitorView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A monitor in a window: the same picture and keys, with a word on what each does. */
final class MonitorScreen extends Screen {

    private static final int EDGE = 0xFF35685A, MOST_HIGH = 300, PANE = 170, HINT = 180, AGAIN = 4;

    private final Console console;
    private int wide, high, left, top;
    private int firing = -1;
    private boolean dragged;

    /** Of the same land as the glass: the window only lays the picture out anew. */
    MonitorScreen(Console glass) {
        super(Component.translatable("block.modernarsenal.monitor"));
        console = new Console(glass.ground);
        console.view(glass.view());
    }

    void update(MonitorView view) {
        if (view.pos().equals(console.view().pos())) console.view(view);
    }

    @Override
    protected void init() {
        high = Math.min(height - 16, MOST_HIGH);
        wide = Math.min(width - 16, high + PANE);
        left = (width - wide) / 2;
        top = (height - high) / 2;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left - 1, top - 1, left + wide + 1, top + high + 1, EDGE);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        // in one batch: unmanaged, every square of a warm silhouette is a draw call of its own
        g.drawManaged(() -> console.draw(g, wide, high, mouseX - left, mouseY - top, true));
        g.pose().popPose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Console.Touch touch = console.at(mouseX - left, mouseY - top);
        if (touch != null) {
            g.renderTooltip(font, font.split(touch.act() == MonitorAsk.Act.ROUND || touch.act() == MonitorAsk.Act.MARK ? console.tell(touch) : Component.translatable("screen.modernarsenal.monitor.hint." + touch.hint()), HINT), mouseX, mouseY);
        }
    }

    @Override
    public void removed() {
        console.picture.close();
        super.removed();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            dragged = false;
            return true;
        }
        Console.Touch touch = console.at(mouseX - left, mouseY - top);
        if (touch != null && console.turn(touch)) {
            Monitors.click();
            return true;
        }
        if (touch == null || touch.act() == null) return super.mouseClicked(mouseX, mouseY, button);
        console.send(touch);
        firing = touch.act() == MonitorAsk.Act.FIRE ? 0 : -1;
        Monitors.click();
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        firing = -1;
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && !dragged) console.centre();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_MIDDLE) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        dragged = true;
        console.pan(dragX, dragY);
        return true;
    }

    /** The trigger stays pulled while its key is held; a monitor that is silent is gone or out of reach. */
    @Override
    public void tick() {
        if (!Monitors.heard(console.view().pos())) {
            onClose();
            minecraft.player.displayClientMessage(Component.translatable("item.modernarsenal.tablet.lost"), true);
            return;
        }
        if (firing >= 0 && ++firing % AGAIN == 0) console.send(new Console.Touch(MonitorAsk.Act.FIRE, 0, "fire"));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) console.send(new Console.Touch(MonitorAsk.Act.ZOOM, scrollY > 0 ? -1 : 1, "fit"));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        int number = key - (key >= GLFW.GLFW_KEY_KP_1 ? GLFW.GLFW_KEY_KP_0 : GLFW.GLFW_KEY_0);
        if (number >= 1 && number <= 9 && (key <= GLFW.GLFW_KEY_9 || key >= GLFW.GLFW_KEY_KP_1) && console.load(number)) {
            Monitors.click();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
