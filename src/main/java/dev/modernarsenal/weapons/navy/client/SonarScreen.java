package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.SonarAsk;
import dev.modernarsenal.weapons.navy.SonarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The sonar's display, bow up: a line towards everything heard, a dot where the last ping found it, and in words what that means. */
public final class SonarScreen extends Screen {

    private static final String KEY = "screen.modernarsenal.sonar.";
    private static final int BACK = SonarPicture.BACK, EDGE = SonarPicture.EDGE, DIM = SonarPicture.DIM, TEXT = SonarPicture.TEXT, WARN = SonarPicture.WARN;
    private static final int LIST = 176, AUTO = 60, PAD = 8, ROW = 22, HINT = 40;

    private final SonarPicture picture = new SonarPicture();
    private SonarView view;
    private Button ping, auto;
    private int ticks;

    private SonarScreen(SonarView view) {
        super(Component.translatable("block.modernarsenal.sonar"));
        update(view);
    }

    public static void show(SonarView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SonarScreen screen && screen.view.pos().equals(view.pos())) screen.update(view);
        else if (view.open()) mc.setScreen(new SonarScreen(view));
    }

    private void update(SonarView now) {
        view = now;
        picture.view(now);
    }

    private int radius() {
        return Math.max(40, Math.min((width - LIST - 5 * PAD) / 2, (height - 4 * PAD) / 2 - 6));
    }

    private int left() {
        return (width - 2 * radius() - LIST - 3 * PAD) / 2;
    }

    private int top() {
        return height / 2 - radius() - PAD - 6;
    }

    private int listX() {
        return left() + 2 * radius() + 2 * PAD;
    }

    private int bottom() {
        return top() + 2 * radius() + 2 * PAD + 12;
    }

    @Override
    protected void init() {
        ping = addRenderableWidget(Button.builder(Component.translatable(KEY + "ping"), b -> ping())
                .bounds(listX(), bottom() - PAD - 20, LIST - AUTO - 4, 20).build());
        auto = addRenderableWidget(Button.builder(autoText(), b -> PacketDistributor.sendToServer(new SonarAsk(view.pos(), SonarAsk.Act.AUTO)))
                .bounds(listX() + LIST - AUTO, bottom() - PAD - 20, AUTO, 20)
                .tooltip(Tooltip.create(Component.translatable("screen.modernarsenal.monitor.hint.auto"))).build());
    }

    private void ping() {
        PacketDistributor.sendToServer(new SonarAsk(view.pos(), SonarAsk.Act.PING));
    }

    private Component autoText() {
        String key = "screen.modernarsenal.monitor.";
        return Component.translatable(key + "auto").append(": ").append(Component.translatable(key + (view.auto() ? "on" : "off")));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            if (ping.active) ping();
            return true;
        }
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) PacketDistributor.sendToServer(new SonarAsk(view.pos(), SonarAsk.Act.WATCH));
        auto.setMessage(autoText());
        ping.active = view.works() && view.charged() && view.pause() == 0;
        ping.setMessage(view.works() && view.pause() > 0 ? Component.translatable(KEY + "wait", (view.pause() + 19) / 20)
                : Component.translatable(KEY + (view.works() && !view.charged() ? "charging" : "ping")));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), right = listX() + LIST + PAD;
        g.fill(x - 1, y - 1, right + 1, bottom() + 1, EDGE);
        g.fill(x, y, right, bottom(), BACK);
        int r = radius(), cx = x + PAD + r, cy = y + PAD + 12 + r;
        picture.draw(g, cx, cy, r);
        list(g);
    }

    private void list(GuiGraphics g) {
        int x = listX(), y = top() + PAD, end = bottom() - PAD - 24 - HINT;
        g.drawString(font, title, x, y, TEXT, false);
        Scope.charge(g, font, x + LIST, y, view.charge());
        y += 14;
        if (view.marks().isEmpty()) {
            g.drawWordWrap(font, Component.translatable(KEY + (view.works() ? "quiet" : view.wet() ? "no_power.hint" : "dry.hint")), x, y, LIST, view.works() ? DIM : WARN);
        }
        for (SonarView.Mark m : view.marks()) {
            if (y + ROW > end) break;
            int colour = SonarPicture.colour(m.kind());
            g.fill(x, y, x + 2, y + ROW - 4, colour);
            g.drawString(font, SonarPicture.name(m), x + 6, y, colour, false);
            Component where = SonarPicture.where(m);
            g.drawString(font, where, x + 6, y + 9, DIM, false);
            y += ROW;
        }
        if (view.works()) g.drawWordWrap(font, Component.translatable(KEY + "hint"), x, end + 2, LIST, DIM);
    }


}
