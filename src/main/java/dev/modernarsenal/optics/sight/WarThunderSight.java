package dev.modernarsenal.optics.sight;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A player's sight of War Thunder ({@code UserSights/*.blk}) turned into a sight file of ours. Its format, as checked
 * against the game's wiki and players' files, is in docs/OPTICS.md. Range scales name metres only, so they are drawn
 * from our own rounds; what the file draws by hand stays where it is.
 *
 * <p>In War Thunder what does not move is the aim at the range set, and what moves goes up with the scale. So the
 * first is placed on the reticle and the second on the screen, which is right for every sight type of a channel.
 *
 * @param json    our sight file
 * @param notes   what the player is to know, keys of {@code optics.modernarsenal.wt.*}
 * @param skipped what is not drawn: names of blocks and shells
 * @param dropped figures left out: broken ones and those over the limit
 */
public record WarThunderSight(String json, List<String> notes, List<String> skipped, int dropped) {

    private static final int MAX_LINES = 200_000, MAX_QUADS = 100_000, MAX_FIGURES = 2_500, MAX_MARKS = 600, MAX_TEXT = 60;
    /**
     * The game keeps a vehicle's own magnifications, the file has none. From 2.5, which most old sights have: a file that
     * mixes thousandths with parts of the screen fits together at its own magnification only.
     */
    private static final double[] ZOOM = {2.5, 12};
    /** More circles than this are a drawing: they are made of lines, to be drawn together. */
    private static final int CIRCLES = 200;
    /** Screen heights are the unit of what is not in thousandths. */
    private static final double SCREEN = 1080;
    /** Of a text and a line of size 1, pixels. */
    private static final double FONT = 19, STROKE = 1.5;
    /** A dial drawn in screen heights turns as in the 2.5x sights such dials are made for, which show 23.5 degrees. */
    private static final double DIAL_ZOOM = 2.24;
    /**
     * Picture sights paint with this sign of the game's font, a round dab: its radius and its centre's place from the
     * text's point, pixels per unit of size, as fitted to a screenshot of such a sight.
     */
    private static final String DAB = "\u2512";
    private static final double DAB_RADIUS = 6.6, DAB_X = 0.75, DAB_Y = 1.7;
    /** How far from the centre texts may be under a round eyepiece: parts of the screen, thousandths. */
    private static final double EYEPIECE = 0.47, DISPLAY = 100;
    private static final double RADIAN = 180 / Math.PI;
    /** How far the scale has gone up: with the aim in the middle of the screen, by the drop at the range set. */
    private static final String SET = "or(drop(range),0)", MOVED = "(sight_view=='impact'?" + SET + ":0)";
    /** A scale growing upwards comes down to a line that itself goes down in 'rising'. */
    private static final String MOVED_UP = "(" + MOVED + "+(sight_view=='rising'?2*" + SET + ":0))";
    private static final String SIDE_MOVED = "(sight_view=='impact'?or(side(range),0):0)";
    private static final Set<String> SILENT = Set.of("matchExpClass");
    private static final Set<String> DRAWN = Set.of("crosshair_distances", "crosshair_hor_ranges", "ballistics", "drawLines", "drawCircles", "drawTexts", "drawQuads");

    /** @param zoom the magnifications, null for the usual ones; @param palette lines in the thermal palette's colour */
    public static WarThunderSight convert(String text, double[] zoom, boolean palette) {
        if (text.stripLeading().startsWith("<")) throw new IllegalArgumentException("this is a web page, not a sight file");
        if (text.indexOf('\0') >= 0) throw new IllegalArgumentException("a packed .blk, only a text one can be read");
        Blk root = Blk.parse(text);
        // some files keep the whole sight in one named block
        if (root.blocks.size() == 1 && !DRAWN.contains(root.blocks.getFirst().name) && root.params.isEmpty()) root = root.blocks.getFirst();
        if (root.blocks.stream().noneMatch(b -> DRAWN.contains(b.name)) && !root.has("drawCentralLineVert") && !root.has("drawCentralLineHorz"))
            throw new IllegalArgumentException(root.has("crosshair")
                    ? "only a vehicle's settings, the sight itself is " + root.text("crosshair", "") + ".blk" : "not a War Thunder sight");
        return new Converter(root, zoom == null ? ZOOM : zoom, palette).run();
    }

    private static final class Converter {

        private final Blk root;
        private final double[] zoom;
        private final boolean palette;
        private final JsonArray elements = new JsonArray();
        private final Set<String> notes = new LinkedHashSet<>(), skipped = new LinkedHashSet<>();
        /** Lines drawn alike, by how they are drawn. */
        private final Map<String, JsonObject> alike = new LinkedHashMap<>();
        /** Pixels of a thousandth at a magnification of 1. */
        private final double mil;
        private final double stroke, font;
        private final WarThunderDial dial;
        private double opacity = 1;
        private int lines, quads, circles, figures, marks, dropped;

        Converter(Blk root, double[] zoom, boolean palette) {
            this.root = root;
            this.zoom = zoom;
            this.palette = palette;
            double angle = switch (root.text("thousandth", "real").toLowerCase(Locale.ROOT)) {
                case "ussr" -> 2 * Math.PI / 6000;
                case "nato" -> 2 * Math.PI / 6400;
                default -> 0.001;
            };
            mil = angle * SCREEN / 2 / Math.tan(Math.toRadians(Sight.APPARENT_FIELD) / 2);
            stroke = STROKE * root.number("lineSizeMult", 1);
            font = FONT * root.number("fontSizeMult", 1);
            dial = WarThunderDial.of(root);
        }

        WarThunderSight run() {
            JsonObject sight = new JsonObject();
            sight.addProperty("name", "War Thunder");
            sight.add("zoom", array(zoom));
            sight.addProperty("smooth_zoom", zoom.length == 2);
            sight.addProperty("color", color());
            if (!screen()) sight.addProperty("picture", "round");
            if (dial != null) {
                JsonObject vars = new JsonObject();
                dial.vars().forEach(vars::addProperty);
                sight.add("vars", vars);
                notes.add("dial_range");
            }

            if (root.flag("drawCentralLineVert", true)) line(false, false, null, 0, -1, 0, 1);
            if (root.flag("drawCentralLineHorz", true)) line(false, false, null, -2, 0, 2, 0);
            sideScale();
            boolean scales = scale(root, "drop", "side");
            Map<String, String> chosen = new HashMap<>();
            for (Blk bullet : root.all("ballistics", "bullet")) scales |= bullet(bullet, chosen);
            readout();
            figures();
            if (elements.isEmpty()) throw new IllegalArgumentException("the sight draws nothing");

            if (scales || dial == null) notes.add(scales ? "scales" : "no_scales");
            for (Blk b : root.blocks) if (!DRAWN.contains(b.name) && !SILENT.contains(b.name)) skipped.add(b.name);
            sight.add("elements", elements);
            return new WarThunderSight(sight.toString(), List.copyOf(notes), List.copyOf(skipped), dropped);
        }

        /** Whether the author wrote out to the corners, as on a display: a round eyepiece would cover it. */
        private boolean screen() {
            return root.all("drawTexts", "text").stream().anyMatch(b -> {
                double[] pos = b.numbers("pos", 0, 0);
                return Math.hypot(pos[0], pos[1]) > (b.flag("thousandth", false) ? DISPLAY : EYEPIECE);
            });
        }

        private String color() {
            double[] c = root.numbers("crosshairColor", 0, 0, 0, 255);
            // the game's own new file has all zeroes there and draws in black
            if (c[3] <= 0) c = new double[]{0, 0, 0, 255};
            opacity = Math.min(1, c[3] / 255);
            // by day War Thunder draws these lines black, whatever colour the file names for them
            return palette ? "palette" : "#000000";
        }

        private static int channel(double v) {
            return (int) Math.max(0, Math.min(255, v));
        }

        /** Marks of the horizontal line, thousandths, and their numbers. */
        private void sideScale() {
            double[] size = root.numbers("crosshairHorVertSize", 3, 2);
            for (Blk b : root.blocks) {
                if (!b.name.equals("crosshair_hor_ranges")) continue;
                for (Blk.Param p : b.params) {
                    double[] v = Blk.numbers(p.value());
                    if (!p.name().equals("range") || v.length < 2 || marks++ >= MAX_MARKS) {
                        dropped++;
                        continue;
                    }
                    double tall = v[1] != 0 ? size[0] : size[1];
                    if (tall > 0) line(true, false, null, v[0], -tall, v[0], tall);
                    if (v[1] != 0) {
                        JsonObject t = text(label(Math.abs(v[1])), font, "center");
                        t.add("at", array(num(v[0] * mil) + "*zoom", num(-tall * mil) + "*zoom-" + num(0.022 * SCREEN)));
                        add(t);
                    }
                }
            }
        }

        /** One scale for each kind of round the vehicle may carry; a file often draws one shell's scale in several parts. */
        private boolean bullet(Blk b, Map<String, String> chosen) {
            String type = b.text("bulletType", "").toLowerCase(Locale.ROOT);
            boolean mg = b.text("triggerGroup", "").equals("coaxial");
            String kind = mg ? "mg" : type.contains("atgm") || type.contains("rocket") || type.contains("missile") ? null
                    : type.contains("heat") ? "HEAT" : type.startsWith("he") || type.contains("hesh") || type.contains("frag") ? "HE"
                    : type.startsWith("ap") || type.startsWith("sap") ? "AP" : null;
            String shell = type + " " + b.text("speed", "");
            if (kind == null || !chosen.computeIfAbsent(kind, k -> shell).equals(shell)) {
                skipped.add(shell.strip().isEmpty() ? "bullet" : shell.strip());
                return false;
            }
            return mg ? scale(b, "mg_drop", "mg_side") : scale(b, "drop_of('" + kind + "',", "side_of('" + kind + "',");
        }

        private static String at(String function, String range) {
            return function + (function.endsWith(",") ? "" : "(") + range + ")";
        }

        /** The marks of {@code crosshair_distances}: a column beside the axis with numbers, and short ones on the axis. */
        private boolean scale(Blk b, String drop, String side) {
            List<double[]> distances = new ArrayList<>();
            for (Blk list : b.blocks) {
                if (!list.name.equals("crosshair_distances")) continue;
                for (Blk.Param p : list.params) if (p.name().equals("distance")) mark(distances, Blk.numbers(p.value()), new double[2]);
                for (Blk one : list.blocks) if (one.name.equals("distance")) mark(distances, one.numbers("distance", 0, 0), one.numbers("textPos", 0, 0));
            }
            if (distances.isEmpty()) return false;
            if (own(b, "radial").flag("radial", false)) return dial(b, distances, drop);

            double[] size = own(b, "crosshairDistHorSizeMain").numbers("crosshairDistHorSizeMain", 0.03, 0.02);
            double[] axis = own(b, "crosshairDistHorSizeAdditional").numbers("crosshairDistHorSizeAdditional", 0.005, 0.003);
            if (!own(b, "drawAdditionalLines").flag("drawAdditionalLines", true)) axis = new double[2];
            double[] pos = own(b, "distancePos").numbers("distancePos", 0.22, 0);
            double shift = own(b, "textShift").number("textShift", 1);
            boolean labelled = own(b, "textPos").has("textPos");
            double[] text = own(b, "textPos").numbers("textPos", -0.005 - shift * size[1] / 2, 0);
            int align = (int) own(b, "textAlign").number("textAlign", labelled ? 0 : 1);
            boolean up = own(b, "drawUpward").flag("drawUpward", false), moves = own(b, "move").flag("move", true);
            // the scale on the axis is aimed with, so it goes aside with the shell of a gun that is not under the sight
            boolean aimed = Math.abs(pos[0]) < 0.05;
            double left = -pos[0];
            for (double[] d : distances) {
                String r = num(d[0]);
                String y = (up ? "0-" : "") + "(" + at(drop, r) + (moves ? "-" + (up ? MOVED_UP : MOVED) : "") + ")";
                String x = "(" + at(side, r) + (moves ? "-" + SIDE_MOVED : "") + ")";
                double more = d[1] != 0 ? shift * size[1] : 0;
                double from = left - more / 2 - Math.max(0, d[2]), to = left + size[0] + more / 2 + Math.max(0, -d[2]);
                String column = num(pos[1] * SCREEN) + "+" + y;
                if (to > from) rangeMark(drop, d[0], from, to, aimed ? x : "0", column);
                double half = axis[0] + (d[1] != 0 ? axis[1] : 0);
                if (half > 0) rangeMark(drop, d[0], -half, half, x, y);
                if (d[1] == 0) continue;
                JsonObject t = text(label(d[1]), font, align(align));
                t.addProperty("place", "screen");
                reached(t, drop, d[0]);
                t.add("at", array(num((left + text[0] + d[3]) * SCREEN) + (aimed ? "+" + x : ""), num((text[1] + d[4]) * SCREEN) + "+" + column));
                add(t);
            }
            return true;
        }

        private void rangeMark(String drop, double range, double from, double to, String x, String y) {
            JsonObject l = figure("line");
            l.addProperty("place", "screen");
            l.addProperty("width", stroke);
            reached(l, drop, range);
            l.add("from", array(num(from * SCREEN) + "+" + x, y));
            l.add("to", array(num(to * SCREEN) + "+" + x, y));
            add(l);
        }

        /** Past the end of the flight every range has the same drop: no mark there. */
        private static void reached(JsonObject o, String drop, double range) {
            if (range > 1) o.addProperty("when", at(drop, num(range)) + "!=" + at(drop, num(range - 1)));
        }

        /** @param out metres, number, length, and the shift of the number */
        private void mark(List<double[]> out, double[] v, double[] text) {
            if (v.length < 2 || v[0] < 0 || marks++ >= MAX_MARKS) dropped++;
            else out.add(new double[]{v[0], v[1], v.length > 2 ? v[2] : 0, text[0], text[1]});
        }

        /** A scale bent round a circle: 0 is straight down, farther ranges go counterclockwise. */
        private boolean dial(Blk b, List<double[]> distances, String drop) {
            double[] radius = own(b, "radialRadius").numbers("radialRadius", 0, 0);
            if (radius[0] <= 0) {
                skipped.add("radial");
                return false;
            }
            double[] size = own(b, "crosshairDistHorSizeMain").numbers("crosshairDistHorSizeMain", 0.03, 0.02);
            double[] pos = own(b, "distancePos").numbers("distancePos", 0, 0);
            boolean mils = radius[1] != 0, circles = own(b, "circleMode").flag("circleMode", false);
            String r = mils ? num(radius[0] * mil) + "*zoom" : num(radius[0] * SCREEN);
            double stretch = own(b, "radialStretch").number("radialStretch", 1) * (own(b, "drawUpward").flag("drawUpward", false) ? -1 : 1);
            String set = own(b, "move").flag("move", true) ? "-" + SET : "";
            for (double[] d : distances) {
                JsonObject let = new JsonObject();
                let.addProperty("r", r);
                let.addProperty("a", num(own(b, "radialAngle").number("radialAngle", 0)) + "+(" + num(stretch * RADIAN * (mils ? 1 : DIAL_ZOOM)) + ")*("
                        + at(drop, num(d[0])) + set + ")/r" + (mils ? "" : "/zoom"));
                double length = (size[0] + (d[1] != 0 ? size[1] : 0)) * SCREEN;
                JsonObject f = figure(circles ? "circle" : "line");
                f.add("let", let);
                reached(f, drop, d[0]);
                if (circles) {
                    f.addProperty("width", Math.max(1, size[0] * SCREEN));
                    f.addProperty("r", (d[2] != 0 ? Math.abs(d[2]) : size[1]) * SCREEN);
                    f.add("at", round(pos, "r"));
                } else {
                    f.addProperty("width", stroke);
                    f.add("from", round(pos, "r"));
                    f.add("to", round(pos, "(r+" + num(length) + ")"));
                }
                add(f);
                if (d[1] == 0) continue;
                JsonObject t = text(label(d[1]), font, "center");
                t.add("let", let);
                reached(t, drop, d[0]);
                t.add("at", round(pos, "(r+" + num((circles ? size[1] * SCREEN : length) + 0.018 * SCREEN) + ")"));
                add(t);
            }
            return true;
        }

        private static JsonArray round(double[] centre, String radius) {
            return array(num(-centre[0] * SCREEN) + "+sin(a)*" + radius, num(centre[1] * SCREEN) + "+cos(a)*" + radius);
        }

        /** The range set, once, where the file shows it. */
        private void readout() {
            Blk from = root.flag("drawDistanceCorrection", true) ? root
                    : root.all("ballistics", "bullet").stream().filter(b -> b.flag("drawDistanceCorrection", false)).findFirst().orElse(null);
            if (from == null) return;
            double[] pos = from.numbers("distanceCorrectionPos", -0.26, -0.05);
            JsonObject t = text("{range:0}", font, "left");
            t.addProperty("when", "has(range)");
            t.add("at", array(pos[0] * SCREEN, pos[1] * SCREEN));
            add(t);
        }

        private void figures() {
            for (Blk b : root.all("drawLines", "line")) {
                double[] l = b.numbers("line", 0, 0, 0, 0);
                if (broken(b, 4, "line")) continue;
                if (l[0] == l[2] && l[1] == l[3]) continue;
                boolean mils = b.flag("thousandth", false);
                line(mils, b.flag("move", false), turn(b, (l[0] + l[2]) / 2, (l[1] + l[3]) / 2, mils), 1, tint(b), l[0], l[1], l[2], l[3]);
            }
            for (Blk b : root.all("drawQuads", "quad")) {
                if (broken(b, 2, "tl", "tr", "br", "bl")) continue;
                double[][] q = {b.numbers("tl", 0, 0), b.numbers("tr", 0, 0), b.numbers("br", 0, 0), b.numbers("bl", 0, 0)};
                double[] c = b.numbers("center", Arrays.stream(q).mapToDouble(p -> p[0]).sum() / 4, Arrays.stream(q).mapToDouble(p -> p[1]).sum() / 4);
                if (quads++ >= MAX_QUADS) {
                    dropped++;
                    continue;
                }
                double k = unit(b);
                double[] points = new double[8];
                for (int i = 0; i < 8; i++) points[i] = q[i / 2][i % 2] * k;
                boolean mils = b.flag("thousandth", false);
                fill(points, mils, b.flag("move", false), turn(b, c[0], c[1], mils), tint(b));
            }
            for (Blk b : root.all("drawCircles", "circle")) {
                double[] pos = b.numbers("pos", 0, 0), part = b.numbers("segment", 0, 360);
                double k = unit(b), diameter = b.number("diameter", 0);
                if (diameter <= 0 || part[0] == part[1]) continue;
                if (circles++ >= CIRCLES) {
                    boolean mils = b.flag("thousandth", false);
                    String turn = turn(b, pos[0], pos[1], mils);
                    double r = diameter / 2, span = part[1] - part[0];
                    int n = (int) Math.ceil(Math.abs(span) / (r * k * (mils ? mil * zoom[0] : 1) > 30 ? 6 : 20));
                    for (int i = 0; i < n; i++) {
                        double a = Math.toRadians(part[0] + span * i / n), z = Math.toRadians(part[0] + span * (i + 1) / n);
                        line(mils, b.flag("move", false), turn, b.number("size", 1), pos[0] + r * Math.sin(a), pos[1] + r * Math.cos(a),
                                pos[0] + r * Math.sin(z), pos[1] + r * Math.cos(z));
                    }
                    continue;
                }
                JsonObject f = placed(b, "circle", pos[0], pos[1]);
                f.add("at", array(pos[0] * k, pos[1] * k));
                f.addProperty("r", diameter / 2 * k);
                f.addProperty("width", own(b.flag("thousandth", false), b.number("size", 1) * stroke));
                // theirs go counterclockwise from below, ours clockwise from above
                if (Math.abs(part[1] - part[0]) < 360) f.add("arc", array(180 - Math.max(part[0], part[1]), 180 - Math.min(part[0], part[1])));
                tinted(f, tint(b));
                limited(f);
            }
            for (Blk b : root.all("drawTexts", "text")) {
                String s = b.text("text", "");
                if (s.isBlank()) continue;
                double[] pos = b.numbers("pos", 0, 0);
                double k = unit(b);
                if (s.equals(DAB)) {
                    dab(b, pos[0] * k, pos[1] * k);
                    continue;
                }
                JsonObject f = placed(b, "text", pos[0], pos[1]);
                f.addProperty("text", label(s));
                f.addProperty("size", own(b.flag("thousandth", false), b.number("size", 1) * font));
                f.addProperty("align", align((int) b.number("align", 0)));
                f.add("at", array(pos[0] * k, pos[1] * k));
                tinted(f, tint(b));
                limited(f);
            }
        }

        /** The dab as a polygon of its area, of more corners the larger it is. */
        private void dab(Blk b, double x, double y) {
            boolean mils = b.flag("thousandth", false), moves = b.flag("move", false);
            double size = b.number("size", 1), px = mils ? 1 / (mil * zoom[0]) : 1;
            double r = size * DAB_RADIUS * px, cx = x + size * DAB_X * px, cy = y + size * DAB_Y * px;
            int n = size * DAB_RADIUS < 10 ? 8 : size * DAB_RADIUS < 30 ? 14 : 26;
            double out = r * Math.sqrt(2 * Math.PI / n / Math.sin(2 * Math.PI / n));
            String turn = turn(b, x / unit(b), y / unit(b), mils);
            Blk.Color tint = tint(b);
            for (int i = 1; i + 1 < n; i += 2) {
                double[] points = new double[8];
                int[] corners = {0, i, i + 1, Math.min(i + 2, n - 1)};
                for (int j = 0; j < 4; j++) {
                    double a = 2 * Math.PI * (corners[j] + 0.5) / n;
                    points[2 * j] = cx + out * Math.cos(a);
                    points[2 * j + 1] = cy + out * Math.sin(a);
                }
                if (quads++ >= MAX_QUADS) dropped++;
                else fill(points, mils, moves, turn, tint);
            }
        }

        /** A filled quad, in its own colour or the sight's. */
        private void fill(double[] points, boolean mils, boolean moves, String turn, Blk.Color tint) {
            JsonObject group = together("fills", 1, mils, moves, turn, tint == null ? -1 : tint.alpha());
            if (group == null) return;
            if (!group.has("colors")) {
                group.add("colors", new JsonArray());
                if (tint != null) faded(group, tint.alpha());
            }
            group.getAsJsonArray("fills").add(array(points));
            group.getAsJsonArray("colors").add(tint == null ? "" : tint.hex());
        }

        /** The colour a figure has of its own, null: the sight's. */
        private Blk.Color tint(Blk b) {
            double[] c = Blk.numbers(b.text("color", ""));
            return c.length < 3 ? null : new Blk.Color(String.format("#%02X%02X%02X", channel(c[0]), channel(c[1]), channel(c[2])),
                    c.length < 4 ? 255 : channel(c[3]));
        }

        private void tinted(JsonObject figure, Blk.Color tint) {
            if (tint == null) return;
            figure.addProperty("color", tint.hex());
            faded(figure, tint.alpha());
        }

        private static void faded(JsonObject figure, int alpha) {
            if (alpha < 255) figure.addProperty("opacity", alpha / 255.0);
            else figure.remove("opacity");
        }

        /** Whether a figure lacks a point; it is counted as left out. */
        private boolean broken(Blk b, int size, String... points) {
            boolean bad = Arrays.stream(points).anyMatch(p -> Blk.numbers(b.text(p, "")).length < size);
            if (bad) dropped++;
            return bad;
        }

        private static double unit(Blk b) {
            return b.flag("thousandth", false) ? 1 : SCREEN;
        }

        /** Pixels of the screen in a figure whose own unit is a thousandth. */
        private String own(boolean mils, double pixels) {
            return mils ? num(pixels) + "/(" + num(mil) + "*zoom)" : num(pixels);
        }

        /** A setting of a shell's own scale, or the whole sight's. */
        private Blk own(Blk b, String param) {
            return b.has(param) ? b : root;
        }

        private JsonObject placed(Blk b, String type, double x, double y) {
            JsonObject f = figure(type);
            boolean mils = b.flag("thousandth", false);
            String turn = turn(b, x, y, mils);
            place(f, mils, b.flag("move", false), turn);
            return f;
        }

        private void place(JsonObject f, boolean mils, boolean moves, String turn) {
            if (mils) f.addProperty("scale", num(mil) + "*zoom");
            if (turn != null) {
                String[] t = turn.split("\\|");
                JsonObject o = new JsonObject();
                o.addProperty("by", t[0]);
                o.add("about", array(Double.parseDouble(t[1]), Double.parseDouble(t[2])));
                f.add("turn", o);
            } else if (moves) {
                f.addProperty("place", "screen");
                f.add("move", array("0", "0-" + MOVED));
            }
        }

        /**
         * How a figure is turned: its angle, and with {@code moveRadial} on by the drop at the range set, laid along the
         * circle its centre goes round. Null when it stands as drawn.
         */
        private String turn(Blk b, double x, double y, boolean mils) {
            double angle = b.number("radialAngle", 0), speed = b.flag("moveRadial", false) ? b.number("radialMoveSpeed", 0) : 0;
            if (angle == 0 && speed == 0) return null;
            double[] c = b.numbers("radialCenter", 0, 0);
            double k = mils ? 1 : SCREEN, radius = Math.hypot(x - c[0], y - c[1]) * k;
            if (radius == 0) speed = 0;
            if (dial != null && radius > 0 && !mils && b.flag("moveRadial", false))
                return num(-angle) + "+(" + dial.turn(b, x, y) + ")|" + num(c[0] * k) + "|" + num(c[1] * k);
            if (speed != 0) notes.add("dial");
            // rounded, so that the marks of one dial are drawn together
            return num(-angle) + (speed == 0 ? "" : "+(" + num(Math.rint(speed * RADIAN / radius * (mils ? 1 : DIAL_ZOOM) * 1000) / 1000) + ")*" + SET + (mils ? "" : "/zoom"))
                    + "|" + num(c[0] * k) + "|" + num(c[1] * k);
        }

        private void line(boolean mils, boolean moves, String turn, double x0, double y0, double x1, double y1) {
            line(mils, moves, turn, 1, x0, y0, x1, y1);
        }

        private void line(boolean mils, boolean moves, String turn, double size, double x0, double y0, double x1, double y1) {
            line(mils, moves, turn, size, null, x0, y0, x1, y1);
        }

        private void line(boolean mils, boolean moves, String turn, double size, Blk.Color tint, double x0, double y0, double x1, double y1) {
            if (lines++ >= MAX_LINES) {
                dropped++;
                return;
            }
            JsonObject group = together("lines", size, mils, moves, turn, tint);
            double k = mils ? 1 : SCREEN;
            if (group != null) group.getAsJsonArray("lines").add(array(x0 * k, y0 * k, x1 * k, y1 * k));
        }

        /** The element of all lines or filled quads drawn alike, null when there are too many different ones. */
        private JsonObject together(String type, double size, boolean mils, boolean moves, String turn, Object colour) {
            String key = type + size + " " + mils + " " + moves + " " + turn + " " + colour;
            JsonObject group = alike.get(key);
            if (group != null) return group;
            if (figures++ >= MAX_FIGURES) {
                dropped++;
                return null;
            }
            group = figure(type);
            group.addProperty("width", own(mils, size * stroke));
            place(group, mils, moves, turn);
            if (colour instanceof Blk.Color tint) tinted(group, tint);
            group.add(type, new JsonArray());
            add(group);
            alike.put(key, group);
            return group;
        }

        private void limited(JsonObject figure) {
            if (figures++ < MAX_FIGURES) add(figure);
            else dropped++;
        }

        private void add(JsonObject figure) {
            elements.add(figure);
        }

        private JsonObject figure(String type) {
            JsonObject f = new JsonObject();
            f.addProperty("type", type);
            if (opacity < 1) f.addProperty("opacity", opacity);
            return f;
        }

        private JsonObject text(String text, double size, String align) {
            JsonObject t = figure("text");
            t.addProperty("text", text);
            t.addProperty("size", size);
            t.addProperty("align", align);
            return t;
        }

        /** Which side of its point a text is on: 1 to the left of it, 2 and -1 to the right. */
        private static String align(int align) {
            return align == 0 ? "center" : align == 1 ? "right" : "left";
        }

        private static String label(double number) {
            return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
        }

        /** Somebody else's text: no formulas of ours in it. */
        private static String label(String text) {
            String s = text.replace('{', '(').replace('}', ')');
            return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
        }

        /** As formulas read it: no exponents. */
        private static String num(double v) {
            String s = String.format(Locale.ROOT, "%.5f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
            return s.equals("-0") ? "0" : s;
        }

        private static JsonArray array(double... values) {
            JsonArray a = new JsonArray();
            for (double v : values) a.add(v);
            return a;
        }

        private static JsonArray array(String... formulas) {
            JsonArray a = new JsonArray();
            for (String f : formulas) a.add(f);
            return a;
        }
    }
}
