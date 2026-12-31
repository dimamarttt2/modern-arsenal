package dev.modernarsenal.settings.client;

import com.verr1.synaxis.foundation.blockentity.NetworkBlockEntityAccess;
import com.verr1.synaxis.foundation.command.CommandKey;
import com.verr1.synaxis.foundation.network.SynaxisPackets;
import com.verr1.synaxis.foundation.state.SyncTarget;
import com.verr1.synaxis.foundation.ui.OptionSet;
import com.verr1.synaxis.foundation.ui.UiActionElement;
import com.verr1.synaxis.foundation.ui.UiElementDef;
import com.verr1.synaxis.foundation.ui.UiFieldElement;
import com.verr1.synaxis.foundation.ui.UiGroup;
import com.verr1.synaxis.foundation.ui.UiPage;
import com.verr1.synaxis.foundation.ui.UiSchema;
import com.verr1.synaxis.foundation.ui.Unit;
import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.client.ChairButtonScreen;
import dev.modernarsenal.optics.client.ChairMuteScreen;
import dev.modernarsenal.optics.client.ManagerScreen;
import dev.modernarsenal.optics.client.SightPickerScreen;
import dev.modernarsenal.optics.client.SightPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The settings of a block of ours, drawn from its Synaxis schema: pages on the left, scrolled rows on the right, what
 * the row under the mouse does at the bottom.
 */
public final class SettingsScreen extends Screen {

    private static final int ROW = 20, GROUP = 18, HEADER = 26, TABS = 104, TAB = 18, PAD = 8, LINE = 10;
    private static final int BROWSE = 18;
    private static final int PREVIEW_W = 170, PREVIEW_H = 96, PREVIEW = PREVIEW_H + 4;
    private static final int CONTROL = 170, BOX = 46, UNIT = 26, SWITCH = 22, LIST_ROW = 13, LIST_ROWS = 12;
    private static final int REFRESH_TICKS = 5;
    /** An edit stands against older answers of the server for this long, ticks. */
    private static final int HOLD = 20;
    private static final int TEXT = 0xE0E0E0, DIM = 0xA0A0A0, ACCENT = 0xFFD060, FIELD = 0xFF101010, GREEN = 0xFF4E8A57;

    private final BlockPos pos;
    private final Screen parent;
    private List<UiPage> pages = List.of();
    private String structure = "";
    private int page;
    private int scroll;
    private final List<Row> rows = new ArrayList<>();
    private int helpLines;
    /** The number whose slider is held. */
    private NumberRow dragged;
    private boolean draggingBar;
    private OptionList list;
    private int ticks;
    /** Something was sent: the server's answer is still to be asked for. */
    private boolean sent;

    private SettingsScreen(BlockPos pos, Screen parent) {
        super(Minecraft.getInstance().level.getBlockState(pos).getBlock().getName());
        this.pos = pos;
        this.parent = parent;
    }

    public static void show(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(pos) instanceof NetworkBlockEntityAccess)) return;
        mc.setScreen(new SettingsScreen(pos, mc.screen instanceof ManagerScreen manager ? manager : null));
    }

    private Optional<NetworkBlockEntityAccess> block() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof NetworkBlockEntityAccess access
                ? Optional.of(access) : Optional.empty();
    }

    // --- structure ---

    @Override
    protected void init() {
        list = null;
        structure = "";
        refresh();
        SynaxisPackets.requestStateSnapshot(pos, SyncTarget.UI);
    }

    /** The pages follow the block: a cannon linked or a part put on a mount changes them while the screen is open. */
    private void refresh() {
        UiSchema schema = block().map(NetworkBlockEntityAccess::uiSchema).orElse(UiSchema.EMPTY);
        String now = describe(schema);
        if (now.equals(structure)) return;
        structure = now;
        String open = page < pages.size() ? pages.get(page).name() : "";
        pages = schema.pages();
        page = 0;
        for (int i = 0; i < pages.size(); i++) if (pages.get(i).name().equals(open)) page = i;
        fillRows();
    }

    private static String describe(UiSchema schema) {
        StringBuilder out = new StringBuilder();
        for (UiPage p : schema.pages()) {
            out.append(p.name()).append(p.label().getString());
            for (UiGroup g : p.groups()) for (UiElementDef e : g.elements()) {
                out.append('|').append(e.id()).append(e.label().getString());
                if (e instanceof UiFieldElement f) f.options().ifPresent(o -> out.append(o.values()));
            }
        }
        return out.toString();
    }

    private void fillRows() {
        rows.clear();
        setFocused(null);
        list = null;
        dragged = null;
        helpLines = 0;
        for (UiPage p : pages) for (UiGroup g : p.groups()) for (UiElementDef e : g.elements()) {
            helpLines = Math.max(helpLines, help(e).size());
        }
        if (page >= pages.size()) return;
        for (UiGroup group : pages.get(page).groups()) {
            if (group.elements().isEmpty()) continue;
            rows.add(new GroupRow(group.label()));
            for (UiElementDef e : group.elements()) {
                rows.add(row(e));
                if (isSight(e)) rows.add(new PreviewRow((OptionRow) rows.getLast()));
            }
        }
    }

    private Row row(UiElementDef element) {
        if (element instanceof UiActionElement action) return new ActionRow(action);
        UiFieldElement field = (UiFieldElement) element;
        return switch (field.type()) {
            case TEXT -> field.id().equals("chair_ignore") ? new MuteRow(field) : new TextRow(field);
            case NUMBER -> new NumberRow(field);
            case TOGGLE -> new ToggleRow(field);
            case OPTION -> new OptionRow(field, field.options().orElseThrow());
            default -> new ValueRow(field);
        };
    }

    private static boolean isSight(UiElementDef e) {
        return e instanceof UiFieldElement f && f.options().isPresent() && (e.id().equals("reticle") || e.id().equals("thermal_reticle"));
    }

    /** A setting that names a control chair button, or none. */
    private static boolean isButton(UiElementDef e) {
        return e instanceof UiFieldElement f && f.options().isPresent() && e.id().contains("button")
                && f.options().get().values().getFirst() instanceof Integer first && first == -1;
    }

    private String customSight(boolean thermal) {
        return minecraft.level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity m ? m.customSight(thermal) : "";
    }

    /** The palette of the picture a sight setting is for: the thermal row's or a thermal-only channel's, else null. */
    private ThermalPalette palette(String id) {
        OpticsModuleBlockEntity m = minecraft.level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity o ? o : null;
        if (!id.equals("thermal_reticle") && (m == null || !m.thermalOnly())) return null;
        // the palette's row holds a choice before the block has it
        for (Row row : rows) {
            if (row instanceof OptionRow option && option.field.id().equals("thermal_palette") && option.value() instanceof Integer i) {
                return ThermalPalette.of(i);
            }
        }
        return m == null ? ThermalPalette.WHITE_HOT : m.thermalPalette();
    }

    private void openPage(int index) {
        commit();
        page = index;
        scroll = 0;
        fillRows();
    }

    private List<FormattedCharSequence> help(UiElementDef element) {
        Component text = element.valueTooltip().or(element::labelTooltip).or(element::tooltip).orElse(null);
        return text == null ? List.of() : font.split(text, panelWidth() - 2 * PAD);
    }

    // --- layout ---

    private int panelWidth() {
        return Math.min(pages.size() > 1 ? 460 : 350, width - 16);
    }

    private int panelHeight() {
        int tallest = pages.size() * TAB;
        for (UiPage p : pages) tallest = Math.max(tallest, contentHeight(p));
        return Math.min(HEADER + tallest + 2 * PAD + helpHeight(), height - 16);
    }

    private static int contentHeight(UiPage page) {
        return page.groups().stream().filter(g -> !g.elements().isEmpty()).mapToInt(g -> GROUP + g.elements().size() * ROW
                + (int) g.elements().stream().filter(SettingsScreen::isSight).count() * PREVIEW).sum();
    }

    private int helpHeight() {
        return helpLines == 0 ? 0 : helpLines * LINE + PAD;
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    private int top() {
        return (height - panelHeight()) / 2;
    }

    private int contentLeft() {
        return left() + PAD + (pages.size() > 1 ? TABS + PAD : 0);
    }

    private int contentRight() {
        return left() + panelWidth() - PAD - 6;
    }

    private int contentTop() {
        return top() + HEADER + PAD;
    }

    private int contentBottom() {
        return top() + panelHeight() - PAD - helpHeight();
    }

    private int maxScroll() {
        return Math.max(0, rows.stream().mapToInt(Row::height).sum() - (contentBottom() - contentTop()));
    }

    private void place() {
        scroll = Mth.clamp(scroll, 0, maxScroll());
        int y = contentTop() - scroll;
        for (Row row : rows) {
            row.y = y;
            y += row.height();
        }
    }

    private Row rowAt(double x, double y) {
        if (x < contentLeft() || x >= contentRight() || y < contentTop() || y >= contentBottom()) return null;
        for (Row row : rows) if (y >= row.y && y < row.y + row.height()) return row;
        return null;
    }

    // --- values ---

    private Object read(UiFieldElement field) {
        return block().<Object>map(b -> b.getState(field.key())).orElse(field.key().fallback());
    }

    @SuppressWarnings("unchecked")
    private void send(CommandKey<?> command, Object value) {
        if (minecraft.level == null) return;
        SynaxisPackets.sendCommand(pos, (CommandKey<Object>) command, value, minecraft.level.registryAccess());
        sent = true;
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private void commit() {
        rows.forEach(Row::commit);
    }

    @Override
    public void tick() {
        if (block().isEmpty()) {
            minecraft.setScreen(null);
            return;
        }
        rows.forEach(Row::tick);
        if (++ticks % REFRESH_TICKS != 0) return;
        // every answer sets all the settings anew, which stops a gun turning: asked for only when something may differ
        if (dragged == null && (sent || rows.stream().anyMatch(Row::live))) {
            sent = false;
            SynaxisPackets.requestStateSnapshot(pos, SyncTarget.UI);
        }
        if (getFocused() == null && dragged == null && list == null) refresh();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        commit();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // --- input ---

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (list != null) {
            list.click(x, y);
            return true;
        }
        commit();
        setFocused(null);
        if (button != 0) return false;
        place();
        if (pages.size() > 1 && x >= left() + PAD && x < left() + PAD + TABS && y >= contentTop()) {
            int tab = (int) (y - contentTop()) / TAB;
            if (tab < pages.size() && tab != page) {
                click();
                openPage(tab);
            }
            return true;
        }
        if (maxScroll() > 0 && x >= contentRight() && x < left() + panelWidth() && y >= contentTop() && y < contentBottom()) {
            draggingBar = true;
            dragBar(y);
            return true;
        }
        Row row = rowAt(x, y);
        if (row != null) row.click(x, y);
        return row != null;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingBar) dragBar(y);
        else if (dragged != null) dragged.slide(x);
        else if (getFocused() instanceof EditBox box) return box.mouseDragged(x, y, button, dx, dy);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        draggingBar = false;
        if (dragged != null) dragged.flush();
        dragged = null;
        return true;
    }

    private void dragBar(double y) {
        double shown = contentBottom() - contentTop(), bar = barHeight();
        scroll = (int) Math.round(Mth.clamp((y - contentTop() - bar / 2) / (shown - bar), 0, 1) * maxScroll());
    }

    private int barHeight() {
        int shown = contentBottom() - contentTop();
        return Math.max(16, shown * shown / (shown + maxScroll()));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (list != null) list.scroll(dy);
        else scroll -= (int) Math.signum(dy) * ROW;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (list != null && key == GLFW.GLFW_KEY_ESCAPE) {
            list = null;
            return true;
        }
        if (getFocused() instanceof EditBox box && key != GLFW.GLFW_KEY_ESCAPE) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_TAB) {
                commit();
                setFocused(null);
            } else {
                box.keyPressed(key, scanCode, modifiers);
            }
            return true;
        }
        if (minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    // --- drawing ---

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        place();
        int x = left(), y = top(), right = x + panelWidth(), bottom = y + panelHeight();
        g.fill(x - 1, y - 1, right + 1, bottom + 1, 0xFF050505);
        g.fill(x, y, right, bottom, 0xF0202224);
        g.fill(x, y, right, y + HEADER, 0xFF2B2E31);
        g.fill(x, y + HEADER - 1, right, y + HEADER, 0xFF000000 | ACCENT);
        g.renderItem(new ItemStack(minecraft.level.getBlockState(pos).getBlock()), x + PAD, y + 4);
        g.drawString(font, fit(title.getString(), panelWidth() - 24 - 2 * PAD), x + PAD + 22, y + 9, 0xFFFFFF);

        boolean free = list == null;
        if (pages.size() > 1) tabs(g, free ? mouseX : -1, mouseY);
        Row hovered = free && dragged == null ? rowAt(mouseX, mouseY) : dragged;
        g.enableScissor(contentLeft(), contentTop(), contentRight(), contentBottom());
        for (Row row : rows) {
            if (row.y + row.height() <= contentTop() || row.y >= contentBottom()) continue;
            if (row == hovered && !(row instanceof GroupRow)) g.fill(contentLeft(), row.y, contentRight(), row.y + row.height(), 0x18FFFFFF);
            row.draw(g, free ? mouseX : -1, mouseY, partialTick);
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int bar = barHeight(), at = contentTop() + (contentBottom() - contentTop() - bar) * scroll / maxScroll();
            g.fill(contentRight() + 3, contentTop(), contentRight() + 6, contentBottom(), 0x60000000);
            g.fill(contentRight() + 3, at, contentRight() + 6, at + bar, draggingBar ? 0xFF000000 | ACCENT : 0xFF707478);
        }
        if (helpLines > 0) {
            int line = contentBottom() + PAD;
            g.fill(x + PAD, line - 4, right - PAD, line - 3, 0x40FFFFFF);
            if (hovered != null && hovered.element() != null) {
                for (FormattedCharSequence text : help(hovered.element())) {
                    g.drawString(font, text, x + PAD, line, 0xB8B8B8);
                    line += LINE;
                }
            }
        }
        if (list != null) list.draw(g, mouseX, mouseY);
    }

    private void tabs(GuiGraphics g, int mouseX, int mouseY) {
        int x = left() + PAD;
        for (int i = 0; i < pages.size(); i++) {
            int y = contentTop() + i * TAB;
            boolean over = mouseX >= x && mouseX < x + TABS && mouseY >= y && mouseY < y + TAB;
            g.fill(x, y, x + TABS, y + TAB - 2, i == page ? 0xC0355A3A : over ? 0xA0484848 : 0x60101010);
            String label = pages.get(i).label().getString();
            g.drawString(font, fit(label, TABS - 10), x + 5, y + 4, i == page ? 0xFFFFFF : TEXT);
            if (over && font.width(label) > TABS - 10) g.renderTooltip(font, pages.get(i).label(), mouseX, mouseY);
        }
        g.fill(x + TABS + PAD / 2, contentTop(), x + TABS + PAD / 2 + 1, contentBottom(), 0x30FFFFFF);
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }

    private static boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    // --- rows ---

    private abstract class Row {

        int y;

        int height() {
            return ROW;
        }

        UiElementDef element() {
            return null;
        }

        /** Changes by itself. */
        boolean live() {
            return false;
        }

        void tick() {}

        void commit() {}

        void click(double x, double y) {}

        abstract void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick);
    }

    private final class GroupRow extends Row {

        private final Component label;

        GroupRow(Component label) {
            this.label = label;
        }

        @Override
        int height() {
            return GROUP;
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.drawString(font, label, contentLeft() + 2, y + 5, ACCENT);
            g.fill(contentLeft() + font.width(label) + 8, y + 9, contentRight() - 4, y + 10, 0x30FFFFFF);
        }
    }

    private final class ActionRow extends Row {

        private final UiActionElement action;

        ActionRow(UiActionElement action) {
            this.action = action;
        }

        @Override
        UiElementDef element() {
            return action;
        }

        @Override
        void click(double x, double mouseY) {
            action.command().ifPresent(command -> {
                SettingsScreen.this.click();
                send(command, Unit.INSTANCE);
            });
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = contentLeft() + 4, right = contentRight() - 4;
            boolean over = in(mouseX, mouseY, x, y, right - x, ROW);
            g.fill(x, y + 2, right, y + ROW - 2, over ? GREEN : 0xFF3A3E42);
            g.drawCenteredString(font, fit(action.label().getString(), right - x - 8), (x + right) / 2, y + 6, 0xFFFFFF);
        }
    }

    /** A setting: its name on the left; a value just edited holds until the server has it. */
    private class ValueRow extends Row {

        final UiFieldElement field;
        private Object edited;
        private int hold;

        ValueRow(UiFieldElement field) {
            this.field = field;
        }

        @Override
        UiElementDef element() {
            return field;
        }

        @Override
        boolean live() {
            return !editable();
        }

        @Override
        void tick() {
            if (hold > 0) hold--;
        }

        Object value() {
            return hold > 0 ? edited : read(field);
        }

        boolean editable() {
            return field.command().isPresent();
        }

        void keep(Object value) {
            edited = value;
            hold = HOLD;
        }

        void set(Object value) {
            if (!editable() || Objects.equals(value, value())) return;
            keep(value);
            send(field.command().get(), value);
        }

        int controlLeft() {
            return contentRight() - 4 - Math.min(CONTROL, (contentRight() - contentLeft()) * 3 / 5);
        }

        String shown() {
            Object value = value();
            return field.display().format().filter(f -> value instanceof Number)
                    .map(f -> String.format(Locale.ROOT, f, whole() ? (Object) ((Number) value).doubleValue() : value)).orElse(String.valueOf(value));
        }

        boolean whole() {
            return field.key().fallback() instanceof Integer;
        }

        String unit() {
            return field.display().unit().map(Component::getString).orElse("");
        }

        void label(GuiGraphics g, int end) {
            g.drawString(font, fit(field.label().getString(), end - contentLeft() - 10), contentLeft() + 4, y + 6, TEXT);
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            label(g, controlLeft());
            String text = fit(shown() + (unit().isEmpty() ? "" : " " + unit()), contentRight() - 4 - controlLeft());
            g.drawString(font, text, contentRight() - 4 - font.width(text), y + 6, DIM);
        }
    }

    private final class ToggleRow extends ValueRow {

        ToggleRow(UiFieldElement field) {
            super(field);
        }

        @Override
        void click(double x, double mouseY) {
            SettingsScreen.this.click();
            set(!Boolean.TRUE.equals(value()));
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = contentRight() - 4 - SWITCH;
            boolean on = Boolean.TRUE.equals(value());
            label(g, x);
            g.fill(x, y + 5, x + SWITCH, y + 15, on ? GREEN : 0xFF45484C);
            int knob = on ? x + SWITCH - 10 : x;
            g.fill(knob, y + 4, knob + 10, y + 16, on ? 0xFFFFFFFF : 0xFFA8ACB0);
        }
    }

    private final class OptionRow extends ValueRow {

        private final OptionSet<?> options;

        OptionRow(UiFieldElement field, OptionSet<?> options) {
            super(field);
            this.options = options;
        }

        @SuppressWarnings("unchecked")
        Component name(Object value) {
            return ((OptionSet<Object>) options).label(value);
        }

        @Override
        void click(double x, double mouseY) {
            if (!editable() || x < controlLeft()) return;
            SettingsScreen.this.click();
            if (isSight(field)) pickSight(false);
            else if (isButton(field)) pickButton();
            else list = new OptionList(this);
        }

        @SuppressWarnings("unchecked")
        void pickSight(boolean browse) {
            boolean thermal = field.id().equals("thermal_reticle");
            String id = thermal ? "custom_thermal_sight" : "custom_sight";
            UiFieldElement link = null;
            for (UiPage p : pages) for (UiGroup g : p.groups()) for (UiElementDef e : g.elements()) {
                if (e.id().equals(id)) link = (UiFieldElement) e;
            }
            UiFieldElement own = link;
            minecraft.setScreen(new SightPickerScreen(SettingsScreen.this, field.label(), (List<Integer>) options.values(),
                    (Integer) value(), customSight(thermal), palette(field.id()), this::set,
                    file -> { if (own != null) own.command().ifPresent(command -> send(command, file)); }, browse));
        }

        private void pickButton() {
            Map<Integer, List<String>> used = new HashMap<>();
            for (UiPage p : pages) for (UiGroup g : p.groups()) for (UiElementDef e : g.elements()) {
                if (e != field && isButton(e) && read((UiFieldElement) e) instanceof Integer b && b >= 0) {
                    used.computeIfAbsent(b, k -> new ArrayList<>()).add(e.label().getString());
                }
            }
            minecraft.setScreen(new ChairButtonScreen(SettingsScreen.this, field.label(), (Integer) value(), used, this::set));
        }

        private String chosen() {
            String text = name(value()).getString();
            if (!isButton(field) || !(value() instanceof Integer button)) return text;
            String keys = ChairButtonScreen.keys(button);
            return keys.isEmpty() ? text : text + " — " + keys;
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = controlLeft(), right = contentRight() - 4;
            label(g, x);
            boolean over = in(mouseX, mouseY, x, y, right - x, ROW);
            g.fill(x, y + 2, right, y + ROW - 2, over ? 0xFF50555A : 0xFF3A3E42);
            g.drawString(font, fit(chosen(), right - x - 20), x + 5, y + 6, 0xFFFFFF);
            g.drawString(font, "▼", right - 11, y + 6, over ? ACCENT : DIM);
        }
    }

    /** What the module mutes, chosen in a window of its own. */
    private final class MuteRow extends ValueRow {

        MuteRow(UiFieldElement field) {
            super(field);
        }

        @Override
        void click(double x, double mouseY) {
            if (!editable() || x < controlLeft()) return;
            SettingsScreen.this.click();
            minecraft.setScreen(new ChairMuteScreen(SettingsScreen.this, field.label(), String.valueOf(value()), this::set));
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = controlLeft(), right = contentRight() - 4;
            label(g, x);
            boolean over = in(mouseX, mouseY, x, y, right - x, ROW);
            g.fill(x, y + 2, right, y + ROW - 2, over ? 0xFF50555A : 0xFF3A3E42);
            g.drawString(font, fit(ChairMuteScreen.summary(String.valueOf(value())).getString(), right - x - 20), x + 5, y + 6, 0xFFFFFF);
            g.drawString(font, "▼", right - 11, y + 6, over ? ACCENT : DIM);
        }
    }

    /** The sight chosen in the row above, as the eyepiece shows it; a click opens the choice. */
    private final class PreviewRow extends Row {

        private final OptionRow of;

        PreviewRow(OptionRow of) {
            this.of = of;
        }

        @Override
        int height() {
            return PREVIEW;
        }

        @Override
        UiElementDef element() {
            return of.field;
        }

        private int left() {
            return contentRight() - 4 - PREVIEW_W;
        }

        @Override
        void click(double x, double mouseY) {
            if (!of.editable() || x < left()) return;
            SettingsScreen.this.click();
            of.pickSight(false);
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = left(), top = y + 2;
            boolean over = in(mouseX, mouseY, x, y, PREVIEW_W, PREVIEW);
            g.fill(x - 1, top - 1, x + PREVIEW_W + 1, top + PREVIEW_H + 1, over ? 0xFF000000 | ACCENT : 0xFF000000);
            if (!(of.value() instanceof Integer value)) return;
            boolean thermal = of.field.id().equals("thermal_reticle");
            // the box is cut by the panel's scroll area too
            g.enableScissor(contentLeft(), contentTop(), contentRight(), contentBottom());
            SightPreview.draw(g, value, customSight(thermal), palette(of.field.id()), x, top, PREVIEW_W, PREVIEW_H);
            g.disableScissor();
        }
    }

    /** A setting with a box to type in: sent with Enter or when the box is left. */
    private abstract class BoxRow extends ValueRow {

        final EditBox box;

        BoxRow(UiFieldElement field, int length) {
            super(field);
            box = new EditBox(font, 0, 0, 10, 10, field.label());
            box.setMaxLength(length);
            box.setBordered(false);
            box.setValue(shown());
            box.setEditable(editable());
        }

        abstract int boxLeft();

        abstract int boxRight();

        @Override
        void click(double x, double mouseY) {
            if (!editable() || x < boxLeft() || x >= boxRight()) return;
            setFocused(box);
            box.mouseClicked(x, box.getY() + 2, 0);
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = boxLeft(), right = boxRight();
            if (!box.isFocused() && !box.getValue().equals(shown())) box.setValue(shown());
            g.fill(x, y + 2, right, y + ROW - 2, box.isFocused() ? 0xFF000000 | ACCENT : 0xFF50555A);
            g.fill(x + 1, y + 3, right - 1, y + ROW - 3, FIELD);
            box.setPosition(x + 4, y + 6);
            box.setWidth(right - x - 8);
            // a box not typed into ends where its text ends, filled to the left; only now it knows its width
            if (!box.isFocused()) {
                box.moveCursorToStart(false);
                box.moveCursorToEnd(false);
            }
            box.render(g, mouseX, mouseY, partialTick);
        }
    }

    private final class TextRow extends BoxRow {

        TextRow(UiFieldElement field) {
            super(field, 256);
        }

        @Override
        int boxLeft() {
            return controlLeft();
        }

        /** The link of a sight has a button to the files beside it. */
        private boolean browses() {
            return field.id().equals("custom_sight") || field.id().equals("custom_thermal_sight");
        }

        @Override
        int boxRight() {
            return contentRight() - 4 - (browses() ? BROWSE + 2 : 0);
        }

        @Override
        void click(double x, double mouseY) {
            if (!browses() || x < boxRight()) {
                super.click(x, mouseY);
                return;
            }
            String id = field.id().equals("custom_thermal_sight") ? "thermal_reticle" : "reticle";
            for (Row row : rows) {
                if (row instanceof OptionRow option && option.field.id().equals(id)) {
                    SettingsScreen.this.click();
                    option.pickSight(true);
                    return;
                }
            }
        }

        @Override
        void commit() {
            if (box.isFocused()) set(box.getValue().strip());
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            label(g, controlLeft());
            super.draw(g, mouseX, mouseY, partialTick);
            if (!browses()) return;
            int x = contentRight() - 4 - BROWSE;
            g.fill(x, y + 2, x + BROWSE, y + ROW - 2, in(mouseX, mouseY, x, y, BROWSE, ROW) ? 0xFF50555A : 0xFF3A3E42);
            g.drawCenteredString(font, "…", x + BROWSE / 2, y + 6, 0xFFFFFF);
        }
    }

    private final class NumberRow extends BoxRow {

        private Object slid;

        NumberRow(UiFieldElement field) {
            super(field, 12);
        }

        private boolean ranged() {
            return field.display().min().isPresent() && field.display().max().isPresent();
        }

        private double min() {
            return field.display().min().orElse(-Double.MAX_VALUE);
        }

        private double max() {
            return field.display().max().orElse(Double.MAX_VALUE);
        }

        @Override
        int boxLeft() {
            return boxRight() - BOX;
        }

        @Override
        int boxRight() {
            return contentRight() - 4 - UNIT;
        }

        private int sliderLeft() {
            return controlLeft();
        }

        private int sliderRight() {
            return boxLeft() - 8;
        }

        private Object typed(double value) {
            double v = Mth.clamp(value, min(), max());
            Object like = field.key().fallback();
            if (like instanceof Integer) return (int) Math.round(v);
            if (like instanceof Float) return (float) v;
            return v;
        }

        /** The step of the slider: the last digit the setting shows. */
        private double step() {
            String format = field.display().format().orElse("%.2f");
            int dot = format.indexOf('.');
            return whole() || dot < 0 ? 1 : Math.pow(10, -Character.digit(format.charAt(dot + 1), 10));
        }

        @Override
        void click(double x, double mouseY) {
            if (editable() && ranged() && x >= sliderLeft() - 3 && x <= sliderRight() + 3) {
                dragged = this;
                slide(x);
            } else {
                super.click(x, mouseY);
            }
        }

        void slide(double x) {
            double part = Mth.clamp((x - sliderLeft()) / (sliderRight() - sliderLeft()), 0, 1);
            double step = step();
            slid = typed(Math.round((min() + part * (max() - min())) / step) * step);
            keep(slid);
        }

        /** Sends where the slider stands, once a tick at most. */
        void flush() {
            if (slid == null) return;
            send(field.command().get(), slid);
            keep(slid);
            slid = null;
        }

        @Override
        void tick() {
            super.tick();
            flush();
        }

        @Override
        void commit() {
            if (!box.isFocused() || box.getValue().equals(shown())) return;
            try {
                set(typed(Double.parseDouble(box.getValue().strip().replace(',', '.'))));
            } catch (NumberFormatException ignored) {
            }
        }

        @Override
        void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            label(g, sliderLeft());
            if (ranged()) {
                int from = sliderLeft(), to = sliderRight();
                double value = value() instanceof Number n ? n.doubleValue() : min();
                int at = from + (int) Math.round((to - from) * Mth.clamp((value - min()) / Math.max(1e-9, max() - min()), 0, 1));
                int zero = from + (int) Math.round((to - from) * Mth.clamp(-min() / Math.max(1e-9, max() - min()), 0, 1));
                boolean over = dragged == this || in(mouseX, mouseY, from - 3, y, to - from + 6, ROW);
                g.fill(from, y + 9, to, y + 11, 0xFF101010);
                g.fill(Math.min(zero, at), y + 9, Math.max(zero, at), y + 11, GREEN);
                g.fill(at - 2, y + 5, at + 2, y + 15, over ? 0xFF000000 | ACCENT : 0xFFC0C4C8);
            }
            super.draw(g, mouseX, mouseY, partialTick);
            g.drawString(font, unit(), boxRight() + 3, y + 6, DIM);
        }
    }

    /** The open list of an option, over everything else. */
    private final class OptionList {

        private final OptionRow row;
        private final List<?> values;
        private int first;

        OptionList(OptionRow row) {
            this.row = row;
            values = row.options.values();
            first = Mth.clamp(values.indexOf(row.value()) - shown() / 2, 0, values.size() - shown());
        }

        private int shown() {
            return Math.min(Math.min(LIST_ROWS, values.size()), (height - 12) / LIST_ROW);
        }

        private int left() {
            return row.controlLeft();
        }

        private int right() {
            return contentRight() - 4;
        }

        private int top() {
            int tall = shown() * LIST_ROW + 4, under = row.y + ROW - 2;
            return under + tall <= height - 4 ? under : Math.max(4, Math.min(row.y + 2 - tall, height - 4 - tall));
        }

        private int at(double x, double y) {
            int shown = Mth.floor((y - top() - 2) / LIST_ROW);
            return x >= left() && x < right() && shown >= 0 && shown < shown() ? first + shown : -1;
        }

        void scroll(double dy) {
            first = Mth.clamp(first - (int) Math.signum(dy), 0, values.size() - shown());
        }

        void click(double x, double y) {
            int chosen = at(x, y);
            list = null;
            if (chosen < 0) return;
            SettingsScreen.this.click();
            row.set(values.get(chosen));
        }

        void draw(GuiGraphics g, int mouseX, int mouseY) {
            int x = left(), right = right(), y = top(), bottom = y + shown() * LIST_ROW + 4, over = at(mouseX, mouseY);
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(x - 1, y - 1, right + 1, bottom + 1, 0xFF000000 | ACCENT);
            g.fill(x, y, right, bottom, 0xFF1A1C1E);
            for (int i = 0; i < shown(); i++) {
                Object value = values.get(first + i);
                int line = y + 2 + i * LIST_ROW;
                boolean chosen = value.equals(row.value());
                if (chosen || first + i == over) g.fill(x, line, right, line + LIST_ROW, chosen ? 0xC0355A3A : 0xFF484848);
                g.drawString(font, fit(row.name(value).getString(), right - x - 12), x + 5, line + 3, 0xFFFFFF);
            }
            if (values.size() > shown()) {
                int tall = bottom - y, bar = Math.max(8, tall * shown() / values.size());
                int at = y + (tall - bar) * first / (values.size() - shown());
                g.fill(right - 3, at, right, at + bar, 0xFF909498);
            }
            g.pose().popPose();
        }
    }
}
