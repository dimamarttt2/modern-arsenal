package dev.modernarsenal.weapons.navy.client;

import com.mojang.math.Axis;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.util.Mth;
import dev.modernarsenal.optics.block.Readiness;
import dev.modernarsenal.optics.loader.LoaderView;
import dev.modernarsenal.weapons.navy.MonitorAsk;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity.Filter;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity.Kind;
import dev.modernarsenal.weapons.navy.MonitorView;
import dev.modernarsenal.weapons.navy.RadarBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** A monitor's picture and its keys, the same on the glass and in the window: drawn to any size, touched at a point of it. */
final class Console {

    private static final String KEY = "screen.modernarsenal.monitor.";
    private static final int BACK = 0xFF07110F, PANE = 0xFF0B1A17, EDGE = 0xFF35685A, GRID = 0xFF1D433A, DIM = 0xFF7DA79A, TEXT = 0xFFCDF5E6,
            WARN = 0xFFFF7A5A, FRIEND = 0xFF6BE07A;
    private static final int LINE = 10, ROW = 21, CELL = 38;
    /** A vehicle narrower than this on the picture is a point, units. */
    private static final int LEAST_SHAPE = 2;
    /** A pane beside the scope from this width, more than one line of words from this height. */
    private static final int PANE_LEAST = 90, WORDS_LEAST = 200;

    /** {@code act} null is the screen's own: the list of weapons, else the window. */
    record Touch(MonitorAsk.Act act, int arg, String hint, int far) {

        Touch(MonitorAsk.Act act, int arg, String hint) {
            this(act, arg, hint, 0);
        }
    }

    private record Button(int x, int y, int wide, int high, Component text, int colour, boolean lit, Touch touch) {

        private boolean at(double px, double py) {
            return px >= x && px < x + wide && py >= y && py < y + high;
        }
    }

    private record Dot(double x, double y, int id) {}

    private final Scope.Glide glide = new Scope.Glide();
    final Ground ground;
    final Ground.Picture picture = new Ground.Picture();
    /** What the raised corners of a held tablet hide of the picture's top corners, units. */
    int corner;
    /** The map under the scope as last drawn, for a touch of it. */
    private int scopeX, scopeY, scopeR;
    private double scopeEast, scopeSouth;
    private float scopeHeading, scopeRange;
    /** How far the view is dragged off the own vehicle, blocks of the world. */
    private double panEast, panSouth;
    /** Keys, and the lines of the list, which have no face of their own. */
    private final List<Button> buttons = new ArrayList<>(), rows = new ArrayList<>();
    private final List<Dot> dots = new ArrayList<>();
    private MonitorView view;
    /** The height of a key and how far a mark catches the pointer: both larger on the glass, where the crosshair points. */
    private int bar, near;
    /** The list of weapons is open instead of the marks, or of the scope where there is no room beside it. */
    private boolean armory;
    /** The keys seldom wanted are out. */
    private boolean more;

    Console() {
        this(new Ground());
    }

    Console(Ground ground) {
        this.ground = ground;
    }

    void view(MonitorView now) {
        view = now;
    }

    MonitorView view() {
        return view;
    }

    /** What is under a point of the last picture, null for nothing. */
    Touch at(double x, double y) {
        for (List<Button> all : List.of(buttons, rows)) for (Button b : all) if (b.at(x, y)) return b.touch;
        Dot best = null;
        for (Dot d : dots) {
            double far = Math.hypot(d.x - x, d.y - y);
            if (far <= near && (best == null || far < Math.hypot(best.x - x, best.y - y))) best = d;
        }
        return best == null ? land(x, y) : new Touch(MonitorAsk.Act.CHOOSE, best.id, "choose");
    }

    /** A point of the explored land under the scope, to lay the guns on; on the one they are laid on, to let go. */
    private Touch land(double x, double y) {
        double dx = x - scopeX, dy = y - scopeY, far = Math.hypot(dx, dy);
        if (far > scopeR || view.arms().isEmpty() || !view.ground().shown()) return null;
        double bearing = Math.atan2(dx, -dy) + Math.toRadians(scopeHeading), blocks = far / scopeR * scopeRange;
        int east = Mth.floor(scopeEast + Math.sin(bearing) * blocks), south = Mth.floor(scopeSouth - Math.cos(bearing) * blocks);
        if (view.ground().aimed() && Math.hypot(east - view.ground().aimX(), south - view.ground().aimZ()) / scopeRange * scopeR <= 5) {
            return new Touch(MonitorAsk.Act.UNMARK, 0, "unmark");
        }
        return ground.known(east, south) ? new Touch(MonitorAsk.Act.MARK, east, "mark", south) : null;
    }

    /** What a click there does, for whoever points at the glass. */
    Component tell(Touch touch) {
        if (touch.act == MonitorAsk.Act.MARK) {
            return Component.translatable(KEY + "hint.mark", distance((float) Math.hypot(touch.arg - view.ground().x(), touch.far - view.ground().z())));
        }
        if (touch.act == MonitorAsk.Act.CHOOSE) for (MonitorView.Mark m : view.marks()) {
            if (m.id() != touch.arg) continue;
            MutableComponent text = name(m).append("  ").append(where(m));
            return m.kind().target() ? text.append("\n").append(Component.translatable(KEY + (m.id() == view.chosen() ? "release" : "choose"))) : text;
        }
        Component hint = Component.translatable(KEY + "hint." + touch.hint);
        int number = touch.arg % MonitorAsk.WEAPONS;
        if (touch.act != MonitorAsk.Act.ROUND || number == 0) return hint;
        List<LoaderView.Box> boxes = view.arms().stream().filter(a -> a.channel() == touch.arg / MonitorAsk.WEAPONS).map(a -> loader(a).boxes()).findFirst().orElse(List.of());
        if (number > boxes.size()) return hint;
        LoaderView.Box box = boxes.get(number - 1);
        MutableComponent text = box.round().getHoverName().copy().append(" ×" + box.count());
        if (box.queued() > 0) text.append("\n").append(Component.translatable(KEY + "queued", box.queued()));
        return text.append("\n").append(hint);
    }

    /** Whether the touch is done with here, without the server. */
    boolean turn(Touch touch) {
        switch (touch.hint) {
            case "arms" -> armory = !armory;
            case "more" -> more = !more;
            case "hold" -> ground.holds = !ground.holds;
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The scale has not got there yet. */
    boolean zooms() {
        return view != null && glide.zooms(view.range());
    }

    void send(Touch touch) {
        PacketDistributor.sendToServer(new MonitorAsk(view.pos(), touch.act, touch.arg, touch.far));
    }

    /** {@code px} and {@code py} are where it is pointed at, below zero for nowhere; {@code window} leaves the key for one out. */
    void draw(GuiGraphics g, int wide, int high, double px, double py, boolean window) {
        buttons.clear();
        rows.clear();
        dots.clear();
        scopeR = 0;
        Font font = Minecraft.getInstance().font;
        g.fill(0, 0, wide, high, BACK);
        int pane = wide - high >= PANE_LEAST ? wide - high : 0, scope = wide - pane;
        bar = window ? 13 : 19;
        near = window ? 7 : 20;
        // beside the scope the weapons are at hand and the marks are asked for; without room for both it is the other way round
        boolean open = armory != pane > 0 && !view.arms().isEmpty();
        scale(font, scope, window, open);
        int end = high - 2;
        if (pane > 0) {
            g.fill(scope, 0, wide, high, PANE);
            // the keys keep to the bottom, what is read is above them
            int first = buttons.size();
            stations(scope + 4, 0, pane - 8, true);
            keys(scope + 4, 0, pane - 8, true);
            int foot = grid(first, scope + 4, pane - 8, high - 2);
            int y = list(g, font, scope + 4, 4 + corner, pane - 8, foot - 3, open);
            if (open) weapons(g, font, scope + 4, y, pane - 8, foot - 3, px, py);
        } else {
            int lines = high >= WORDS_LEAST ? 3 : 1;
            int y = end = high - lines * LINE - 2 * bar - 2;
            y = stations(2, y, scope - 4, false);
            y = keys(2, y, scope - 4, false);
            words(g, font, 3, y + 1, scope - 6, lines);
        }
        int top = bar + 2, r = Math.min(scope, end - top) / 2 - 2;
        if (open && pane == 0) weapons(g, font, 3, top, scope - 6, end, px, py);
        else scope(g, font, scope / 2, (top + end) / 2, r);
        // without the pane there is room for it only in the corner the scope leaves
        if (!open && pane == 0 && view.ground().mapped()) {
            Component map = Component.translatable(KEY + "map");
            boolean on = view.ground().shown();
            add(1, bar + 1, font.width(map) + 6, map, on ? TEXT : DIM, on, MonitorAsk.Act.MAP, 0, "map");
            if (on) {
                Component extra = Component.translatable(KEY + "more");
                add(1, 2 * bar + 1, font.width(extra) + 6, extra, more ? TEXT : DIM, more, null, 0, "more");
                if (more) {
                    Component wipe = Component.translatable(KEY + "wipe"), hold = Component.translatable(KEY + "hold");
                    add(1, 3 * bar + 1, font.width(wipe) + 6, wipe, TEXT, false, MonitorAsk.Act.WIPE, 0, "wipe");
                    add(1, 4 * bar + 1, font.width(hold) + 6, hold, ground.holds ? TEXT : DIM, ground.holds, null, 0, "hold");
                }
            }
        }
        Touch under = at(px, py);
        for (Button b : buttons) button(g, font, b, b.at(px, py));
        if (px >= 0 && under == null) g.renderOutline((int) px - 1, (int) py - 1, 3, 3, DIM);
        for (Dot d : dots) {
            if (under != null && under.act == MonitorAsk.Act.CHOOSE && under.arg == d.id) g.renderOutline((int) d.x - 6, (int) d.y - 6, 12, 12, DIM);
        }
    }

    private static void button(GuiGraphics g, Font font, Button b, boolean pointed) {
        g.fill(b.x, b.y, b.x + b.wide, b.y + b.high, b.lit ? GRID : PANE);
        g.renderOutline(b.x, b.y, b.wide, b.high, pointed ? TEXT : b.lit ? EDGE : GRID);
        String text = font.plainSubstrByWidth(b.text.getString(), b.wide - 2);
        g.drawString(font, text, b.x + (b.wide - font.width(text) + 1) / 2, b.y + (b.high - 7) / 2, b.colour, false);
    }

    private void add(int x, int y, int wide, Component text, int colour, boolean lit, MonitorAsk.Act act, int arg, String hint) {
        buttons.add(new Button(x, y, wide, bar - 1, text, colour, lit, new Touch(act, arg, hint)));
    }

    /** The scale on the left, the way to the window on the right. */
    private void scale(Font font, int wide, boolean window, boolean open) {
        Component range = distance(view.range());
        int middle = Math.max(font.width(range) + 6, 40);
        add(1 + corner, 1, 13, Component.literal("+"), TEXT, false, MonitorAsk.Act.ZOOM, -1, "closer");
        add(15 + corner, 1, middle, range, view.fitted() ? TEXT : DIM, view.fitted(), MonitorAsk.Act.ZOOM, 0, "fit");
        add(16 + corner + middle, 1, 13, Component.literal("-"), TEXT, false, MonitorAsk.Act.ZOOM, 1,
                view.range() < (view.ground().mapped() ? 2000 : 500) || has(MonitorView.Station.SEARCH, MonitorView.Station.TRACK) ? "farther" : "farthest");
        if (!window) add(wide - 14, 1, 13, Component.literal("□"), TEXT, false, null, 0, "window");
        if (view.arms().isEmpty()) return;
        Component arms = Component.translatable(KEY + "arms", view.ready(), view.guns());
        int room = font.width(arms) + 6;
        add(wide - (window ? 1 : 15) - room, 1, room, arms, view.ready() > 0 ? FRIEND : TEXT, open, null, 0, "arms");
    }

    /** What the channel's loading arms can bring, as the channel itself tells every client. */
    private static LoaderView loader(MonitorView.Arms arms) {
        return Minecraft.getInstance().level != null && Minecraft.getInstance().level.getBlockEntity(arms.module()) instanceof OpticsModuleBlockEntity channel
                ? channel.loader() : LoaderView.NONE;
    }

    /** A key for each kind of round in reach: a touch loads one. Returns where they end. */
    private int rounds(Font font, LoaderView loader, int channel, int x, int y, int wide, int end) {
        int boxes = loader.boxes().size();
        if (boxes == 0 && loader.pending() == 0) return y;
        List<Component> texts = new ArrayList<>();
        int widest = CELL;
        for (int i = 0; i < boxes; i++) {
            LoaderView.Box box = loader.boxes().get(i);
            texts.add(Component.literal(i + 1 + " ").append(box.stats().kind()).append(" ×" + box.count()));
            widest = Math.max(widest, font.width(texts.get(i)) + 4);
        }
        // a key is as wide as the longest label: a cut count reads as a smaller one
        int row = Math.max(1, wide / widest), each = wide / row;
        for (int i = 0; i < boxes; i++) {
            int top = y + i / row * bar;
            if (top + bar > end) return top;
            LoaderView.Box box = loader.boxes().get(i);
            boolean coming = box.queued() > 0 || box.carried();
            add(x + i % row * each, top, each - 1, texts.get(i), coming ? WARN : box.count() > 0 ? TEXT : DIM, coming, MonitorAsk.Act.ROUND,
                    channel * MonitorAsk.WEAPONS + i + 1, "round");
        }
        if (loader.pending() == 0) return y + (boxes + row - 1) / row * bar;
        // the cancel key follows the last round, or takes a row of its own when it does not fit there
        Component off = Component.translatable(KEY + "rounds_off", loader.pending());
        int own = Math.min(wide, font.width(off) + 6), left = boxes % row * each;
        int line = boxes / row;
        if (left + own > wide) {
            left = 0;
            line++;
        }
        int top = y + line * bar;
        if (top + bar > end) return top;
        add(x + left, top, own - 1, off, WARN, false, MonitorAsk.Act.ROUND, channel * MonitorAsk.WEAPONS, "rounds_off");
        return top + bar;
    }

    /** Each channel with its keys, then its weapons and rounds; a touch of one chooses it, in a battery takes it in or out. */
    private void weapons(GuiGraphics g, Font font, int x, int y, int wide, int end, double px, double py) {
        int high = bar - 1, left = view.arms().stream().mapToInt(a -> 1 + a.weapons().size()).sum();
        for (MonitorView.Arms arms : view.arms()) {
            if (y + bar > end) break;
            int keys = x + wide, each = Math.min(40, wide / 5);
            if (!arms.busy()) {
                add(keys -= each, y, each, Component.translatable(KEY + "arm"), arms.armed() ? WARN : DIM, arms.armed(), MonitorAsk.Act.ARM, arms.channel(), "arm");
                add(keys -= each + 1, y, each, Component.translatable(KEY + "drive"), arms.drives() ? TEXT : WARN, arms.drives(), MonitorAsk.Act.DRIVE,
                        arms.channel(), "drive");
                if (arms.several()) {
                    add(keys -= each + 1, y, each, Component.translatable(KEY + "battery"), arms.battery() ? TEXT : DIM, arms.battery(), MonitorAsk.Act.BATTERY,
                            arms.channel(), "battery");
                }
                if (arms.several() && arms.battery()) {
                    Component pause = arms.interval() == 0 ? Component.translatable(KEY + "together")
                            : Component.translatable(KEY + "in_turn", String.format(Locale.ROOT, "%s", arms.interval() / 20f));
                    add(keys -= each + 1, y, each, pause, TEXT, arms.interval() > 0, MonitorAsk.Act.INTERVAL, arms.channel(), "interval");
                }
            }
            String title = arms.busy() ? Component.translatable(KEY + "gunner", arms.title()).getString() : arms.title();
            g.drawString(font, font.plainSubstrByWidth(title, keys - x - 2), x, y + (high - 7) / 2, arms.busy() ? WARN : DIM, false);
            y += bar;
            left--;
            LoaderView loader = loader(arms);
            for (int i = 0; i < arms.weapons().size(); i++) {
                if (y + bar > end) break;
                MonitorView.Weapon w = arms.weapons().get(i);
                Button row = new Button(x, y, wide, high, Component.empty(), 0, false, new Touch(MonitorAsk.Act.WEAPON,
                        arms.channel() * MonitorAsk.WEAPONS + i, switch (w.role()) {
                    case CANNON -> arms.battery() ? "weapon_battery" : "weapon";
                    case ALONG -> "weapon_along";
                    case BUILT_IN -> "weapon_built_in";
                    case OTHER -> "weapon";
                }));
                if (!arms.busy()) rows.add(row);
                boolean on = w.fires() && arms.armed();
                g.fill(x, y, x + wide, y + high, on ? GRID : PANE);
                if (!arms.busy() && row.at(px, py)) g.renderOutline(x, y, wide, high, TEXT);
                if (w.fires()) g.fill(x, y, x + 2, y + high, arms.armed() ? WARN : DIM);
                Component state = w.state() == null ? Component.empty() : w.reach() > 0 ? Component.translatable(KEY + "state.past", w.reach())
                        : Component.translatable(KEY + "state." + w.state().name().toLowerCase(Locale.ROOT));
                int used = font.width(state);
                int colour = w.state() == Readiness.READY ? FRIEND : WARN;
                g.drawString(font, state, x + wide - used - 2, y + (high - 7) / 2, colour, false);
                MutableComponent name = w.name().isEmpty() ? w.block().isEmpty() ? Component.literal("?") : Component.translatable(w.block()) : Component.literal(w.name());
                String count = w.rounds() < 0 ? "" : " ×" + w.rounds();
                if (loader.loaded(i) != null) count += " · " + loader.loaded(i).stats().kind().getString();
                g.drawString(font, font.plainSubstrByWidth(name.getString(), wide - used - 10 - font.width(count)) + count, x + 5, y + (high - 7) / 2,
                        on ? TEXT : DIM, false);
                if (loader.weapon() == i && loader.loading() != null) g.fill(x, y + high - 1, x + Math.round(wide * loader.loading().fill()), y + high, WARN);
                y += bar;
                left--;
            }
            if (!arms.busy()) y = rounds(font, loader, arms.channel(), x, y, wide, end);
        }
        if (left > 0) g.drawString(font, Component.translatable(KEY + "more", left), x, end - 8, DIM, false);
    }

    /** Puts the keys added since {@code first} four to a row, ending at {@code end}. Returns where they start. */
    private int grid(int first, int x, int wide, int end) {
        List<Button> keys = buttons.subList(first, buttons.size());
        int row = Math.max(2, wide / CELL), each = wide / row, top = end - (keys.size() + row - 1) / row * bar;
        for (int i = 0; i < keys.size(); i++) {
            Button k = keys.get(i);
            keys.set(i, new Button(x + i % row * each, top + i / row * bar, each - 1, bar - 1, k.text, k.colour, k.lit, k.touch));
        }
        return top;
    }

    /** In a single row, to be laid out anew beside the scope; a sonar has a second key, to ping by itself. Returns where they end. */
    private int stations(int x, int y, int wide, boolean beside) {
        List<MonitorView.Source> all = view.sources();
        if (all.isEmpty()) return y + bar;
        int most = beside ? 7 : 5;
        int cells = all.stream().limit(most).mapToInt(s -> s.station() == MonitorView.Station.SONAR ? 2 : 1).sum();
        int each = wide / cells, cell = 0;
        for (int i = 0; i < Math.min(all.size(), most); i++) {
            MonitorView.Source s = all.get(i);
            String name = s.station().name().toLowerCase(Locale.ROOT);
            MutableComponent text = Component.translatable(KEY + "station." + name + ".short");
            if (s.pause() > 0) text.append(" " + (s.pause() + 19) / 20);
            boolean sonar = s.station() == MonitorView.Station.SONAR, laser = s.station() == MonitorView.Station.LASER;
            int left = x + cell * each;
            add(left, y, each - 1, text, lit(s) ? TEXT : laser ? DIM : WARN, lit(s), MonitorAsk.Act.STATION, i,
                    s.fault() != null ? "fault." + s.fault().name().toLowerCase(Locale.ROOT) : "station." + name);
            if (sonar) add(left + each, y, each - 1, Component.translatable(KEY + "auto"), s.auto() ? TEXT : DIM, s.auto(), MonitorAsk.Act.PINGING, i, "auto");
            cell += sonar ? 2 : 1;
        }
        return y + bar;
    }

    /** Receivers of lasers always see: their key is for turning onto what they see. */
    private static boolean lit(MonitorView.Source s) {
        return s.station() == MonitorView.Station.LASER ? s.auto() : s.on();
    }

    private static Component fault(MonitorView.Fault fault) {
        return Component.translatable(KEY + "fault." + fault.name().toLowerCase(Locale.ROOT));
    }

    private boolean has(MonitorView.Station... any) {
        return view.sources().stream().anyMatch(s -> List.of(any).contains(s.station()));
    }

    /** What is shown, when there is something to choose from, and what is done with the chosen one. */
    private int keys(int x, int y, int wide, boolean all) {
        List<Button> keys = new ArrayList<>();
        List<MonitorView.Station> stations = view.sources().stream().map(MonitorView.Source::station).toList();
        List<Filter> filters = Stream.of(Filter.values()).filter(f -> f.useful(stations)).toList();
        boolean drawn = view.ground().mapped() && view.ground().shown();
        // a filter left off stays in sight, or what it hides is not missed
        boolean choice = all && more && filters.size() > 1 || filters.stream().anyMatch(f -> !f.in(view.filters()));
        for (Filter f : choice ? filters : List.<Filter>of()) {
            boolean on = f.in(view.filters());
            String name = "filter." + f.name().toLowerCase(Locale.ROOT);
            keys.add(key(name, on ? TEXT : DIM, on, MonitorAsk.Act.FILTER, f.ordinal()));
        }
        if (all && view.ground().mapped()) keys.add(key("map", view.ground().shown() ? TEXT : DIM, view.ground().shown(), MonitorAsk.Act.MAP, 0));
        if (all && (drawn || filters.size() > 1)) keys.add(key("more", more ? TEXT : DIM, more, null, 0));
        if (all && more && drawn) {
            keys.add(key("wipe", TEXT, false, MonitorAsk.Act.WIPE, 0));
            keys.add(key("hold", ground.holds ? TEXT : DIM, ground.holds, null, 0));
        }
        if (has(MonitorView.Station.SEARCH, MonitorView.Station.TRACK, MonitorView.Station.SONAR)) {
            boolean friend = view.marks().stream().anyMatch(m -> m.id() == view.chosen() && m.friend());
            keys.add(key("nearest", view.auto() ? TEXT : DIM, view.auto(), MonitorAsk.Act.AUTO, 0));
            if (view.chosen() != 0) keys.add(key(friend ? "unfriend" : "friend", FRIEND, friend, MonitorAsk.Act.FRIEND, 0));
        }
        if (view.guns() > 0 && laid()) keys.add(key("fire", view.ready() > 0 ? WARN : DIM, view.ready() > 0, MonitorAsk.Act.FIRE, 0));
        if (keys.isEmpty()) return y;
        int row = Math.min(keys.size(), wide >= 200 ? 6 : 3), each = wide / row;
        for (int i = 0; i < keys.size(); i++) {
            Button k = keys.get(i);
            buttons.add(new Button(x + i % row * each, y + i / row * bar, each - 1, bar - 1, k.text, k.colour, k.lit, k.touch));
        }
        return y + (keys.size() + row - 1) / row * bar;
    }

    private static Button key(String name, int colour, boolean lit, MonitorAsk.Act act, int arg) {
        return new Button(0, 0, 0, 0, Component.translatable(KEY + name), colour, lit, new Touch(act, arg, name));
    }

    /** Two lines for each mark, or for the chosen one alone; a touch chooses it. Returns where they end. */
    private int list(GuiGraphics g, Font font, int x, int y, int wide, int end, boolean chosen) {
        if (view.sources().isEmpty()) {
            Component hint = Component.translatable(KEY + "none.hint");
            g.drawWordWrap(font, hint, x, y, wide, DIM);
            return y + font.wordWrapHeight(hint, wide) + 2;
        }
        for (MonitorView.Source s : view.sources()) {
            if (s.fault() == null || y + LINE > end) continue;
            Component line = Component.translatable(KEY + "station." + s.station().name().toLowerCase(Locale.ROOT) + ".short").append(": ").append(fault(s.fault()));
            g.drawString(font, font.plainSubstrByWidth(line.getString(), wide), x, y, WARN, false);
            y += LINE;
        }
        if (spared()) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(KEY + "spared").getString(), wide), x, y, WARN, false);
            y += LINE + 2;
        } else if (laid() && view.guns() > 0) {
            y = status(g, font, x, y, wide);
            y += 2;
        }
        if (view.chosen() != 0 && view.busy() > 0) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(KEY + "busy", view.busy()).getString(), wide), x, y, WARN, false);
            y += LINE + 2;
        }
        for (MonitorView.Mark m : view.marks()) {
            if (chosen && m.id() != view.chosen()) continue;
            if (y + ROW > end) break;
            if (m.id() == view.chosen()) g.fill(x - 2, y - 1, x + wide + 2, y + ROW - 2, GRID);
            int colour = colour(m);
            g.fill(x - 2, y - 1, x, y + ROW - 2, colour);
            g.drawString(font, font.plainSubstrByWidth(name(m).getString(), wide - 4), x + 3, y, colour, false);
            g.drawString(font, font.plainSubstrByWidth(where(m).getString(), wide - 4), x + 3, y + 9, DIM, false);
            rows.add(new Button(x - 2, y - 1, wide + 4, ROW - 1, Component.empty(), 0, false, new Touch(MonitorAsk.Act.CHOOSE, m.id(), "choose")));
            y += ROW;
        }
        return y;
    }

    /** The chosen mark is a friend, and no gun turns to it. */
    private boolean spared() {
        return view.guns() > 0 && view.marks().stream().anyMatch(m -> m.id() == view.chosen() && m.friend());
    }

    /** How many weapons can fire, then what the first of the others waits for. */
    private int status(GuiGraphics g, Font font, int x, int y, int wide) {
        boolean ready = view.ready() > 0;
        if (ready || view.awaits() == null) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(KEY + "ready", view.ready(), view.guns()).getString(), wide), x, y, ready ? FRIEND : DIM, false);
            y += LINE;
        }
        if (view.awaits() != null) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(KEY + "wait." + view.awaits().name().toLowerCase(Locale.ROOT)).getString(), wide), x, y, WARN, false);
            y += LINE;
        }
        return y;
    }

    /** The first marks, a line each. */
    private void words(GuiGraphics g, Font font, int x, int y, int wide, int lines) {
        Component note = spared() ? Component.translatable(KEY + "spared") : view.chosen() != 0 && view.busy() > 0 ? Component.translatable(KEY + "busy", view.busy()) : null;
        if (note != null) {
            g.drawString(font, font.plainSubstrByWidth(note.getString(), wide), x, y, WARN, false);
            y += LINE;
            lines--;
        } else if (laid() && view.guns() > 0 && (lines > 1 || view.ready() == 0)) {
            int end = status(g, font, x, y, wide);
            lines -= (end - y) / LINE;
            y = end;
        }
        for (MonitorView.Mark m : view.marks().stream().limit(Math.max(0, lines)).toList()) {
            g.drawString(font, font.plainSubstrByWidth(name(m).append("  ").append(where(m)).getString(), wide), x, y, colour(m), false);
            y += LINE;
        }
    }

    /** Drags the picture by so much of the glass. */
    /** Loads the round of this number into the channels whose guns fire, as the key under it does. */
    boolean load(int number) {
        boolean asked = false;
        for (MonitorView.Arms arms : view.arms()) {
            if (arms.busy() || !arms.armed() && view.arms().size() > 1 || number > loader(arms).boxes().size()) continue;
            send(new Touch(MonitorAsk.Act.ROUND, arms.channel() * MonitorAsk.WEAPONS + number, "round"));
            asked = true;
        }
        return asked;
    }

    void pan(double dx, double dy) {
        if (scopeR == 0) return;
        double turn = Math.toRadians(scopeHeading), blocks = scopeRange / scopeR;
        panEast -= (dx * Math.cos(turn) - dy * Math.sin(turn)) * blocks;
        panSouth -= (dx * Math.sin(turn) + dy * Math.cos(turn)) * blocks;
    }

    /** Back over the own vehicle. */
    void centre() {
        panEast = panSouth = 0;
    }

    private boolean within(double x, double y, int cx, int cy, int r) {
        return Math.hypot(x - cx, y - cy) <= r;
    }

    private void scope(GuiGraphics g, Font font, int cx, int cy, int r) {
        Minecraft mc = Minecraft.getInstance();
        glide.frame();
        float heading = glide.to(0, view.heading());
        float range = glide.range(view.range());
        boolean panned = panEast != 0 || panSouth != 0;
        // where the own vehicle is on the glass: the middle, unless the picture is dragged
        float bearing = (float) Math.toDegrees(Math.atan2(panEast, -panSouth)) - heading;
        double off = -Math.hypot(panEast, panSouth) / range * r;
        int ox = panned ? Scope.x(cx, bearing, off) : cx, oy = panned ? Scope.y(cy, bearing, off) : cy;
        scopeR = r;
        scopeHeading = heading;
        scopeRange = range;
        if (view.ground().shown()) {
            double[] middle = glide.place(view.ground().x(), view.ground().z(), range);
            scopeEast = middle[0] + panEast;
            scopeSouth = middle[1] + panSouth;
            scopeX = cx;
            scopeY = cy;
            ground.draw(picture, g, cx, cy, r, scopeEast, scopeSouth, heading, range);
            land(g, font, cx, cy, ox, oy, r, heading, range);
        }
        Scope.ring(g, cx, cy, r, EDGE);
        // what is drawn around the own vehicle stays only while it is in the middle
        for (int i = 1; !panned && i <= 4; i++) {
            // the rings keep to their distances while the scale changes
            float at = r * view.range() / range * i / 4;
            if (at > r + 0.5f) break;
            if (at < r - 0.5f) Scope.ring(g, cx, cy, at, GRID);
            if (r >= 70 || i % 2 == 0) g.drawString(font, distance(view.range() * i / 4), cx + 3, cy + Math.round(at) - 9, GRID, false);
        }
        for (int a = 0; a < 360; a += 30) Scope.line(g, cx, cy, a, r * 0.95f, r, EDGE);
        g.drawCenteredString(font, Component.translatable("screen.modernarsenal.sonar.north"), Scope.x(cx, -heading, r - 8), Scope.y(cy, -heading, r - 8) - 4, DIM);
        boolean sweeps = false, sees = view.ground().mapped() && view.ground().shown() || view.sources().size() == 1 && has(MonitorView.Station.LASER);
        for (MonitorView.Source s : view.sources()) {
            sees |= s.on() && s.station() != MonitorView.Station.LASER;
            sweeps |= s.on() && s.station() == MonitorView.Station.SEARCH;
            if (!s.on() || s.station() != MonitorView.Station.TRACK) continue;
            if (!panned) for (int side : new int[]{-1, 1}) Scope.line(g, cx, cy, s.azimuth() + side * RadarBlockEntity.SECTOR, 0, r, GRID);
        }
        if (sweeps && !panned && mc.level != null) {
            double time = mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false);
            for (int i = 0; i < 12; i++) Scope.line(g, cx, cy, RadarBlockEntity.beam(time) - 1.5f * i - heading, 4, r, Scope.fade(TEXT, 0.4f - 0.032f * i));
        }
        // the own vehicle, bow up
        if (within(ox, oy, cx, cy, r - 4)) {
            g.fill(ox - 1, oy - 4, ox + 1, oy + 4, TEXT);
            g.fill(ox - 2, oy - 1, ox + 2, oy + 4, TEXT);
        }
        if (!sees) {
            Component why = view.sources().stream().map(MonitorView.Source::fault).filter(Objects::nonNull).findFirst().map(Console::fault)
                    .orElseGet(() -> Component.translatable(KEY + (view.sources().isEmpty() ? "none" : "silent")));
            g.drawCenteredString(font, why, cx, cy - r / 2, WARN);
        }
        for (MonitorView.Mark m : view.marks()) {
            double far = m.distance() < 0 ? r * 0.7 : r * m.distance() / range;
            if (!panned) mark(g, font, m, cx, cy, r, range, 1);
            else if (m.distance() >= 0 && within(ox + Math.sin(Math.toRadians(m.azimuth())) * far, oy - Math.cos(Math.toRadians(m.azimuth())) * far, cx, cy, r)) {
                mark(g, font, m, ox, oy, r, range, Double.MAX_VALUE);
            }
        }
    }

    /** Warm things and the point the guns are laid on, over the map. */
    private void land(GuiGraphics g, Font font, int cx, int cy, int ox, int oy, int r, float heading, float range) {
        for (MonitorView.Ground.Hot hot : ground.warm(view.ground())) {
            float azimuth = (float) Math.toDegrees(Math.atan2(hot.east(), -hot.south())) - heading;
            double far = Math.hypot(hot.east(), hot.south()) / range * r;
            int x = Scope.x(ox, azimuth, far), y = Scope.y(oy, azimuth, far);
            if (!within(x, y, cx, cy, r)) continue;
            float scale = r / range;
            int colour = Ground.warm(hot.look(), 0.95f);
            if (hot.shape().length > 0 && hot.size() * scale >= LEAST_SHAPE) {
                // what the imager sees of it, pixel by pixel: no sign in its place
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees(-heading));
                // in halves of a block: squares a little over a block wide leave no holes in a turned body
                g.pose().scale(scale / 2, scale / 2, 1);
                for (int i = 0; i + 1 < hot.shape().length; i += 2) {
                    int east = hot.shape()[i], south = hot.shape()[i + 1];
                    g.fill(east, south, east + hot.dot(), south + hot.dot(), colour);
                }
                g.pose().popPose();
                continue;
            }
            // too small to have a shape: as many pixels as it covers of the map, at least one
            int side = Math.max(1, Math.round(hot.size() * scale));
            g.fill(x - side / 2, y - side / 2, x - side / 2 + side, y - side / 2 + side, colour);
        }
        if (!view.ground().aimed()) return;
        double east = view.ground().aimX() - scopeEast, south = view.ground().aimZ() - scopeSouth, blocks = Math.hypot(east, south);
        float azimuth = (float) Math.toDegrees(Math.atan2(east, -south)) - heading;
        double far = Math.min(r, blocks / range * r);
        int x = Scope.x(cx, azimuth, far), y = Scope.y(cy, azimuth, far);
        g.fill(x - 4, y, x + 5, y + 1, WARN);
        g.fill(x, y - 4, x + 1, y + 5, WARN);
        g.drawString(font, distance((float) Math.hypot(view.ground().aimX() - view.ground().x(), view.ground().aimZ() - view.ground().z())), x + 6, y - 4, WARN, false);
    }

    /** There is something to fire at. */
    private boolean laid() {
        return view.chosen() != 0 || view.ground().aimed();
    }

    /** {@code most}: how far past the edge of the scale a mark may stand, in scales. */
    private void mark(GuiGraphics g, Font font, MonitorView.Mark m, int cx, int cy, int r, float range, double most) {
        float azimuth = glide.to(m.id(), m.azimuth());
        int colour = colour(m);
        double d = m.distance() < 0 ? r * 0.7 : r * Math.min(most, m.distance() / range);
        int x = Scope.x(cx, azimuth, d), y = Scope.y(cy, azimuth, d);
        boolean dark = (m.kind() == Kind.HELD || m.kind() == Kind.TORPEDO || m.kind() == Kind.BEAM) && System.currentTimeMillis() / 250 % 2 == 0;
        if (m.distance() < 0) Scope.line(g, cx, cy, azimuth, 8, r, Scope.fade(colour, dark ? 0.25f : 0.35f + 0.6f * m.strength()));
        else colour = Scope.fade(colour, Math.max(0.3f, 1 - m.age() / 230f));
        String id = String.valueOf(m.id());
        if (m.distance() < 0) {
            g.fill(x - font.width(id) / 2 - 1, y - 5, x + font.width(id) / 2 + 2, y + 5, BACK);
            g.drawString(font, id, x - font.width(id) / 2, y - 4, colour, false);
        } else {
            sign(g, m, x, y, colour);
            g.drawString(font, id, x + 6, y - 4, colour, false);
        }
        if (m.id() == view.chosen()) g.renderOutline(x - 7, y - 7, 14, 14, view.guns() > 0 && !m.friend() ? WARN : TEXT);
        dots.add(new Dot(x, y, m.id()));
    }

    /** An aircraft points up, a submarine and a torpedo down, a ship lies flat, a vehicle is square. */
    private static void sign(GuiGraphics g, MonitorView.Mark m, int x, int y, int colour) {
        switch (m.kind()) {
            case AIR -> {
                for (int i = 0; i < 4; i++) g.fill(x - i, y - 3 + 2 * i, x + i + 1, y - 1 + 2 * i, colour);
            }
            case SUBMARINE, TORPEDO, OWN_TORPEDO -> {
                for (int i = 0; i < 4; i++) g.fill(x - i, y + 2 - 2 * i, x + i + 1, y + 4 - 2 * i, colour);
            }
            case SHIP -> {
                g.fill(x - 4, y - 1, x + 5, y + 1, colour);
                g.fill(x - 3, y + 1, x + 4, y + 3, colour);
                g.fill(x - 1, y - 3, x + 2, y - 1, colour);
            }
            case GROUND -> g.fill(x - 3, y - 3, x + 4, y + 4, colour);
            default -> g.fill(x - 2, y - 2, x + 3, y + 3, colour);
        }
    }

    private static MutableComponent name(MonitorView.Mark m) {
        boolean sonar = switch (m.kind()) {
            case TORPEDO, PING, SUBMARINE, OWN_TORPEDO -> true;
            default -> false;
        };
        return Component.literal(m.id() + "  ").append(m.friend() ? Component.translatable(KEY + "friendly")
                : Component.translatable("screen.modernarsenal." + (sonar ? "sonar" : "radar") + ".kind." + m.kind().name().toLowerCase(Locale.ROOT)));
    }

    private static Component where(MonitorView.Mark m) {
        MutableComponent text = Component.empty().append(Scope.side(m.azimuth()));
        if (m.distance() >= 0) text.append(", ").append(distance(m.distance()));
        if (m.depth() > 0.5f) text.append(", ").append(Component.translatable(KEY + "deep", Math.round(m.depth())));
        if (m.speed() >= 0) {
            if (m.kind() == Kind.AIR) text.append(", ").append(Component.translatable(KEY + "high", Math.round(m.height())));
            text.append(", ").append(Component.translatable(KEY + "speed", Math.round(m.speed())));
        }
        return text;
    }

    private static Component distance(float blocks) {
        String key = "screen.modernarsenal.radar.";
        if (blocks < 1000) return Component.translatable(key + "m", Math.round(blocks));
        return Component.translatable(key + "km", blocks % 1000 == 0 ? String.valueOf(Math.round(blocks / 1000)) : String.format(Locale.ROOT, "%.1f", blocks / 1000));
    }

    private static int colour(MonitorView.Mark m) {
        if (m.friend()) return FRIEND;
        return switch (m.kind()) {
            case HELD, TORPEDO, BEAM -> 0xFFFF5040;
            case TRACK, PING, LASER -> 0xFFFFC040;
            case AIR -> 0xFFFFE070;
            case SUBMARINE -> 0xFFFF9A5A;
            case SHIP -> 0xFF7CE0FF;
            case GROUND -> 0xFFE0A070;
            case FOUND, SEARCH -> 0xFF90F080;
            case OWN_TORPEDO -> FRIEND;
        };
    }
}
