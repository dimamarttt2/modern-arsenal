package dev.modernarsenal.weapons.navy.client;

import com.mojang.math.Axis;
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

/** The sonar's display, bow up: a line towards everything heard, a dot where the last ping found it. */
public final class SonarScreen extends Screen {

    private static final String KEY = "screen.modernarsenal.sonar.";
    private static final int BACK = 0xF0081410, EDGE = 0xFF2E5A48, GRID = 0xFF1C4334, DIM = 0xFF5F8F7C, TEXT = 0xFFB8F0D8;
    private static final int LIST = 168, PAD = 8, ROW = 22;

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
        for (int i = 1; i <= 4; i++) ring(g, cx, cy, r * i / 4f, i == 4 ? EDGE : GRID);
        for (int a = 0; a < 360; a += 30) line(g, cx, cy, a, a % 90 == 0 ? r / 4f : r * 0.95f, r, GRID);
        int bearing = Math.floorMod(Math.round(view.heading()), 360);
        g.drawCenteredString(font, String.format(Locale.ROOT, "%03d°", bearing), cx, cy - r - 11, TEXT);
        float wave = (System.currentTimeMillis() - pinged) / 1200f;
        if (wave < 1) ring(g, cx, cy, r * wave, fade(0xFFB8F0D8, 1 - wave));
        if (!view.works()) {
            g.drawCenteredString(font, Component.translatable(KEY + "dry"), cx, cy - 4, 0xFFFF7A5A);
            return;
        }
        g.fill(cx - 1, cy - 3, cx + 1, cy + 3, TEXT);
        for (SonarView.Mark m : view.marks()) {
            int colour = colour(m.kind());
            line(g, cx, cy, m.azimuth(), r * (0.95f - 0.45f * m.loud()), r, fade(colour, 0.35f + 0.65f * m.loud()));
            if (m.age() >= 0) {
                double a = Math.toRadians(m.echoAzimuth()), d = r * Math.min(1, m.distance() / SonarBlockEntity.PING_RANGE);
                int px = (int) Math.round(cx + Math.sin(a) * d), py = (int) Math.round(cy - Math.cos(a) * d);
                float left = 1 - 0.7f * m.age() / SonarBlockEntity.ECHO_KEPT;
                g.fill(px - 2, py - 2, px + 2, py + 2, fade(colour, left));
                g.drawString(font, String.valueOf(m.id()), px + 4, py - 4, fade(colour, left), false);
            } else {
                double a = Math.toRadians(m.azimuth());
                g.drawCenteredString(font, String.valueOf(m.id()), (int) Math.round(cx + Math.sin(a) * r * 0.4),
                        (int) Math.round(cy - Math.cos(a) * r * 0.4) - 4, colour);
            }
        }
    }

    private void list(GuiGraphics g) {
        int x = listX(), y = top() + PAD, end = bottom() - PAD - 24;
        g.drawString(font, title, x, y, TEXT, false);
        y += 14;
        if (view.marks().isEmpty()) g.drawString(font, Component.translatable(KEY + (view.works() ? "quiet" : "dry")), x, y, DIM, false);
        for (SonarView.Mark m : view.marks()) {
            if (y + ROW > end) break;
            int colour = colour(m.kind());
            g.fill(x, y, x + 2, y + ROW - 4, colour);
            Component name = Component.translatable(KEY + "kind." + m.kind().name().toLowerCase(Locale.ROOT));
            g.drawString(font, Component.literal(m.id() + "  ").append(name), x + 6, y, colour, false);
            int azimuth = Math.round(m.azimuth());
            Component where = m.age() < 0 ? Component.translatable(KEY + "bearing", signed(azimuth))
                    : Component.translatable(KEY + "echo", signed(azimuth), Math.round(m.distance()), Math.round(m.depth()));
            g.drawString(font, where, x + 6, y + 9, DIM, false);
            y += ROW;
        }
    }

    private static String signed(int degrees) {
        return (degrees > 0 ? "+" : "") + degrees;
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

    private static int fade(int colour, float alpha) {
        return colour & 0xFFFFFF | Math.clamp((int) (alpha * 255), 8, 255) << 24;
    }

    /** From {@code from} to {@code to} pixels off the centre, {@code azimuth} degrees right of straight up. */
    private static void line(GuiGraphics g, int cx, int cy, float azimuth, float from, float to, int colour) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(azimuth));
        g.fill(0, -Math.round(to), 1, -Math.round(from), colour);
        g.pose().popPose();
    }

    private static void ring(GuiGraphics g, int cx, int cy, float r, int colour) {
        int steps = Math.max(24, (int) (r * 4));
        for (int i = 0; i < steps; i++) {
            double a = 2 * Math.PI * i / steps;
            int x = (int) Math.round(cx + Math.sin(a) * r), y = (int) Math.round(cy - Math.cos(a) * r);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }
}
