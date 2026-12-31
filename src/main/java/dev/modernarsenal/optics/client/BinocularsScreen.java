package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.binoculars.Binoculars;
import dev.modernarsenal.optics.binoculars.BinocularsEditPacket;
import dev.modernarsenal.optics.binoculars.BinocularsMenuPacket;
import dev.modernarsenal.optics.item.BinocularsLinks;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The binoculars menu: every link with its tick (lase for it), what it is and where it stands, an unlink button;
 * a channel's weapons to pick the one its ballistics is for, with keys to step through them or pick one without the
 * menu; the numbers sent to linked Luacuits and computers.
 */
public final class BinocularsScreen extends Screen {

    private static final int ROW = 16;
    private static final int REFRESH_TICKS = 10;
    private static final int TOP = 26;
    /** Height under the list taken by the numbers for scripts. */
    private static final int DATA_HEIGHT = 66;
    private static final int KEY_WIDTH = 44;

    private BinocularsMenuPacket menu;
    private final String[] fields;
    private final List<Label> labels = new ArrayList<>();
    private final List<EditBox> boxes = new ArrayList<>();
    private int scroll;
    private int contentHeight;
    private int ticks;
    /** The bind waiting for a key: link and weapon (below 0: stepping), or no link. */
    private int bindLink = -1;
    private int bindWeapon;

    /** {@code listed}: in the scrolled list, hidden where it leaves it; {@code room}: width kept free at the right. */
    private record Label(int x, int y, Component text, int color, boolean listed, int room) {
        Label(int x, int y, Component text, int color) {
            this(x, y, text, color, true, 0);
        }

        Label(int x, int y, Component text, int color, boolean listed) {
            this(x, y, text, color, listed, 0);
        }
    }

    private BinocularsScreen(BinocularsMenuPacket menu) {
        super(Component.translatable("item.modernarsenal.binoculars.menu"));
        this.menu = menu;
        fields = new String[menu.data().size()];
        for (int i = 0; i < fields.length; i++) fields[i] = number(menu.data().get(i));
    }

    /** Opens the menu, or refreshes it when it is open. */
    public static void show(BinocularsMenuPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BinocularsScreen open) {
            open.menu = packet;
            open.rebuildWidgets();
        } else {
            mc.setScreen(new BinocularsScreen(packet));
        }
    }

    private static String number(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? Long.toString((long) v) : Double.toString(v);
    }

    private int panelWidth() {
        return Math.min(380, width - 16);
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    @Override
    protected void init() {
        int focused = -1;
        for (int i = 0; i < boxes.size(); i++) {
            fields[i] = boxes.get(i).getValue();
            if (boxes.get(i).isFocused()) focused = i;
        }
        boxes.clear();
        labels.clear();
        int x = left();
        int w = panelWidth();
        addRenderableWidget(Button.builder(Component.translatable(menu.toggle()
                        ? "item.modernarsenal.binoculars.mode_toggle" : "item.modernarsenal.binoculars.mode_hold"),
                b -> send(new BinocularsEditPacket(BinocularsEditPacket.Op.MODE, 0, 0))).bounds(x + w - 120, 4, 120, 16).build());
        int y = TOP - scroll;
        List<BinocularsMenuPacket.Row> rows = menu.rows();
        if (rows.isEmpty()) {
            labels.add(new Label(x, y + 4, Component.translatable("item.modernarsenal.binoculars.menu_empty"), 0xAAAAAA));
            y += ROW;
        }
        for (int i = 0; i < rows.size(); i++) {
            BinocularsMenuPacket.Row row = rows.get(i);
            int index = i;
            scrolled(Button.builder(Component.literal(row.on() ? "✔" : ""),
                            b -> send(new BinocularsEditPacket(BinocularsEditPacket.Op.TOGGLE, index, 0)))
                    .bounds(x, y, 14, 14).tooltip(Tooltip.create(
                            Component.translatable("item.modernarsenal.binoculars.tick"))).build());
            scrolled(Button.builder(Component.literal("✕"),
                            b -> send(new BinocularsEditPacket(BinocularsEditPacket.Op.REMOVE, index, 0)))
                    .bounds(x + w - 14, y, 14, 14).tooltip(Tooltip.create(
                            Component.translatable("item.modernarsenal.binoculars.unlink"))).build());
            boolean channel = row.kind() == Binoculars.Kind.CHANNEL;
            labels.add(new Label(x + 18, y + 3, header(i, row), row.status() == Binoculars.Status.OK ? 0xFFFFFF : 0xFF6060,
                    true, channel ? KEY_WIDTH + 4 : 0));
            if (channel) keyButton(x + w - 18 - KEY_WIDTH, y, index, -1);
            y += ROW;
            if (channel) {
                if (row.weapons().isEmpty()) {
                    labels.add(new Label(x + 18, y + 3, Component.translatable("item.modernarsenal.binoculars.no_weapons"), 0x808080));
                    y += ROW;
                }
                for (int j = 0; j < row.weapons().size(); j++) {
                    int weapon = j;
                    scrolled(Button.builder(weapon(j, row.weapons().get(j), j == row.weapon()),
                                    b -> send(new BinocularsEditPacket(BinocularsEditPacket.Op.WEAPON, index, weapon)))
                            .bounds(x + 18, y, w - 40 - KEY_WIDTH, 14).build());
                    keyButton(x + w - 18 - KEY_WIDTH, y, index, weapon);
                    y += ROW;
                    labels.add(new Label(x + 26, y, aim(row.weapons().get(j)), 0xA0A0A0));
                    y += 11;
                }
            }
            y += 4;
        }
        contentHeight = y + scroll - TOP;

        if (scripts()) dataFields(x, w);
        if (focused >= 0 && focused < boxes.size()) setFocused(boxes.get(focused));
    }

    /** The key bound on link {@code link} to weapon {@code weapon} (below 0: stepping through them); a click waits for a new one. */
    private void keyButton(int x, int y, int link, int weapon) {
        boolean waiting = bindLink == link && bindWeapon == weapon;
        int key = Binoculars.held(minecraft.player).map(Binoculars::links)
                .filter(l -> link < l.links().size()).map(l -> weapon < 0 ? l.links().get(link).cycleKey() : l.links().get(link).weaponKey(weapon))
                .orElse(BinocularsLinks.NO_KEY);
        Component text = waiting ? Component.literal("> … <").withStyle(st -> st.withColor(0xFFFF55))
                : key == BinocularsLinks.NO_KEY ? Component.literal("—") : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName();
        scrolled(Button.builder(text, b -> {
                    bindLink = link;
                    bindWeapon = weapon;
                    rebuildWidgets();
                }).bounds(x, y, KEY_WIDTH, 14).tooltip(Tooltip.create(Component.translatable(weapon < 0
                        ? "item.modernarsenal.binoculars.bind_cycle" : "item.modernarsenal.binoculars.bind_weapon"))).build());
    }

    /** A bind waiting for a key takes it: Escape leaves it, Backspace or Delete clears it. */
    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (bindLink < 0) return super.keyPressed(key, scanCode, modifiers);
        if (key != GLFW.GLFW_KEY_ESCAPE) {
            int bound = key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE ? BinocularsLinks.NO_KEY : key;
            send(new BinocularsEditPacket(BinocularsEditPacket.Op.BIND, bindLink, bindWeapon, List.of((double) bound)));
        }
        bindLink = -1;
        rebuildWidgets();
        return true;
    }

    /** Distance to the weapon and where its barrel points in the world. */
    private static Component aim(BinocularsMenuPacket.Weapon w) {
        MutableComponent text = Component.translatable("item.modernarsenal.binoculars.distance", Math.round(w.distance()));
        if (!Float.isNaN(w.elevation())) {
            text.append(" · ").append(Component.translatable("item.modernarsenal.binoculars.angles",
                    Float.isNaN(w.azimuth()) ? "—" : String.format(Locale.ROOT, "%.1f", w.azimuth()),
                    String.format(Locale.ROOT, "%+.1f", w.elevation())));
        }
        text.append(" · ").append(w.bearing().isEmpty() ? Component.translatable("item.modernarsenal.binoculars.on_turret")
                : Component.translatable("item.modernarsenal.binoculars.lifted_by", w.bearing()));
        return text;
    }

    /** The angles move with the guns: the open menu asks again twice a second. */
    @Override
    public void tick() {
        if (++ticks % REFRESH_TICKS == 0) send(new BinocularsEditPacket(BinocularsEditPacket.Op.REFRESH, 0, 0));
    }

    /** Whether a Luacuit or a computer is linked: only then are there numbers to send. */
    private boolean scripts() {
        return menu.rows().stream().anyMatch(r -> r.kind() == Binoculars.Kind.LUACUIT || r.kind() == Binoculars.Kind.COMPUTER);
    }

    /** The bottom of the scrolled list. */
    private int listEnd() {
        return height - (scripts() ? DATA_HEIGHT : 8);
    }

    private void dataFields(int x, int w) {
        int by = listEnd() + 18;
        labels.add(new Label(x, by - 12, Component.translatable("item.modernarsenal.binoculars.data"), 0xFFFFFF, false));
        int boxW = (w - 70) / fields.length;
        for (int i = 0; i < fields.length; i++) {
            EditBox box = new EditBox(font, x + i * boxW, by, boxW - 3, 16, Component.literal("bino " + (i + 1)));
            box.setMaxLength(24);
            box.setValue(fields[i]);
            box.moveCursorToStart(false);
            box.setFilter(s -> s.isEmpty() || s.equals("-") || s.matches("-?\\d*\\.?\\d*(e-?\\d*)?"));
            boxes.add(addRenderableWidget(box));
        }
        addRenderableWidget(Button.builder(Component.translatable("item.modernarsenal.binoculars.send"), b -> sendData())
                .bounds(x + w - 66, by - 1, 66, 18).build());
        labels.add(new Label(x, by + 20, Component.translatable("item.modernarsenal.binoculars.data_hint"), 0x808080, false));
    }

    /** A widget in the scrolled part: hidden where it leaves it. */
    private void scrolled(AbstractWidget widget) {
        widget.visible = widget.getY() >= TOP && widget.getY() + widget.getHeight() <= listEnd();
        addRenderableWidget(widget);
    }

    private Component header(int i, BinocularsMenuPacket.Row row) {
        MutableComponent text = Component.literal((i + 1) + ". ")
                .append(Component.translatable("item.modernarsenal.binoculars.kind." + row.kind().name().toLowerCase(Locale.ROOT)))
                .append(" · ")
                .append(row.where().isEmpty() ? Component.translatable("item.modernarsenal.binoculars.in_world")
                        : Component.translatable("item.modernarsenal.binoculars.on_body", row.where()))
                .append(" · " + row.pos().toShortString());
        if (row.status() != Binoculars.Status.OK) {
            text.append(" · ").append(Component.translatable("item.modernarsenal.binoculars.status." + row.status().name().toLowerCase(Locale.ROOT)));
        }
        return text;
    }

    private static Component weapon(int j, BinocularsMenuPacket.Weapon w, boolean selected) {
        MutableComponent text = Component.literal((selected ? "▶ " : "") + (j + 1) + ". ")
                .append(w.name().isEmpty() ? Component.translatable(w.block()) : Component.literal(w.name()));
        List<Component> about = new ArrayList<>();
        if (!w.type().isEmpty()) about.add(Component.translatableWithFallback("weapon_type.modernarsenal." + w.type(), plain(w.type())));
        if (!w.material().isEmpty()) about.add(Component.translatableWithFallback("material.modernarsenal." + w.material(), plain(w.material())));
        if (!w.round().isEmpty()) about.add(w.count() > 0
                ? Component.translatable(w.round()).append(" ×" + w.count()) : Component.translatable(w.round()));
        for (int k = 0; k < about.size(); k++) text.append(k == 0 ? " — " : ", ").append(about.get(k));
        return selected ? text.withStyle(s -> s.withColor(0x80FF80)) : text;
    }

    /** An id as words, for kinds and materials with no translation. */
    private static String plain(String id) {
        return Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
    }

    private void sendData() {
        List<Double> data = new ArrayList<>();
        for (EditBox box : boxes) {
            try {
                data.add(box.getValue().isEmpty() || box.getValue().equals("-") ? 0 : Double.parseDouble(box.getValue()));
            } catch (NumberFormatException e) {
                data.add(0.0);
            }
        }
        send(new BinocularsEditPacket(BinocularsEditPacket.Op.DATA, 0, 0, data));
    }

    private static void send(BinocularsEditPacket packet) {
        PacketDistributor.sendToServer(packet);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        int view = listEnd() - TOP;
        int next = Math.max(0, Math.min(scroll - (int) (dy * ROW), Math.max(0, contentHeight - view)));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        for (Label l : labels) {
            if (l.listed() && (l.y() < TOP || l.y() > listEnd() - 8)) continue;
            graphics.drawString(font, fit(l.text(), left() + panelWidth() - 18 - l.room() - l.x()), l.x(), l.y(), l.color());
        }
    }

    /** The text, cut with an ellipsis where it is wider than {@code width}. */
    private Component fit(Component text, int width) {
        String plain = text.getString();
        return font.width(plain) <= width ? text : Component.literal(font.plainSubstrByWidth(plain, width - font.width("…")) + "…");
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
