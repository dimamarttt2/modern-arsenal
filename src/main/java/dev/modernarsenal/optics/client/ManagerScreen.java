package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.loader.LoaderView;
import dev.modernarsenal.optics.net.ManagerEditPacket;
import dev.modernarsenal.optics.net.ManagerEditPacket.Op;
import dev.modernarsenal.optics.net.ManagerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The manager of a sight: three lists side by side, its channels, the weapons of the chosen channel and the rounds of
 * the chosen weapon. A row is dragged to its place or moved with its arrows; the names are typed under the lists.
 */
public final class ManagerScreen extends Screen {

    private static final int CHANNELS = 0, WEAPONS = 1, ROUNDS = 2;
    private static final int ROW = 18, TOP = 42, FOOT = 46, GAP = 8, ARROW = 11;
    private static final int REFRESH_TICKS = 10;
    private static final String[] COLUMNS = {"channels", "weapons", "rounds"};

    private ManagerPacket data;
    /** The chosen channel and weapon, null when there is none. */
    private BlockPos channel;
    private BlockPos weapon;
    private EditBox channelName;
    private EditBox weaponName;
    private Button channelSettings;
    private final int[] scroll = new int[3];
    /** The row held with the mouse: its list, below 0 for none, and its place. */
    private int dragColumn = -1;
    private int dragRow;
    private int ticks;

    private ManagerScreen(ManagerPacket data) {
        super(Component.translatable("optics.modernarsenal.manager"));
        this.data = data;
        choose();
    }

    public static void show(ManagerPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ManagerScreen open && open.data.sight().equals(packet.sight())) {
            open.data = packet;
            open.choose();
            open.fillNames(false);
        } else if (packet.open()) {
            mc.setScreen(new ManagerScreen(packet));
        }
    }

    // --- what is chosen ---

    private ManagerPacket.Channel channel() {
        return data.channels().stream().filter(c -> c.pos().equals(channel)).findFirst().orElse(null);
    }

    private List<ManagerPacket.Weapon> weapons() {
        ManagerPacket.Channel c = channel();
        return c == null ? List.of() : c.weapons();
    }

    private ManagerPacket.Weapon weapon() {
        return weapons().stream().filter(w -> w.pos().equals(weapon)).findFirst().orElse(null);
    }

    private List<ManagerPacket.Round> rounds() {
        ManagerPacket.Weapon w = weapon();
        return w == null ? List.of() : w.rounds();
    }

    /** What was chosen may be gone: the first one takes its place. */
    private void choose() {
        if (channel() == null) channel = data.channels().isEmpty() ? null : data.channels().getFirst().pos();
        if (weapon() == null) weapon = weapons().isEmpty() ? null : weapons().getFirst().pos();
    }

    private void select(int column, int row) {
        if (column == CHANNELS) {
            channel = data.channels().get(row).pos();
            weapon = null;
            scroll[WEAPONS] = scroll[ROUNDS] = 0;
        } else if (column == WEAPONS) {
            weapon = weapons().get(row).pos();
            scroll[ROUNDS] = 0;
        } else {
            return;
        }
        choose();
        fillNames(true);
    }

    // --- layout ---

    private int panelWidth() {
        return Math.min(500, width - 16);
    }

    private int columnWidth() {
        return (panelWidth() - 2 * GAP) / 3;
    }

    private int columnLeft(int column) {
        return (width - panelWidth()) / 2 + column * (columnWidth() + GAP);
    }

    /** The preview of a channel's sight stands under the channels of a sight, when the screen is tall enough for it; 0 when not. */
    private int previewHeight() {
        int tall = columnWidth() * 9 / 16;
        return !data.monitor() && height - FOOT - TOP - tall - 4 >= 4 * ROW ? tall : 0;
    }

    private int visibleRows(int column) {
        int under = column == CHANNELS && previewHeight() > 0 ? previewHeight() + 4 : 0;
        return Math.max(1, (height - FOOT - TOP - under) / ROW);
    }

    private int size(int column) {
        return column == CHANNELS ? data.channels().size() : column == WEAPONS ? weapons().size() : rounds().size();
    }

    private int columnAt(double x) {
        for (int c = 0; c < 3; c++) if (x >= columnLeft(c) && x < columnLeft(c) + columnWidth()) return c;
        return -1;
    }

    /** The row of the list under the mouse, below 0 for none. */
    private int rowAt(int column, double y) {
        if (column < 0 || y < TOP) return -1;
        int shown = (int) ((y - TOP) / ROW);
        int row = shown + scroll[column];
        return shown < visibleRows(column) && row < size(column) ? row : -1;
    }

    @Override
    protected void init() {
        int y = height - 24;
        int w = columnWidth();
        channelName = nameBox(channelName, columnLeft(CHANNELS), y, w);
        weaponName = nameBox(weaponName, columnLeft(WEAPONS), y, w);
        channelSettings = addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.manager.channel_settings"),
                b -> edit(Op.CHANNEL_SETTINGS, ItemStack.EMPTY, 0, "")).bounds(columnLeft(ROUNDS), y - 1, w, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.manager." + (data.monitor() ? "monitor_settings" : "sight_settings")),
                b -> edit(Op.SIGHT_SETTINGS, ItemStack.EMPTY, 0, "")).bounds(columnLeft(ROUNDS), 5, w, 18).build());
        fillNames(false);
    }

    private EditBox nameBox(EditBox before, int x, int y, int w) {
        EditBox box = new EditBox(font, x + 1, y, w - 2, 16, Component.translatable("optics.modernarsenal.manager.name"));
        box.setMaxLength(OpticsModuleBlockEntity.MAX_NAME);
        if (before != null) box.setValue(before.getValue());
        return addRenderableWidget(box);
    }

    /** The names as the server has them, but not over the one being typed unless {@code all}. */
    private void fillNames(boolean all) {
        if (channelName == null) return;
        ManagerPacket.Channel c = channel();
        ManagerPacket.Weapon w = weapon();
        fill(channelName, c == null || !c.loaded() ? null : c.title(), c == null ? Component.empty() : defaultName(data.channels().indexOf(c), CHANNELS), all);
        fill(weaponName, w == null ? null : w.name(), w == null ? Component.empty() : defaultName(weapons().indexOf(w), WEAPONS), all);
        channelSettings.active = c != null && c.loaded();
    }

    private static void fill(EditBox box, String name, Component hint, boolean all) {
        box.setEditable(name != null);
        box.setHint(hint.copy().withStyle(s -> s.withColor(0x707070)));
        String now = name == null ? "" : name;
        if ((all || !box.isFocused()) && !box.getValue().equals(now)) {
            box.setValue(now);
            // the box keeps its old scroll: from the start again, so the end of the name fills it
            box.moveCursorToStart(false);
            box.moveCursorToEnd(false);
        }
    }

    private static Component defaultName(int index, int column) {
        return Component.translatable(column == CHANNELS ? "optics.modernarsenal.ui.station" : "optics.modernarsenal.weapon_default", index + 1);
    }

    // --- edits ---

    private void edit(Op op, ItemStack round, int to, String name) {
        PacketDistributor.sendToServer(new ManagerEditPacket(op, data.sight(), channel == null ? BlockPos.ZERO : channel,
                weapon == null ? BlockPos.ZERO : weapon, round, to, name));
    }

    /** Sends the names typed and not sent yet. */
    private void commit() {
        ManagerPacket.Channel c = channel();
        ManagerPacket.Weapon w = weapon();
        if (c != null && c.loaded() && !channelName.getValue().strip().equals(c.title())) edit(Op.NAME_CHANNEL, ItemStack.EMPTY, 0, channelName.getValue());
        if (w != null && !weaponName.getValue().strip().equals(w.name())) edit(Op.NAME_WEAPON, ItemStack.EMPTY, 0, weaponName.getValue());
    }

    private void move(int column, int from, int to) {
        if (to < 0 || to >= size(column) || to == from) return;
        if (column == ROUNDS) {
            edit(Op.MOVE_ROUND, rounds().get(from).stack(), to, "");
            return;
        }
        select(column, from);
        edit(column == CHANNELS ? Op.MOVE_CHANNEL : Op.MOVE_WEAPON, ItemStack.EMPTY, to, "");
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        commit();
        if (super.mouseClicked(x, y, button)) return true;
        setFocused(null);
        int column = columnAt(x);
        int row = rowAt(column, y);
        if (button != 0 || row < 0) return false;
        double fromRight = columnLeft(column) + columnWidth() - x;
        if (fromRight <= ARROW) {
            move(column, row, row + 1);
        } else if (fromRight <= 2 * ARROW) {
            move(column, row, row - 1);
        } else {
            select(column, row);
            dragColumn = column;
            dragRow = row;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && dragColumn >= 0) {
            int column = dragColumn;
            dragColumn = -1;
            int to = rowAt(column, y);
            if (columnAt(x) == column && to >= 0 && dragRow < size(column)) move(column, dragRow, to);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int column = columnAt(x);
        if (column < 0) return false;
        scroll[column] = Math.max(0, Math.min(scroll[column] - (int) Math.signum(dy), size(column) - visibleRows(column)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() instanceof EditBox) {
            commit();
            setFocused(null);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** The counts of the rounds move: the open manager asks again twice a second. */
    @Override
    public void tick() {
        if (++ticks % REFRESH_TICKS == 0) edit(Op.REFRESH, ItemStack.EMPTY, 0, "");
    }

    @Override
    public void removed() {
        commit();
    }

    // --- drawing ---

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, title, columnLeft(CHANNELS), 10, 0xFFFFFF);
        int hoverColumn = columnAt(mouseX);
        int hoverRow = rowAt(hoverColumn, mouseY);
        for (int c = 0; c < 3; c++) {
            int x = columnLeft(c);
            g.drawString(font, Component.translatable("optics.modernarsenal.manager." + COLUMNS[c]), x, TOP - 13, 0xC0C0C0);
            g.fill(x, TOP - 3, x + columnWidth(), TOP - 2, 0x60FFFFFF);
            scroll[c] = Math.max(0, Math.min(scroll[c], size(c) - visibleRows(c)));
            if (size(c) == 0) {
                g.drawWordWrap(font, empty(c), x, TOP + 4, columnWidth(), 0x909090);
                continue;
            }
            for (int row = scroll[c]; row < Math.min(size(c), scroll[c] + visibleRows(c)); row++) row(g, c, row, c == hoverColumn && row == hoverRow, mouseX);
            if (dragColumn == c && hoverColumn == c && hoverRow >= 0 && hoverRow != dragRow) {
                int y = TOP + (hoverRow - scroll[c] + (hoverRow > dragRow ? 1 : 0)) * ROW - 2;
                g.fill(x, y, x + columnWidth(), y + 2, 0xFFFFD060);
            }
        }
        preview(g, hoverColumn == CHANNELS && hoverRow >= 0 ? data.channels().get(hoverRow).pos() : channel);
        int label = height - 36;
        g.drawString(font, Component.translatable("optics.modernarsenal.manager.channel_name"), columnLeft(CHANNELS), label, 0xA0A0A0);
        g.drawString(font, Component.translatable("optics.modernarsenal.manager.weapon_name"), columnLeft(WEAPONS), label, 0xA0A0A0);
        if (dragColumn >= 0) return;
        if (hoverColumn >= 0 && mouseY >= TOP - 15 && mouseY < TOP - 2) {
            g.renderTooltip(font, font.split(Component.translatable("optics.modernarsenal.manager." + COLUMNS[hoverColumn] + ".tooltip"), 200), mouseX, mouseY);
        } else if (hoverRow >= 0) {
            g.renderTooltip(font, font.split(about(hoverColumn, hoverRow), 200), mouseX, mouseY);
        }
    }

    private void preview(GuiGraphics g, BlockPos of) {
        int h = previewHeight(), w = columnWidth();
        if (h == 0 || of == null || !(minecraft.level.getBlockEntity(of) instanceof OpticsModuleBlockEntity m)) return;
        int x = columnLeft(CHANNELS), y = height - FOOT - h + 6;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        boolean thermal = m.thermalOnly();
        SightOverlay.preview(g, m.reticle(thermal), SightSession.link(m, thermal), thermal ? m.thermalPalette() : null, 0, x, y, w, h);
    }

    private void row(GuiGraphics g, int column, int row, boolean hovered, int mouseX) {
        int x = columnLeft(column), y = TOP + (row - scroll[column]) * ROW, right = x + columnWidth();
        boolean chosen = column == CHANNELS ? data.channels().get(row).pos().equals(channel)
                : column == WEAPONS && weapons().get(row).pos().equals(weapon);
        g.fill(x, y, right, y + ROW - 2, chosen ? 0xC0355A3A : hovered ? 0xA0484848 : 0x80202020);
        String number = column == ROUNDS && row >= LoaderView.MAX ? "·" : String.valueOf(row + 1);
        g.drawString(font, number, x + 4, y + 4, 0xFFD060);
        int text = x + 18, end = right - (hovered ? 2 * ARROW + 2 : 4);
        if (column == ROUNDS) {
            ManagerPacket.Round round = rounds().get(row);
            g.renderItem(round.stack(), text - 2, y);
            text += 17;
            if (!hovered) {
                String count = "×" + round.count();
                end -= font.width(count) + 3;
                g.drawString(font, count, end + 3, y + 4, round.count() > 0 ? 0xA0A0A0 : 0xFF6060);
            }
        }
        g.drawString(font, fit(name(column, row).getString(), end - text), text, y + 4, chosen ? 0xFFFFFF : 0xE0E0E0);
        if (!hovered) return;
        arrow(g, "▲", right - 2 * ARROW, y, row > 0, mouseX);
        arrow(g, "▼", right - ARROW, y, row < size(column) - 1, mouseX);
    }

    private void arrow(GuiGraphics g, String sign, int x, int y, boolean on, int mouseX) {
        g.drawString(font, sign, x + 2, y + 4, !on ? 0x606060 : mouseX >= x && mouseX < x + ARROW ? 0xFFD060 : 0xFFFFFF);
    }

    private Component name(int column, int row) {
        if (column == ROUNDS) return rounds().get(row).stack().getHoverName();
        String name = column == CHANNELS ? data.channels().get(row).title() : weapons().get(row).name();
        return name.isEmpty() ? defaultName(row, column) : Component.literal(name);
    }

    /** The row in full: the name may be cut, and the block tells one unnamed gun from another. */
    private Component about(int column, int row) {
        if (column == ROUNDS) return name(column, row);
        BlockPos pos = column == CHANNELS ? data.channels().get(row).pos() : weapons().get(row).pos();
        Component what = column == CHANNELS ? Component.literal(data.channels().get(row).device()) : Component.translatable(weapons().get(row).block());
        return Component.empty().append(name(column, row)).append("\n").append(what).append("\n" + pos.toShortString());
    }

    private Component empty(int column) {
        ManagerPacket.Channel c = channel();
        ManagerPacket.Weapon w = weapon();
        String key = column == CHANNELS ? "no_channels" : column == WEAPONS ? c != null && !c.loaded() ? "not_loaded" : "no_weapons"
                : w != null && !w.arms() ? "no_arms" : "no_rounds";
        return column != CHANNELS && c == null || column == ROUNDS && w == null ? Component.empty()
                : Component.translatable("optics.modernarsenal.manager." + key);
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
