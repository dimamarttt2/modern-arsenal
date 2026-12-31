package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.SonarBlockEntity;
import dev.modernarsenal.weapons.navy.SonarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;

/** What a sonar sees. */
final class SonarPicture extends Picture {

    private static final String KEY = "screen.modernarsenal.sonar.";
    static final int BACK = 0xF0081410, EDGE = 0xFF2E5A48, GRID = 0xFF1C4334, DIM = 0xFF5F8F7C, TEXT = 0xFFB8F0D8, WARN = 0xFFFF7A5A;

    private SonarView view;
    private long pinged = Long.MIN_VALUE / 2;

    void view(SonarView now) {
        // the pause jumping up is a ping, whoever asked for it
        if (view != null && now.pause() > view.pause()) pinged = System.currentTimeMillis();
        view = now;
    }

    @Override
    Component title() {
        return Component.translatable("block.modernarsenal.sonar");
    }

    @Override
    List<Line> lines() {
        return view.marks().stream().map(m -> new Line(name(m).append("  ").append(where(m)), colour(m.kind()))).toList();
    }

    @Override
    void draw(GuiGraphics g, int cx, int cy, int r) {
        Font font = Minecraft.getInstance().font;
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
                number(g, m.id(), Scope.x(cx, azimuth, r * 0.7), Scope.y(cy, azimuth, r * 0.7), colour);
                continue;
            }
            Scope.line(g, cx, cy, azimuth, r * 0.93f, r, colour);
            float echo = glide.to(2 * m.id() + 1, m.echoAzimuth());
            double d = r * Math.min(1, m.distance() / SonarBlockEntity.PING_RANGE);
            int px = Scope.x(cx, echo, d), py = Scope.y(cy, echo, d);
            int faded = Scope.fade(colour, 1 - 0.7f * m.age() / SonarBlockEntity.ECHO_KEPT);
            g.fill(px - 2, py - 2, px + 2, py + 2, faded);
            number(g, m.id(), px + 7, py, faded);
        }
    }

    @Override
    int back() {
        return BACK;
    }

    @Override
    int text() {
        return TEXT;
    }

    static MutableComponent name(SonarView.Mark m) {
        return Component.literal(m.id() + "  ").append(Component.translatable(KEY + "kind." + m.kind().name().toLowerCase(Locale.ROOT)));
    }

    static Component where(SonarView.Mark m) {
        return m.age() < 0 ? Scope.side(m.azimuth()) : Component.translatable(KEY + "echo",
                Scope.side(m.echoAzimuth()), Math.round(m.distance()), Math.round(m.depth()));
    }

    static int colour(SonarBlockEntity.Kind kind) {
        return switch (kind) {
            case TORPEDO -> 0xFFFF5040;
            case PING -> 0xFFFFC040;
            case SUBMARINE -> 0xFFFF9A5A;
            case SHIP -> 0xFF7CE0FF;
            case OWN_TORPEDO -> 0xFF70E070;
        };
    }
}
