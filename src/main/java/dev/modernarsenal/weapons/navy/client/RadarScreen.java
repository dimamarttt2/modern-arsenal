package dev.modernarsenal.weapons.navy.client;

import dev.modernarsenal.weapons.navy.RadarAsk;
import dev.modernarsenal.weapons.navy.RadarBlock.Mode;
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

/** The display of a radar, bow up with a dot for each target, or of a receiver, with a line towards each radar. */
public final class RadarScreen extends Screen {

    private static final String KEY = "screen.modernarsenal.radar.";
    private static final int BACK = RadarPicture.BACK, EDGE = RadarPicture.EDGE, GRID = RadarPicture.GRID, DIM = RadarPicture.DIM, TEXT = RadarPicture.TEXT;
    private static final int LIST = 176, PAD = 8, ROW = 22, HINT = 40;

    private final RadarPicture picture = new RadarPicture();
    private RadarView view;
    private Button power;
    private int ticks;

    private RadarScreen(RadarView view) {
        super(Component.translatable("block.modernarsenal.radar_" + view.mode().getSerializedName()));
        update(view);
    }

    public static void show(RadarView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RadarScreen screen && screen.view.pos().equals(view.pos())) screen.update(view);
        else if (view.open()) mc.setScreen(new RadarScreen(view));
    }

    private void update(RadarView now) {
        view = now;
        picture.view(now);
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

    @Override
    protected void init() {
        if (!radar()) return;
        power = addRenderableWidget(Button.builder(Component.empty(), b -> power()).bounds(listX(), bottom() - PAD - 20, LIST, 20).build());
        label();
    }

    private void label() {
        if (power == null) return;
        power.active = view.allowed();
        power.setMessage(Component.translatable(KEY + (!view.allowed() ? "banned" : view.switched() ? "switch_off" : "switch_on")));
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
        if (radar()) picture.zoom((int) Math.signum(scrollY));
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
        picture.draw(g, x + PAD + r, y + PAD + 12 + r, r);
        list(g);
    }

    private void list(GuiGraphics g) {
        int x = listX(), y = top() + PAD;
        String mode = view.mode().getSerializedName();
        g.drawString(font, title, x, y, TEXT, false);
        if (radar()) Scope.charge(g, font, x + LIST, y, view.charge());
        y += 14;
        List<RadarView.Mark> marks = view.marks();
        if (marks.isEmpty()) g.drawWordWrap(font, Component.translatable(KEY + (view.on() ? "empty." + mode : view.switched() ? "no_power.hint" : "off.hint")), x, y, LIST, view.switched() && !view.on() ? RadarPicture.WARN : DIM);
        for (RadarView.Mark m : marks.subList(0, rows())) {
            int colour = RadarPicture.colour(m.kind());
            if (m.id() == view.chosen()) g.fill(x, y - 2, x + LIST, y + ROW - 4, GRID);
            g.fill(x, y, x + 2, y + ROW - 4, colour);
            g.drawString(font, RadarPicture.name(m), x + 6, y, colour, false);
            g.drawString(font, picture.where(m), x + 6, y + 9, DIM, false);
            y += ROW;
        }
        g.drawWordWrap(font, Component.translatable(KEY + "hint." + mode), x, listEnd() + 2, LIST, DIM);
    }


}
