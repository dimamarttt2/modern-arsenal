package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.RadarBlock.Mode;
import dev.modernarsenal.weapons.navy.RadarBlockEntity;
import dev.modernarsenal.weapons.navy.RadarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;

/** What a radar or a receiver sees. */
final class RadarPicture extends Picture {

    private static final String KEY = "screen.modernarsenal.radar.";
    static final int BACK = 0xF0091208, EDGE = 0xFF3B6B32, GRID = 0xFF24451F, DIM = 0xFF7D9F74, TEXT = 0xFFD2F5C8, WARN = 0xFFFF7A5A;
    private static final int MOST_ZOOM = 5;

    private RadarView view;
    private int zoom;

    void view(RadarView now) {
        view = now;
    }

    void zoom(int by) {
        zoom = Math.clamp(zoom + by, 0, MOST_ZOOM);
    }

    /** The closest scale that shows every target, for a display nobody turns the wheel of. */
    void fit() {
        double farthest = view.marks().stream().mapToDouble(RadarView.Mark::distance).max().orElse(view.range());
        while (zoom > 0 && farthest > shown()) zoom--;
        while (zoom < MOST_ZOOM && farthest < 0.4 * shown()) zoom++;
    }

    @Override
    Component title() {
        return Component.translatable("block.modernarsenal.radar_" + view.mode().getSerializedName());
    }

    @Override
    List<Line> lines() {
        return view.marks().stream().map(m -> new Line(name(m).append("  ").append(where(m)), colour(m.kind()))).toList();
    }

    @Override
    int back() {
        return BACK;
    }

    @Override
    int text() {
        return TEXT;
    }

    private boolean radar() {
        return view.mode() != Mode.WARNER;
    }

    /** Blocks to the edge of the scope. */
    private float shown() {
        return view.range() / (1 << zoom);
    }

    @Override
    void draw(GuiGraphics g, int cx, int cy, int r) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        glide.frame();
        float heading = glide.to(0, view.heading());
        for (int i = 1; i <= 4; i++) {
            Scope.ring(g, cx, cy, r * i / 4f, i == 4 ? EDGE : GRID);
            if (radar()) g.drawString(font, distance(shown() * i / 4), cx + 3, cy + r * i / 4 - 9, GRID, false);
        }
        for (int a = 0; a < 360; a += 30) Scope.line(g, cx, cy, a, r * 0.95f, r, GRID);
        g.drawCenteredString(font, Component.translatable("screen.modernarsenal.sonar.north"),
                Scope.x(cx, -heading, r - 8), Scope.y(cy, -heading, r - 8) - 4, DIM);
        g.drawCenteredString(font, Component.translatable("screen.modernarsenal.sonar.course",
                String.format(Locale.ROOT, "%03d", Math.floorMod(Math.round(heading), 360))), cx, cy - r - 11, TEXT);
        if (view.mode() == Mode.TRACK) {
            for (int side : new int[]{-1, 1}) Scope.line(g, cx, cy, side * RadarBlockEntity.SECTOR, 0, r, view.on() ? EDGE : GRID);
        }
        if (view.mode() == Mode.SEARCH && view.on() && minecraft.level != null) {
            double time = minecraft.level.getGameTime() + minecraft.getTimer().getGameTimeDeltaPartialTick(false);
            for (int i = 0; i < 12; i++) Scope.line(g, cx, cy, RadarBlockEntity.beam(time) - 1.5f * i - heading, 4, r, Scope.fade(TEXT, 0.45f - 0.035f * i));
        }
        // the own vehicle, bow up
        g.fill(cx - 1, cy - 4, cx + 1, cy + 4, TEXT);
        g.fill(cx - 2, cy - 1, cx + 2, cy + 4, TEXT);
        if (!view.on()) {
            g.drawCenteredString(font, Component.translatable(KEY + (view.allowed() ? "off" : "banned")), cx, cy - r / 2, WARN);
            return;
        }
        for (RadarView.Mark m : view.marks()) {
            float azimuth = glide.to(m.id(), m.azimuth());
            int colour = colour(m.kind());
            if (radar()) dot(g, m, azimuth, cx, cy, r, colour);
            else {
                boolean dark = m.kind() == RadarView.Kind.HELD && System.currentTimeMillis() / 250 % 2 == 0;
                Scope.line(g, cx, cy, azimuth, 8, r, Scope.fade(colour, dark ? 0.3f : 0.4f + 0.6f * m.strength()));
                number(g, m.id(), Scope.x(cx, azimuth, r * 0.7), Scope.y(cy, azimuth, r * 0.7), colour);
            }
        }
    }

    /** One farther than the scope shows stays at its edge. */
    private void dot(GuiGraphics g, RadarView.Mark m, float azimuth, int cx, int cy, int r, int colour) {
        double d = r * Math.min(1, m.distance() / shown());
        int x = Scope.x(cx, azimuth, d), y = Scope.y(cy, azimuth, d);
        int faded = Scope.fade(colour, Math.max(0.25f, 1 - 0.7f * m.age() / (2 * RadarBlockEntity.ROUND)));
        g.fill(x - 2, y - 2, x + 2, y + 2, faded);
        if (m.id() == view.chosen()) g.renderOutline(x - 5, y - 5, 10, 10, TEXT);
        number(g, m.id(), x + 10, y, faded);
    }

    static MutableComponent name(RadarView.Mark m) {
        return Component.literal(m.id() + "  ").append(Component.translatable(KEY + "kind." + m.kind().name().toLowerCase(Locale.ROOT)));
    }

    Component where(RadarView.Mark m) {
        Component side = Scope.side(m.azimuth());
        return switch (view.mode()) {
            case SEARCH -> Component.translatable(KEY + "found", side, distance(m.distance()));
            case TRACK -> Component.translatable(KEY + "tracked", Math.round(m.azimuth()), distance(m.distance()), Math.round(m.height()), Math.round(m.speed()));
            case WARNER -> side;
        };
    }

    private static Component distance(float blocks) {
        return blocks < 1000 ? Component.translatable(KEY + "m", Math.round(blocks))
                : Component.translatable(KEY + "km", String.format(Locale.ROOT, "%.1f", blocks / 1000));
    }

    static int colour(RadarView.Kind kind) {
        return switch (kind) {
            case HELD -> 0xFFFF5040;
            case TRACK -> 0xFFFFC040;
            case AIR -> 0xFFFFE070;
            case SHIP -> 0xFF7CE0FF;
            case GROUND -> 0xFFE0A070;
            case FOUND, SEARCH -> 0xFF90F080;
        };
    }
}
