package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.SonarAsk;
import dev.modernarsenal.weapons.navy.SonarBlockEntity;
import dev.modernarsenal.weapons.navy.SonarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/** The sonar's display, bow up: a line towards everything heard, a dot where the last ping found it, and in words what that means. */
public final class SonarScreen extends Screen {

    private static final String KEY = "screen.modernarsenal.sonar.";
    private static final int BACK = 0xF0081410, EDGE = 0xFF2E5A48, GRID = 0xFF1C4334, DIM = 0xFF5F8F7C, TEXT = 0xFFB8F0D8, WARN = 0xFFFF7A5A;
    private static final int LIST = 176, PAD = 8, ROW = 22, HINT = 40;

    private final Scope.Glide glide = new Scope.Glide();
    private SonarView view;
    private Button ping;
    private int ticks;
    private long pinged = Long.MIN_VALUE / 2;

    private SonarScreen(SonarView view) {
        super(Component.translatable("block.modernarsenal.sonar"));
        this.view = view;
    }

    public static void show(SonarView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SonarScreen screen && screen.view.pos().equals(view.pos())) screen.update(view);
        else if (view.open()) mc.setScreen(new SonarScreen(view));
    }

    private void update(SonarView now) {
        // the pause jumping up is a ping, whoever asked for it
        if (now.pause() > view.pause()) pinged = System.currentTimeMillis();
        view = now;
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
                .bounds(listX(), bottom() - PAD - 20, LIST, 20).build());
    }

    private void ping() {
        PacketDistributor.sendToServer(new SonarAsk(view.pos(), true));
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
        if (++ticks % 20 == 0) PacketDistributor.sendToServer(new SonarAsk(view.pos(), false));
        ping.active = view.works() && view.pause() == 0;
        ping.setMessage(view.works() && view.pause() > 0 ? Component.translatable(KEY + "wait", (view.pause() + 19) / 20)
                : Component.translatable(KEY + "ping"));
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
        scope(g, cx, cy, r);
        list(g);
    }

    private void scope(GuiGraphics g, int cx, int cy, int r) {
        glide.frame();
        float heading = glide.to(-1, view.heading());
        for (int i = 1; i <= 4; i++) Scope.ring(g, cx, cy, r * i / 4f, i == 4 ? EDGE : GRID);
        for (int a = 0; a < 360; a += 30) Scope.line(g, cx, cy, a, a % 90 == 0 ? r / 4f : r * 0.95f, r, GRID);
        for (int i = 1; i <= 4; i++) {
            g.drawString(font, String.valueOf(Math.round(SonarBlockEntity.PING_RANGE * i / 4)), cx + 3, cy + r * i / 4 - 9, GRID, false);
        }
        g.drawCenteredString(font, Component.translatable(KEY + "north"), Scope.x(cx, -heading, r - 8), Scope.y(cy, -heading, r - 8) - 4, DIM);
        g.drawCenteredString(font, Component.translatable(KEY + "course", String.format(Locale.ROOT, "%03d", Math.floorMod(Math.round(heading), 360))),
                cx, cy - r - 11, TEXT);
        float wave = (System.currentTimeMillis() - pinged) / 1200f;
        if (wave < 1) Scope.ring(g, cx, cy, r * wave, Scope.fade(TEXT, 1 - wave));
        if (!view.works()) {
            g.drawCenteredString(font, Component.translatable(KEY + "dry"), cx, cy - 4, WARN);
            return;
        }
        // the own ship, bow up
        g.fill(cx - 1, cy - 4, cx + 1, cy + 4, TEXT);
        g.fill(cx - 2, cy - 1, cx + 2, cy + 4, TEXT);
        for (SonarView.Mark m : view.marks()) {
            int colour = colour(m.kind());
            float azimuth = glide.to(2 * m.id(), m.azimuth());
            if (m.age() < 0) {
                Scope.line(g, cx, cy, azimuth, 8, r, Scope.fade(colour, 0.35f + 0.65f * m.loud()));
                number(g, m, Scope.x(cx, azimuth, r * 0.7), Scope.y(cy, azimuth, r * 0.7), colour);
                continue;
            }
            Scope.line(g, cx, cy, azimuth, r * 0.93f, r, colour);
            float echo = glide.to(2 * m.id() + 1, m.echoAzimuth());
            double d = r * Math.min(1, m.distance() / SonarBlockEntity.PING_RANGE);
            int px = Scope.x(cx, echo, d), py = Scope.y(cy, echo, d);
            int faded = Scope.fade(colour, 1 - 0.7f * m.age() / SonarBlockEntity.ECHO_KEPT);
            g.fill(px - 2, py - 2, px + 2, py + 2, faded);
            number(g, m, px + 7, py, faded);
        }
    }

    private void number(GuiGraphics g, SonarView.Mark m, int x, int y, int colour) {
        String text = String.valueOf(m.id());
        int half = font.width(text) / 2;
        g.fill(x - half - 1, y - 5, x + half + 2, y + 5, BACK);
        g.drawString(font, text, x - half, y - 4, colour, false);
    }

    private void list(GuiGraphics g) {
        int x = listX(), y = top() + PAD, end = bottom() - PAD - 24 - HINT;
        g.drawString(font, title, x, y, TEXT, false);
        y += 14;
        if (view.marks().isEmpty()) {
            g.drawWordWrap(font, Component.translatable(KEY + (view.works() ? "quiet" : "dry.hint")), x, y, LIST, view.works() ? DIM : WARN);
        }
        for (SonarView.Mark m : view.marks()) {
            if (y + ROW > end) break;
            int colour = colour(m.kind());
            g.fill(x, y, x + 2, y + ROW - 4, colour);
            Component name = Component.translatable(KEY + "kind." + m.kind().name().toLowerCase(Locale.ROOT));
            g.drawString(font, Component.literal(m.id() + "  ").append(name), x + 6, y, colour, false);
            Component where = m.age() < 0 ? Scope.side(m.azimuth()) : Component.translatable(KEY + "echo",
                    Scope.side(m.echoAzimuth()), Math.round(m.distance()), Math.round(m.depth()));
            g.drawString(font, where, x + 6, y + 9, DIM, false);
            y += ROW;
        }
        if (view.works()) g.drawWordWrap(font, Component.translatable(KEY + "hint"), x, end + 2, LIST, DIM);
    }

    private static int colour(SonarBlockEntity.Kind kind) {
        return switch (kind) {
            case TORPEDO -> 0xFFFF5040;
            case PING -> 0xFFFFC040;
            case SUBMARINE -> 0xFFFF9A5A;
            case SHIP -> 0xFF7CE0FF;
            case OWN_TORPEDO -> 0xFF70E070;
        };
    }
}
