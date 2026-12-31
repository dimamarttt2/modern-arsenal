package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.RadarAsk;
import dev.modernarsenal.weapons.navy.RadarBlock.Mode;
import dev.modernarsenal.weapons.navy.RadarBlockEntity;
import dev.modernarsenal.weapons.navy.RadarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

/** The display of a radar, bow up with a dot for each target, or of a receiver, with a line towards each radar. */
public final class RadarScreen extends Screen {

    private static final String KEY = "screen.modernarsenal.radar.";
    private static final int BACK = 0xF0091208, EDGE = 0xFF3B6B32, GRID = 0xFF24451F, DIM = 0xFF7D9F74, TEXT = 0xFFD2F5C8, WARN = 0xFFFF7A5A;
    private static final int LIST = 176, PAD = 8, ROW = 22, HINT = 40, MOST_ZOOM = 5;

    private final Scope.Glide glide = new Scope.Glide();
    private RadarView view;
    private Button power;
    private int ticks, zoom;

    private RadarScreen(RadarView view) {
        super(Component.translatable("block.modernarsenal.radar_" + view.mode().getSerializedName()));
        this.view = view;
    }

    public static void show(RadarView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RadarScreen screen && screen.view.pos().equals(view.pos())) screen.view = view;
        else if (view.open()) mc.setScreen(new RadarScreen(view));
    }

    private boolean radar() {
        return view.mode() != Mode.WARNER;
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

    private int listEnd() {
        return bottom() - PAD - (radar() ? 24 : 0) - HINT;
    }

    /** Blocks to the edge of the scope. */
    private float shown() {
        return view.range() / (1 << zoom);
    }

    @Override
    protected void init() {
        if (!radar()) return;
        power = addRenderableWidget(Button.builder(Component.empty(), b -> power()).bounds(listX(), bottom() - PAD - 20, LIST, 20).build());
        label();
    }

    private void label() {
        if (power == null) return;
        power.active = view.allowed();
        power.setMessage(Component.translatable(KEY + (!view.allowed() ? "banned" : view.on() ? "switch_off" : "switch_on")));
    }

    private void ask(RadarAsk.Act act, int id) {
        PacketDistributor.sendToServer(new RadarAsk(view.pos(), act, id));
    }

    private void power() {
        ask(RadarAsk.Act.SWITCH, 0);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            if (power != null && power.active) power();
            return true;
        }
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (radar()) zoom = Math.clamp(zoom + (int) Math.signum(scrollY), 0, MOST_ZOOM);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int row = Mth.floor((mouseY - top() - PAD - 14) / ROW);
        if (radar() && mouseX >= listX() && mouseX < listX() + LIST && row >= 0 && row < rows()) {
            ask(RadarAsk.Act.CHOOSE, view.marks().get(row).id());
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private int rows() {
        return Math.min(view.marks().size(), Math.max(0, (listEnd() - top() - PAD - 14) / ROW));
    }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) ask(RadarAsk.Act.WATCH, 0);
        label();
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
        int r = radius();
        scope(g, x + PAD + r, y + PAD + 12 + r, r);
        list(g);
    }

    private void scope(GuiGraphics g, int cx, int cy, int r) {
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
                number(g, m, Scope.x(cx, azimuth, r * 0.7), Scope.y(cy, azimuth, r * 0.7), colour);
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
        number(g, m, x + 10, y, faded);
    }

    private void number(GuiGraphics g, RadarView.Mark m, int x, int y, int colour) {
        String text = String.valueOf(m.id());
        int half = font.width(text) / 2;
        g.fill(x - half - 1, y - 5, x + half + 2, y + 5, BACK);
        g.drawString(font, text, x - half, y - 4, colour, false);
    }

    private void list(GuiGraphics g) {
        int x = listX(), y = top() + PAD;
        String mode = view.mode().getSerializedName();
        g.drawString(font, title, x, y, TEXT, false);
        y += 14;
        List<RadarView.Mark> marks = view.marks();
        if (marks.isEmpty()) g.drawWordWrap(font, Component.translatable(KEY + (view.on() ? "empty." + mode : "off.hint")), x, y, LIST, DIM);
        for (RadarView.Mark m : marks.subList(0, rows())) {
            int colour = colour(m.kind());
            if (m.id() == view.chosen()) g.fill(x, y - 2, x + LIST, y + ROW - 4, GRID);
            g.fill(x, y, x + 2, y + ROW - 4, colour);
            g.drawString(font, Component.literal(m.id() + "  ").append(Component.translatable(KEY + "kind." + m.kind().name().toLowerCase(Locale.ROOT))),
                    x + 6, y, colour, false);
            Component side = Scope.side(m.azimuth());
            Component where = switch (view.mode()) {
                case SEARCH -> Component.translatable(KEY + "found", side, distance(m.distance()));
                case TRACK -> Component.translatable(KEY + "tracked", Math.round(m.azimuth()), distance(m.distance()), Math.round(m.height()), Math.round(m.speed()));
                case WARNER -> side;
            };
            g.drawString(font, where, x + 6, y + 9, DIM, false);
            y += ROW;
        }
        g.drawWordWrap(font, Component.translatable(KEY + "hint." + mode), x, listEnd() + 2, LIST, DIM);
    }

    private static Component distance(float blocks) {
        return blocks < 1000 ? Component.translatable(KEY + "m", Math.round(blocks))
                : Component.translatable(KEY + "km", String.format(Locale.ROOT, "%.1f", blocks / 1000));
    }

    private static int colour(RadarView.Kind kind) {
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
