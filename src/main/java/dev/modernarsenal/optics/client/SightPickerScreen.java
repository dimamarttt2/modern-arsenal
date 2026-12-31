package dev.modernarsenal.optics.client;

import com.mojang.logging.LogUtils;
import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity.Crew;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The choice of a channel's sight: a searched list on the left, the sight under the mouse or the chosen one drawn on
 * the right as the eyepiece shows it, at each of its magnifications. Its second tab goes through the player's own
 * sight files; a file dropped on the window or chosen in the system's one is copied there. The third takes a link,
 * lists the sights of the file behind it, saves it or keeps the link.
 */
public final class SightPickerScreen extends Screen {

    private static final int ROW = 24, PAD = 8, HEAD = 22, LINE = 10, TEXT = 0xE0E0E0, DIM = 0x909090, ACCENT = 0xFFD060;

    /** @param value what the setting takes; @param link the file that draws a linked sight; @param folder one to open */
    private record Entry(int value, SightReticle reticle, String link, String name, String vehicles, Component group,
                         String folder) {}

    private final Screen parent;
    /** The palette of a thermal picture, null for a day one. */
    private final ThermalPalette palette;
    private final int current;
    private final IntConsumer choose;
    private final String custom;
    private final Consumer<String> chooseFile;
    private enum Tab { SIGHTS, FILES, WEB }

    /** The open tab, and the folder of the player's files. */
    private Tab tab = Tab.SIGHTS;
    private String folder = "";
    /** What is typed in the web tab, the link being opened, and what came of it. */
    private String address = "", opened = "";
    private SightWeb.Download download;
    private List<String> variants = List.of();
    private Component problem;
    private int quiet;
    private boolean saving;
    private List<SightWeb.Link> links = List.of();
    /** The system's window is open; one at a time. */
    private static boolean asking;
    private Button browse, keep, save;
    private final List<Entry> all = new ArrayList<>();
    private final List<Entry> shown = new ArrayList<>();
    private Entry selected;
    private EditBox search;
    private int scroll;
    private int step;
    /** The sight fills the screen. */
    private boolean large;

    /**
     * @param values  the settings' values in their order: a sight's index, past the built-in ones the server's
     * @param custom  the link of the channel's own sight
     * @param chooseFile  takes the link of a file picked
     * @param browse  opens on the files
     */
    public SightPickerScreen(Screen parent, Component title, List<Integer> values, int current, String custom,
                             @Nullable ThermalPalette palette, IntConsumer choose, Consumer<String> chooseFile, boolean browse) {
        super(title);
        this.parent = parent;
        this.palette = palette;
        this.current = current;
        this.choose = choose;
        this.custom = custom;
        this.chooseFile = chooseFile;
        boolean own = current == SightReticle.CUSTOM.ordinal() && !custom.isBlank() && SightFiles.has(custom);
        boolean web = current == SightReticle.CUSTOM.ordinal() && custom.startsWith("https://");
        tab = web ? Tab.WEB : browse || own ? Tab.FILES : Tab.SIGHTS;
        if (own && custom.lastIndexOf('/') > 0) folder = custom.substring(0, custom.lastIndexOf('/'));
        for (int value : values) {
            SightReticle.Linked linked = SightPreview.server(value);
            SightReticle reticle = SightPreview.reticle(value);
            String label = linked != null ? linked.name() : reticle.label().getString();
            int dash = label.indexOf(" — ");
            Component group = Component.translatable("optics.modernarsenal.picker."
                    + (linked != null ? "server" : reticle == SightReticle.CUSTOM ? "own" : reticle.crew().name().toLowerCase(Locale.ROOT)));
            all.add(new Entry(value, reticle, SightPreview.link(value, custom), dash < 0 ? label : label.substring(dash + 3),
                    dash < 0 ? "" : label.substring(0, dash), group, null));
        }
        selected = all.stream().filter(e -> e.value == current).findFirst().orElse(all.getFirst());
    }

    private int panelWidth() {
        return Math.min(620, width - 16);
    }

    private int panelHeight() {
        return Math.min(340, height - 16);
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    private int top() {
        return (height - panelHeight()) / 2;
    }

    private int listWidth() {
        return Math.min(220, panelWidth() * 2 / 5);
    }

    private int listTop() {
        return top() + HEAD + 40 + PAD;
    }

    private int visible() {
        return Math.max(1, (top() + panelHeight() - PAD - listTop()) / ROW);
    }

    private int previewLeft() {
        return left() + listWidth() + 2 * PAD;
    }

    private int previewWidth() {
        return Math.min(left() + panelWidth() - PAD - previewLeft(), (panelHeight() - HEAD - (tab == Tab.SIGHTS ? 70 : 92)) * 16 / 9);
    }

    private int previewHeight() {
        return previewWidth() * 9 / 16;
    }

    @Override
    protected void init() {
        String typed = search == null || tab == Tab.WEB ? "" : search.getValue();
        int third = (listWidth() - 4) / 3;
        for (Tab to : Tab.values()) {
            addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.picker." + to.name().toLowerCase(Locale.ROOT)),
                    b -> tab(to)).bounds(left() + PAD + to.ordinal() * (third + 2), top() + HEAD, third, 18).build()).active = tab != to;
        }
        String hint = "optics.modernarsenal.picker." + (tab == Tab.WEB ? "address" : "search");
        search = addRenderableWidget(new EditBox(font, left() + PAD, top() + HEAD + 22, listWidth(), 16, Component.translatable(hint)));
        search.setHint(Component.translatable(hint).withStyle(s -> s.withColor(0x707070)));
        search.setMaxLength(256);
        search.setValue(tab == Tab.WEB ? address : typed);
        search.setResponder(t -> {
            if (tab == Tab.WEB) address = t;
            quiet = 0;
            filter();
        });
        setInitialFocus(search);
        int right = left() + panelWidth() - PAD, y = top() + panelHeight() - PAD - 18;
        addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.picker.choose"), b -> apply())
                .bounds(right - 164, y, 80, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(right - 80, y, 80, 18).build());
        int wide = (right - previewLeft() - 4) / 2, second = previewLeft() + wide + 4;
        if (tab == Tab.FILES) {
            browse = addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.picker.browse"), b -> browse())
                    .bounds(previewLeft(), y - 22, wide, 18).build());
            addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.picker.open_folder"), b -> openFolder())
                    .bounds(second, y - 22, wide, 18).build());
        } else if (tab == Tab.WEB) {
            keep = addRenderableWidget(Button.builder(Component.empty(), b -> keepLink()).bounds(previewLeft(), y - 22, wide, 18).build());
            save = addRenderableWidget(Button.builder(Component.translatable("optics.modernarsenal.picker.download"), b -> saveFile())
                    .bounds(second, y - 22, wide, 18).build());
        }
        buttons();
        filter();
        scroll = Mth.clamp(shown.indexOf(selected) - visible() / 2, 0, Math.max(0, shown.size() - visible()));
    }

    private void tab(Tab to) {
        tab = to;
        search = null;
        rebuildWidgets();
    }

    private void buttons() {
        if (tab == Tab.FILES) browse.active = !asking;
        if (tab != Tab.WEB) return;
        boolean web = selected.folder == null && selected.link.startsWith("https://");
        boolean kept = web && links.stream().anyMatch(l -> l.url().equals(selected.link));
        keep.setMessage(Component.translatable("optics.modernarsenal.picker." + (kept ? "forget" : "keep")));
        keep.active = web;
        save.active = web && !saving;
    }

    /** Selects a file of the player's and opens its folder. */
    private void show(String name) {
        folder = name.lastIndexOf('/') < 0 ? "" : name.substring(0, name.lastIndexOf('/'));
        selected = fileEntry(name);
        step = 0;
        tab(Tab.FILES);
    }

    private void browse() {
        asking = true;
        SightFiles.ask(Component.translatable("optics.modernarsenal.picker.browse_title").getString(),
                Component.translatable("optics.modernarsenal.picker.browse_kinds").getString()).whenComplete((file, failure) -> minecraft.execute(() -> {
            asking = false;
            if (failure != null) {
                LogUtils.getLogger().warn("Cannot open the system's file window", failure);
                failed("optics.modernarsenal.picker.browse_failed", "");
            }
            if (file == null || minecraft.screen != this) return;
            if (!SightFiles.isSight(file)) {
                failed("optics.modernarsenal.picker.not_sight", file.getFileName().toString());
                return;
            }
            String name = file.startsWith(SightFiles.root()) ? SightFiles.link(file) : SightFiles.add(List.of(file), folder);
            if (name == null) failed("optics.modernarsenal.picker.add_failed", file.getFileName().toString());
            else show(name);
        }));
    }

    private void keepLink() {
        String name = selected.vehicles.isEmpty() ? selected.name : selected.vehicles + ": " + selected.name;
        SightWeb.toggle(new SightWeb.Link(name, selected.link));
        filter();
    }

    /** Copies the file behind the selected link into the sights folder. */
    private void saveFile() {
        saving = true;
        String[] link = selected.link.split("\\|", 2);
        CompletableFuture.supplyAsync(() -> {
            try {
                SightWeb.Download got = SightWeb.get(link[0]);
                String name = SightFiles.save(got.name(), got.data(), "");
                // of an unpacked archive, the sight that was looked at
                if (name != null && link.length > 1 && name.endsWith(".blk") && name.contains("/")) {
                    String picked = name.substring(0, name.lastIndexOf('/') + 1) + link[1] + ".blk";
                    if (SightFiles.has(picked)) name = picked;
                }
                return name;
            } catch (IOException e) {
                LogUtils.getLogger().warn("Cannot download {}: {}", link[0], e.getMessage());
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }).thenAccept(name -> minecraft.execute(() -> {
            saving = false;
            if (minecraft.screen != this) return;
            if (name == null) failed("optics.modernarsenal.picker.download_failed", link[0]);
            else show(name);
        }));
    }

    /** A link typed or pasted is opened once it has stood still for a moment. */
    @Override
    public void tick() {
        String link = address.strip();
        if (tab != Tab.WEB || !link.startsWith("https://") || link.equals(opened) || ++quiet < 8) return;
        opened = link;
        download = null;
        problem = null;
        String[] parts = link.split("\\|", 2);
        CompletableFuture.supplyAsync(() -> {
            try {
                SightWeb.Download got = SightWeb.get(parts[0]);
                return Map.entry(got, CustomSights.variants(got.data()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }).whenComplete((got, failure) -> minecraft.execute(() -> {
            if (!link.equals(opened)) return;
            if (failure != null) {
                problem = Component.literal(String.valueOf(failure.getCause() == null ? failure.getMessage() : failure.getCause().getMessage()));
                opened = "";
                quiet = Integer.MIN_VALUE;
            } else {
                download = got.getKey();
                variants = got.getValue();
            }
            if (minecraft.screen != this || tab != Tab.WEB) return;
            filter();
            if (download != null && !shown.isEmpty()) {
                selected = shown.getFirst();
                step = 0;
            }
        }));
    }

    private void failed(String key, String file) {
        SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.translatable(key), Component.literal(file));
    }

    private void openFolder() {
        Path at = SightFiles.root().resolve(folder);
        try {
            Files.createDirectories(at);
        } catch (IOException ignored) {
            // the system says what is wrong when it opens
        }
        // a folder open already would stay behind the game
        if (Util.getPlatform() == Util.OS.WINDOWS) {
            try {
                new ProcessBuilder("explorer.exe", at.toString()).start();
            } catch (IOException e) {
                Util.getPlatform().openPath(at);
            }
        } else Util.getPlatform().openPath(at);
        if (minecraft.getWindow().isFullscreen()) GLFW.glfwIconifyWindow(minecraft.getWindow().getWindow());
    }

    private void filter() {
        String typed = search.getValue().strip().toLowerCase(Locale.ROOT);
        String[] words = typed.split("\\s+");
        shown.clear();
        if (tab == Tab.WEB) links = SightWeb.links();
        List<Entry> from = all;
        if (tab == Tab.WEB) {
            if (typed.startsWith("https://")) {
                // the opened file's sights; nothing until it is here
                if (download == null || !address.strip().equals(opened)) return;
                if (variants.size() < 2) shown.add(webEntry(download.name(), "", download.url()));
                else for (String variant : variants) shown.add(webEntry(variant, download.name(), download.url() + "|" + variant));
                scroll = 0;
                return;
            }
            from = new ArrayList<>();
            for (SightWeb.Link link : links) from.add(webEntry(link.name(), "", link.url()));
            if (custom.startsWith("https://") && from.stream().noneMatch(e -> e.link.equals(custom))) {
                from.add(webEntry(custom.substring(custom.lastIndexOf('/', custom.length() - 2) + 1), "", custom));
            }
        }
        if (tab == Tab.FILES) {
            from = new ArrayList<>();
            if (typed.isEmpty() && !folder.isEmpty()) {
                from.add(folderEntry("..", folder.lastIndexOf('/') < 0 ? "" : folder.substring(0, folder.lastIndexOf('/'))));
            }
            if (typed.isEmpty()) for (String name : SightFiles.folders(folder)) from.add(folderEntry(leaf(name) + "/", name));
            // a search goes through every folder
            for (String name : typed.isEmpty() ? SightFiles.files(folder) : SightFiles.all()) from.add(fileEntry(name));
        }
        for (Entry e : from) {
            String text = (e.name + " " + e.vehicles + " " + e.group.getString() + " " + e.link).toLowerCase(Locale.ROOT);
            boolean fits = true;
            for (String word : words) fits &= text.contains(word);
            if (fits) shown.add(e);
        }
        scroll = 0;
    }

    private static String leaf(String name) {
        return name.substring(name.lastIndexOf('/') + 1);
    }

    private Entry folderEntry(String name, String to) {
        return new Entry(-1, null, "", name, "", Component.translatable("optics.modernarsenal.picker.folder"), to);
    }

    private Entry fileEntry(String name) {
        int slash = name.lastIndexOf('/');
        return new Entry(SightReticle.CUSTOM.ordinal(), SightReticle.CUSTOM, name, leaf(name),
                slash < 0 ? "modernarsenal/sights" : name.substring(0, slash),
                Component.translatable("optics.modernarsenal.picker.own"), null);
    }

    private Entry webEntry(String name, String vehicles, String link) {
        return new Entry(SightReticle.CUSTOM.ordinal(), SightReticle.CUSTOM, link, name, vehicles,
                Component.translatable("optics.modernarsenal.picker.web_group"), null);
    }

    /** Opens a folder entry; false when it is a sight. */
    private boolean enter(Entry entry) {
        if (entry.folder == null) return false;
        folder = entry.folder;
        search.setValue("");
        filter();
        return true;
    }

    /** The one marked as on the channel now. */
    private boolean isCurrent(Entry e) {
        return e.value == current && (tab == Tab.SIGHTS || e.link.equals(custom));
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        String added = SightFiles.add(paths, tab == Tab.FILES ? folder : "");
        if (added != null) show(added);
    }

    private Entry entryAt(double x, double y) {
        if (x < left() + PAD || x >= left() + PAD + listWidth() || y < listTop()) return null;
        int row = (int) ((y - listTop()) / ROW), at = scroll + row;
        return row < visible() && at < shown.size() ? shown.get(at) : null;
    }

    private void apply() {
        if (enter(selected)) return;
        if (selected.folder != null) return;
        if (selected.value == SightReticle.CUSTOM.ordinal() && selected.reticle == SightReticle.CUSTOM
                && !selected.link.isEmpty() && !selected.link.equals(custom)) chooseFile.accept(selected.link);
        if (selected.value != current) choose.accept(selected.value);
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (large) {
            large = false;
            return true;
        }
        Entry entry = entryAt(x, y);
        if (button == 0 && entry != null) {
            if (enter(entry)) return true;
            if (entry.equals(selected)) apply();
            else {
                selected = entry;
                step = 0;
            }
            return true;
        }
        if (button == 0 && x >= previewLeft() && x < previewLeft() + previewWidth() && y >= top() + HEAD
                && y < top() + HEAD + previewHeight()) {
            large = selected.folder == null;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!large && x < previewLeft() - PAD) scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, shown.size() - visible()));
        else step = Math.max(0, step + (int) Math.signum(dy));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (large) {
            if (key == GLFW.GLFW_KEY_ESCAPE) large = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            apply();
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            if (shown.isEmpty()) return true;
            int at = Mth.clamp(shown.indexOf(selected) + (key == GLFW.GLFW_KEY_UP ? -1 : 1), 0, shown.size() - 1);
            selected = shown.get(at);
            step = 0;
            scroll = Mth.clamp(scroll, at - visible() + 1, at);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), right = x + panelWidth(), bottom = y + panelHeight();
        g.fill(x - 1, y - 1, right + 1, bottom + 1, 0xFF050505);
        g.fill(x, y, right, bottom, 0xF0202224);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (large) {
            large(g);
            return;
        }
        buttons();
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, title, left() + PAD, top() + 7, ACCENT);
        Entry hovered = entryAt(mouseX, mouseY);
        for (int row = 0; row < visible() && scroll + row < shown.size(); row++) row(g, shown.get(scroll + row), row, hovered);
        if (hovered != null && hovered.folder != null) hovered = null;
        if (shown.isEmpty()) {
            Component empty = Component.translatable("optics.modernarsenal.picker." + switch (tab) {
                case SIGHTS -> "none";
                case FILES -> "no_files";
                case WEB -> !address.strip().startsWith("https://") ? "no_links" : "loading";
            });
            if (tab == Tab.WEB && problem != null) empty = problem;
            int line = listTop() + 4;
            for (FormattedCharSequence text : font.split(empty, listWidth())) {
                g.drawString(font, text, left() + PAD, line, DIM);
                line += LINE;
            }
        }
        if (shown.size() > visible()) {
            int tall = visible() * ROW, bar = Math.max(12, tall * visible() / shown.size());
            int at = listTop() + (tall - bar) * scroll / (shown.size() - visible());
            g.fill(left() + PAD + listWidth() + 2, at, left() + PAD + listWidth() + 5, at + bar, 0xFF707478);
        }

        Entry entry = hovered != null ? hovered : selected;
        int x = previewLeft(), y = top() + HEAD, w = previewWidth(), h = previewHeight();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        // a folder chosen with the arrows has nothing to draw
        if (entry.folder != null) return;
        SightStyle style = SightOverlay.preview(g, entry.reticle, entry.link, palette, step, x, y, w, h);
        int line = y + h + 6;
        if (style != null) {
            int count = style.steps().size();
            step = Math.min(step, count - 1);
            double zoom = style.step(step).magnification();
            Component zooms = Component.translatable("optics.modernarsenal.picker.zoom",
                    (zoom == Math.rint(zoom) ? String.valueOf((int) zoom) : String.format(Locale.ROOT, "%.1f", zoom)) + "x",
                    step + 1, count);
            g.drawString(font, zooms, x, line, ACCENT);
            line += LINE + 2;
        }
        List<FormattedCharSequence> about = new ArrayList<>(font.split(Component.literal(entry.name), w));
        if (!entry.vehicles.isEmpty()) about.addAll(font.split(Component.literal(entry.vehicles), w));
        about.addAll(font.split(entry.group, w));
        for (FormattedCharSequence text : about) {
            if (line > top() + panelHeight() - PAD - (tab == Tab.SIGHTS ? 30 : 52)) break;
            g.drawString(font, text, x, line, TEXT);
            line += LINE;
        }
    }

    private void large(GuiGraphics g) {
        int w = Math.min(width, height * 16 / 9), h = w * 9 / 16;
        g.fill(0, 0, width, height, 0xFF000000);
        SightStyle style = SightOverlay.preview(g, selected.reticle, selected.link, palette, step, (width - w) / 2, (height - h) / 2, w, h);
        if (style != null) step = Math.min(step, style.steps().size() - 1);
        g.drawString(font, Component.translatable("optics.modernarsenal.picker.back"), 6, 6, ACCENT);
    }

    private void row(GuiGraphics g, Entry e, int row, Entry hovered) {
        int x = left() + PAD, y = listTop() + row * ROW, right = x + listWidth();
        g.fill(x, y, right, y + ROW - 2, e.equals(selected) ? 0xC0355A3A : e.equals(hovered) ? 0xA0484848 : 0x80101010);
        if (isCurrent(e)) g.fill(x, y, x + 2, y + ROW - 2, 0xFF000000 | ACCENT);
        g.drawString(font, fit(e.name, right - x - 8), x + 5, y + 3, 0xFFFFFF);
        String under = e.vehicles.isEmpty() ? e.group.getString() : e.vehicles;
        g.drawString(font, fit(under, right - x - 8), x + 5, y + 13, DIM);
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
    }
}
