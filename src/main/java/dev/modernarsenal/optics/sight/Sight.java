package dev.modernarsenal.optics.sight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A sight read from its file: figures whose numbers may be formulas of live data (docs/OPTICS.md, «Формат прицела»).
 * Lengths are pixels of a 1080 px high screen from its centre, y down.
 *
 * @param names   names by language
 * @param zoom    the magnifications, growing
 * @param smooth  the wheel zooms smoothly from the first to the last
 * @param grows   the reticle grows with the magnification, as one in the front focal plane
 * @param fixedWidth strokes of such a reticle keep their width, as a drawn (electronic) one
 * @param picture {@code full}, {@code round}, {@code rounded}, a texture, or width / height of a picture between black bars
 * @param tv      the day channel is a TV camera: black and white, washed out
 * @param manual  a sight without a laying computer: the gun stays parallel to the line of sight, the mark drops
 * @param gunScales it draws from the flight of the gun's round
 * @param mgScales  and of the machine gun's
 */
public record Sight(Map<String, String> names, String crew, List<Double> zoom, boolean smooth, boolean grows, boolean fixedWidth,
                    String picture, Look look, int color, boolean manual, Map<String, Formula> vars, List<Element> elements,
                    boolean gunScales, boolean mgScales) {

    /** The eyepiece's apparent field, degrees: a magnification m shows the world 2·atan(tan(field/2)/m) high. */
    public static final double APPARENT_FIELD = 50;
    /** Stands for the thermal palette's own line colour. */
    public static final int PALETTE = 0;
    private static final double TAN = Math.tan(Math.toRadians(APPARENT_FIELD) / 2);
    private static final double HALF = 540;
    private static final int MAX_COPIES = 2000;
    private static final int MAX_FIGURES = 20000;
    /** So many lines that do not change are drawn together. */
    private static final int BULK = 200;
    private static final Set<String> TOP = Set.of("name", "note", "crew", "zoom", "smooth_zoom", "grows", "fixed_width", "picture", "tv", "look",
            "color", "manual_elevation", "vars", "elements");
    private static final Set<String> PLACES = Set.of("reticle", "screen", "target", "lead", "gaze");
    private static final Pattern HOLE = Pattern.compile("\\{([^{}]*)}"), FORMAT = Pattern.compile("(.*):\\s*(\\+?0\\d*(?:\\.0+)?)", Pattern.DOTALL);

    enum Type { LINE, LINES, PATH, BOX, BOXES, CIRCLE, TEXT, IMAGE, FILLS }

    /** A loop: from, to, step, or the values themselves, or the ranges a scale marks. */
    record Loop(String name, Formula from, Formula to, Formula step, List<Object> values, SightRanges ranges) {}

    record Hole(String before, Formula formula, String format) {}

    record Element(Type type, Set<Integer> steps, String place, List<Loop> loops, Map<String, Formula> let, Formula when, Formula drawnAt,
                   Formula scale, int color, Formula opacity, Formula width, Formula turn, Formula[] about, Formula[] move, List<Window> clip, int[][] mirrors,
                   Formula[][] points, boolean closed, boolean fill, Formula radius, Formula tall, Formula[] arc, List<Hole> text, String tail,
                   Formula size, SightPainter.Align align, Formula room, String texture, SightBulk bulk) {}

    /** Vertical field of view at a magnification, degrees. */
    public static double field(double magnification) {
        return Math.toDegrees(2 * Math.atan(TAN / magnification));
    }

    public double minZoom() {
        return zoom.getFirst();
    }

    public double maxZoom() {
        return zoom.getLast();
    }

    /** Whether a figure is drawn from this point: the sight then shows it itself. */
    public boolean draws(String place) {
        return elements.stream().anyMatch(e -> e.place.equals(place));
    }

    public String name(String language) {
        return names.getOrDefault(language, names.getOrDefault("en", names.isEmpty() ? "" : names.values().iterator().next()));
    }

    /** What a painter may have kept ready. */
    public List<SightBulk> bulks() {
        return elements.stream().map(e -> e.bulk).filter(java.util.Objects::nonNull).toList();
    }

    public static Sight parse(String json) {
        try {
            return new Reader().read(JsonParser.parseString(json).getAsJsonObject());
        } catch (JsonParseException | IllegalStateException e) {
            throw new IllegalArgumentException("not a JSON object: " + e.getMessage());
        }
    }

    public void draw(SightData data, SightPainter painter) {
        new Drawing(data, painter).run();
    }

    private final class Drawing {

        private static final int[][] ONCE = {{1, 1}};
        private final SightData data;
        private final SightPainter painter;
        private SightPainter out;
        private final double zoom;
        private int left;
        private int figures = MAX_FIGURES;

        private Drawing(SightData data, SightPainter out) {
            this.data = data;
            painter = out;
            zoom = data.zoom();
        }

        private void run() {
            Scope plain = new Scope(new HashMap<>(), 1);
            for (Element e : elements) {
                if (!e.steps.isEmpty() && !e.steps.contains(data.step())) continue;
                boolean reticle = e.place.equals("reticle");
                double[] origin = reticle ? new double[]{0, data.shift()} : e.place.equals("screen") ? new double[2] : data.points().get(e.place);
                if (origin == null) continue;
                int first = e.steps.isEmpty() ? 1 : e.steps.iterator().next();
                double drawn = e.drawnAt == null ? Sight.this.zoom.get(first - 1) : e.drawnAt.number(plain);
                left = MAX_COPIES;
                loop(e, 0, new HashMap<>(), origin, drawn, reticle);
            }
        }

        private void loop(Element e, int i, Map<String, Object> vars, double[] origin, double drawn, boolean reticle) {
            if (i == e.loops.size()) {
                if (left-- > 0) copy(e, vars, origin, drawn, reticle);
                return;
            }
            Loop l = e.loops.get(i);
            if (l.ranges != null) {
                double k = (grows && reticle ? zoom / drawn : 1) * (e.scale == null ? 1 : e.scale.number(new Scope(vars, 1)));
                SightData.Flight f = switch (l.ranges.flight()) {
                    case "gun" -> data.gun();
                    case "mg" -> data.mg();
                    default -> data.flight(l.ranges.flight());
                };
                for (double r : l.ranges.pick(f, new Scope(vars, k)::px, Formula.converged(data, f))) {
                    vars.put(l.name, r);
                    loop(e, i + 1, vars, origin, drawn, reticle);
                }
            } else if (l.values != null) {
                for (Object v : l.values) {
                    vars.put(l.name, v);
                    loop(e, i + 1, vars, origin, drawn, reticle);
                }
            } else {
                Scope s = new Scope(vars, 1);
                double a = l.from.number(s), step = l.step.number(s);
                double n = Math.floor((l.to.number(s) - a) / step + 1e-6);
                for (int k = 0; k <= n && left > 0; k++) {
                    vars.put(l.name, a + k * step);
                    loop(e, i + 1, vars, origin, drawn, reticle);
                }
            }
            vars.remove(l.name);
        }

        private void copy(Element e, Map<String, Object> loops, double[] o, double drawn, boolean reticle) {
            Map<String, Object> vs = new HashMap<>(loops);
            vs.put("drawn_zoom", drawn);
            double own = e.scale == null ? 1 : e.scale.number(new Scope(vs, 1));
            double k = (grows && reticle ? zoom / drawn : 1) * own;
            Scope s = new Scope(vs, k);
            vars.forEach((n, f) -> vs.put(n, f.run(s)));
            e.let.forEach((n, f) -> vs.put(n, f.run(s)));
            if (e.when != null && !e.when.truth(s)) return;
            float alpha = e.opacity == null ? 1 : (float) e.opacity.number(s);
            if (!(alpha > 0)) return;
            double w = e.width == null ? 2 : e.width.number(s), kw = fixedWidth && reticle ? own : k;
            double turn = e.turn == null ? 0 : e.turn.number(s);
            double ax = e.about == null ? 0 : e.about[0].number(s), ay = e.about == null ? 0 : e.about[1].number(s);
            double cos = Math.cos(Math.toRadians(turn)), sin = Math.sin(Math.toRadians(turn));
            if (e.bulk != null) {
                double mx = e.move == null ? 0 : e.move[0].number(s), my = e.move == null ? 0 : e.move[1].number(s);
                double x = o[0] + (ax + mx - ax * cos + ay * sin) * k, y = o[1] + (ay + my - ax * sin - ay * cos) * k;
                if (real(x, y, k, turn, w * kw)) painter.bulk(e.bulk, x, y, k, turn, w * kw, e.color, alpha);
                return;
            }
            double[][] p = new double[e.points.length][];
            for (int i = 0; i < p.length; i++) {
                p[i] = new double[e.points[i].length];
                for (int j = 0; j < p[i].length; j++) p[i][j] = e.points[i][j].number(s);
            }
            double mx = e.move == null ? 0 : e.move[0].number(s), my = e.move == null ? 0 : e.move[1].number(s);
            SightPainter to = e.clip.isEmpty() ? painter : new SightWindow(painter, e.clip.stream().map(c -> window(c, s, o, k)).toList());
            for (int[] m : e.mirrors == null ? ONCE : e.mirrors) {
                Place at = (x, y) -> {
                    x *= m[0];
                    y *= m[1];
                    double dx = x - ax, dy = y - ay;
                    return turn == 0 ? new double[]{o[0] + (x + mx) * k, o[1] + (y + my) * k}
                            : new double[]{o[0] + (ax + dx * cos - dy * sin + mx) * k, o[1] + (ay + dx * sin + dy * cos + my) * k};
                };
                out = to;
                draw(e, s, p, at, m, k, w, kw, turn, alpha);
            }
        }

        private static double[][] window(Window window, Scope s, double[] o, double k) {
            Formula[] c = window.numbers;
            double[] v = new double[c.length];
            for (int i = 0; i < v.length; i++) v[i] = c[i].number(s) * k + (i > 1 && window.round ? 0 : o[i % 2]);
            return !window.round ? SightWindow.box(v[0], v[1], v[2], v[3]) : v.length == 3 ? SightWindow.disc(v[0], v[1], v[2]) : SightWindow.oval(v[0], v[1], v[2], v[3]);
        }

        private void draw(Element e, Scope s, double[][] p, Place at, int[] mirror, double k, double w, double kw, double turn, float alpha) {
            switch (e.type) {
                case LINE -> line(at, p[0][0], p[0][1], p[1][0], p[1][1], w * kw, e.color, alpha);
                case LINES -> {
                    for (double[] l : p) line(at, l[0], l[1], l[2], l[3], (l.length > 4 ? l[4] : w) * kw, e.color, alpha);
                }
                case PATH -> {
                    if (e.fill) shape(at, p, e.color, alpha);
                    else for (int i = 0; i < p.length - (e.closed ? 0 : 1); i++) {
                        double[] a = p[i], b = p[(i + 1) % p.length];
                        line(at, a[0], a[1], b[0], b[1], w * kw, e.color, alpha);
                    }
                }
                case BOX, BOXES -> {
                    for (double[] b : p) box(e, at, b[0], b[1], b[2], b[3], w * kw, turn, alpha);
                }
                case CIRCLE -> {
                    if (e.tall != null) {
                        double[][] q = SightWindow.oval(p[0][0], p[0][1], e.radius.number(s), e.tall.number(s));
                        if (e.fill) shape(at, q, e.color, alpha);
                        else for (int i = 0; i < q.length; i++) {
                            double[] a = q[i], b = q[(i + 1) % q.length];
                            line(at, a[0], a[1], b[0], b[1], w * kw, e.color, alpha);
                        }
                        return;
                    }
                    double[] c = at.of(p[0][0], p[0][1]);
                    double r = e.radius.number(s) * k, a0 = e.arc == null ? 0 : e.arc[0].number(s), a1 = e.arc == null ? 360 : e.arc[1].number(s);
                    if (mirror[0] < 0) {
                        double t = -a1;
                        a1 = -a0;
                        a0 = t;
                    }
                    if (mirror[1] < 0) {
                        double t = 180 - a1;
                        a1 = 180 - a0;
                        a0 = t;
                    }
                    if (!real(c[0], c[1], r, w, a0, a1, turn)) return;
                    if (e.fill) out.ring(c[0], c[1], r / 2, r, a0 + turn, a1 + turn, e.color, alpha);
                    else out.ring(c[0], c[1], r, w * kw, a0 + turn, a1 + turn, e.color, alpha);
                }
                case TEXT -> {
                    StringBuilder text = new StringBuilder();
                    for (Hole h : e.text) text.append(h.before).append(Formula.print(h.formula.run(s), h.format));
                    text.append(e.tail);
                    double[] c = at.of(p[0][0], p[0][1]);
                    double size = (e.size == null ? 20 : e.size.number(s)) * k, room = e.room == null ? 0 : e.room.number(s) * k;
                    if (!text.toString().isBlank() && real(c[0], c[1], size, room, turn)) out.text(text.toString(), c[0], c[1], size, e.align, room, turn, e.color, alpha);
                }
                case FILLS -> { }
                case IMAGE -> {
                    double[] a = at.of(p[0][0], p[0][1]), b = at.of(p[0][2], p[0][3]);
                    if (real(a[0], a[1], b[0], b[1])) out.image(e.texture, a[0], a[1], b[0], b[1], alpha);
                }
            }
        }

        private void line(Place at, double x0, double y0, double x1, double y1, double w, int color, float alpha) {
            double[] a = at.of(x0, y0), b = at.of(x1, y1);
            if (real(a[0], a[1], b[0], b[1], w) && figures-- > 0) out.line(a[0], a[1], b[0], b[1], w, color, alpha);
        }

        private void box(Element e, Place at, double x0, double y0, double x1, double y1, double w, double turn, float alpha) {
            if (!e.fill) {
                line(at, x0, y0, x1, y0, w, e.color, alpha);
                line(at, x1, y0, x1, y1, w, e.color, alpha);
                line(at, x1, y1, x0, y1, w, e.color, alpha);
                line(at, x0, y1, x0, y0, w, e.color, alpha);
            } else if (turn != 0) {
                shape(at, new double[][]{{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}}, e.color, alpha);
            } else {
                double[] a = at.of(x0, y0), b = at.of(x1, y1);
                if (real(a[0], a[1], b[0], b[1]) && figures-- > 0) out.box(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), e.color, alpha);
            }
        }

        private void shape(Place at, double[][] points, int color, float alpha) {
            double[] flat = new double[points.length * 2];
            for (int i = 0; i < points.length; i++) System.arraycopy(at.of(points[i][0], points[i][1]), 0, flat, i * 2, 2);
            if (real(flat)) out.shape(flat, color, alpha);
        }

        private static boolean real(double... values) {
            for (double v : values) if (Double.isNaN(v) || Double.isInfinite(v)) return false;
            return true;
        }

        private final class Scope implements Formula.Scope {
            private final Map<String, Object> vars;
            private final double scale;

            private Scope(Map<String, Object> vars, double scale) {
                this.vars = vars;
                this.scale = scale;
            }

            @Override
            public Object get(String name) {
                Object v = vars.get(name);
                if (v != null) return v;
                return switch (name) {
                    case "zoom" -> zoom;
                    case "step" -> (double) data.step();
                    case "fov" -> field(zoom);
                    default -> data.values().getOrDefault(name, Double.NaN);
                };
            }

            @Override
            public SightData data() {
                return data;
            }

            @Override
            public double px(double angle) {
                return Math.tan(angle) * HALF * zoom / TAN / scale;
            }
        }
    }

    /** What a figure shows through: a box, or a circle or ellipse by its centre and radii. */
    private record Window(Formula[] numbers, boolean round) {}

    @FunctionalInterface
    private interface Place {
        double[] of(double x, double y);
    }

    /** Reads a file, naming the place of what is wrong with it. */
    private static final class Reader {

        private final Formula.Uses uses = new Formula.Uses(new HashSet<>(), new HashSet<>());
        private final Set<String> own = new HashSet<>();
        private String path = "";

        private IllegalArgumentException bad(String text) {
            return new IllegalArgumentException(path + ": " + text);
        }

        private Sight read(JsonObject o) {
            for (String k : o.keySet()) if (!TOP.contains(k)) throw new IllegalArgumentException("unknown field \"" + k + "\"");
            Map<String, String> names = new LinkedHashMap<>();
            if (o.has("name")) {
                if (o.get("name").isJsonObject()) o.getAsJsonObject("name").entrySet().forEach(e -> names.put(e.getKey(), e.getValue().getAsString()));
                else names.put("en", o.get("name").getAsString());
            }
            path = "zoom";
            List<Double> zoom = new ArrayList<>();
            for (JsonElement z : array(o, "zoom")) zoom.add(z.getAsDouble());
            if (zoom.isEmpty()) throw bad("no magnification");
            for (int i = 0; i < zoom.size(); i++) if (!(zoom.get(i) > 0) || i > 0 && zoom.get(i) <= zoom.get(i - 1)) throw bad("the magnifications must grow");
            path = "color";
            int color = o.has("color") ? color(o.get("color").getAsString()) : 0xFF000000;
            Map<String, Formula> vars = formulas(o, "vars", "vars");
            List<Element> elements = new ArrayList<>();
            path = "elements";
            JsonArray list = array(o, "elements");
            for (int i = 0; i < list.size(); i++) {
                path = "elements[" + i + "]";
                if (!list.get(i).isJsonObject()) throw bad("must be an object");
                elements.add(element(list.get(i).getAsJsonObject(), color, zoom.size()));
            }
            for (String n : uses.names()) if (!SightData.NAMES.contains(n) && !own.contains(n)) throw new IllegalArgumentException("no value \"" + n + "\"");
            Set<String> f = uses.functions();
            return new Sight(Map.copyOf(names), o.has("crew") ? o.get("crew").getAsString() : "gunner", List.copyOf(zoom), flag(o, "smooth_zoom"),
                    flag(o, "grows"), flag(o, "fixed_width"), o.has("picture") ? o.get("picture").getAsString() : "full", Look.parse(o), color,
                    flag(o, "manual_elevation"), vars, List.copyOf(elements), f.contains("drop") || f.contains("side") || f.contains("drop_of") || f.contains("side_of") || f.contains("time") || f.contains("lead"),
                    f.contains("mg_drop") || f.contains("mg_side"));
        }

        private SightRanges ranges(JsonObject o) {
            String flight = o.get("ranges").getAsString();
            if (!Set.of("gun", "mg", "AP", "HEAT", "HE").contains(flight)) throw bad("ranges: " + flight);
            double[] every = numbers(o, "every", 0);
            for (int i = 0; i < every.length; i++) if (every[i] < 1 || every[0] % every[i] != 0) throw bad("every: long marks first, each a part of the first");
            return new SightRanges(flight, every, o.has("last") ? o.get("last").getAsDouble() : Double.NaN, numbers(o, "room", 540), numbers(o, "gap", 3, 12),
                    numbers(o, "side", Double.POSITIVE_INFINITY), o.has("show") ? o.get("show").getAsInt() : -1, !o.has("zero") || flag(o, "zero"));
        }

        /** The numbers of a field; without it the usual two, one for both. */
        private double[] numbers(JsonObject o, String key, double... usual) {
            if (!o.has(key)) {
                if (key.equals("every")) throw bad("ranges need \"every\"");
                return new double[]{usual[0], usual[usual.length - 1]};
            }
            double[] v = array(o, key).asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
            if (key.equals("every") ? v.length == 0 : v.length != 2) throw bad(key + " has a wrong number of values");
            return v;
        }

        private Element element(JsonObject o, int main, int zooms) {
            Type type;
            try {
                type = Type.valueOf(text(o, "type").toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw bad("no figure of this type");
            }
            Set<Integer> steps = new java.util.LinkedHashSet<>();
            if (o.has("steps")) for (JsonElement s : array(o, "steps")) steps.add(s.getAsInt());
            for (int s : steps) if (s < 1 || s > zooms) throw bad("steps: there is no zoom step " + s);
            String place = o.has("place") ? o.get("place").getAsString() : "reticle";
            if (!PLACES.contains(place)) throw bad("place: " + place);
            List<Loop> loops = new ArrayList<>();
            if (o.has("repeat")) for (Map.Entry<String, JsonElement> r : o.getAsJsonObject("repeat").entrySet()) {
                own.add(r.getKey());
                if (r.getValue().isJsonArray() && r.getValue().getAsJsonArray().size() == 3) {
                    Formula[] f = formulas(r.getValue());
                    loops.add(new Loop(r.getKey(), f[0], f[1], f[2], null, null));
                } else if (r.getValue().isJsonObject() && r.getValue().getAsJsonObject().has("in")) {
                    List<Object> values = new ArrayList<>();
                    for (JsonElement v : r.getValue().getAsJsonObject().getAsJsonArray("in")) values.add(v.getAsJsonPrimitive().isNumber() ? (Object) v.getAsDouble() : v.getAsString());
                    loops.add(new Loop(r.getKey(), null, null, null, List.copyOf(values), null));
                } else if (r.getValue().isJsonObject() && r.getValue().getAsJsonObject().has("ranges")) {
                    loops.add(new Loop(r.getKey(), null, null, null, null, ranges(r.getValue().getAsJsonObject())));
                } else throw bad("repeat." + r.getKey() + " must be [from, to, step], {\"in\": [values]} or {\"ranges\": \"gun\", \"every\": [500, 100]}");
            }
            Map<String, Formula> let = formulas(o, "let", path + ".let");
            SightBulk bulk = bulk(o, type);
            Formula[][] points = bulk != null ? new Formula[0][] : switch (type) {
                case LINE -> new Formula[][]{point(o, "from", 2), point(o, "to", 2)};
                case LINES -> rows(o, "lines", 4, 5);
                case PATH -> rows(o, "points", 2, 2);
                case BOXES -> rows(o, "boxes", 4, 4);
                case BOX, IMAGE -> new Formula[][]{point(o, "box", 4)};
                case CIRCLE, TEXT -> new Formula[][]{point(o, "at", 2)};
                case FILLS -> throw bad("fills must be plain numbers, eight each, without clip and mirror");
            };
            Formula turn = null;
            Formula[] about = null;
            if (o.has("turn")) {
                JsonObject t = o.getAsJsonObject("turn");
                turn = formula(t, "by");
                if (t.has("about")) about = point(t, "about", 2);
            }
            int[][] mirrors = !o.has("mirror") ? null : switch (o.get("mirror").getAsString()) {
                case "x" -> new int[][]{{1, 1}, {-1, 1}};
                case "y" -> new int[][]{{1, 1}, {1, -1}};
                case "xy" -> new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
                default -> throw bad("mirror must be x, y or xy");
            };
            List<Hole> holes = new ArrayList<>();
            String tail = type == Type.TEXT ? holes(text(o, "text"), holes) : "";
            if (type == Type.CIRCLE && !o.has("r")) throw bad("a circle needs \"r\"");
            return new Element(type, steps, place, List.copyOf(loops), let, formula(o, "when"), formula(o, "drawn_at"), formula(o, "scale"),
                    o.has("color") ? color(o.get("color").getAsString()) : main, formula(o, "opacity"), formula(o, "width"), turn, about,
                    o.has("move") ? point(o, "move", 2) : null, windows(o), mirrors, points,
                    flag(o, "closed"), o.has("fill") ? o.get("fill").getAsBoolean() : type == Type.BOX || type == Type.BOXES, formula(o, "r"), formula(o, "ry"), o.has("arc") ? point(o, "arc", 2) : null,
                    List.copyOf(holes), tail, formula(o, "size"), o.has("align") ? SightPainter.Align.valueOf(o.get("align").getAsString().toUpperCase(java.util.Locale.ROOT)) : SightPainter.Align.CENTER,
                    formula(o, "max_width"), type == Type.IMAGE ? text(o, "texture") : "", bulk);
        }

        /** Rows of plain numbers, null when they have to be worked out one by one. */
        private SightBulk bulk(JsonObject o, Type type) {
            if (type != Type.LINES && type != Type.FILLS || o.has("clip") || o.has("mirror")) return null;
            JsonArray rows = array(o, type == Type.LINES ? "lines" : "fills");
            int each = type == Type.LINES ? 4 : 8;
            if (type == Type.LINES && rows.size() < BULK) return null;
            float[] points = new float[rows.size() * each];
            for (int i = 0; i < rows.size(); i++) {
                if (!rows.get(i).isJsonArray() || rows.get(i).getAsJsonArray().size() != each) return null;
                JsonArray row = rows.get(i).getAsJsonArray();
                for (int j = 0; j < each; j++) {
                    if (!row.get(j).isJsonPrimitive() || !row.get(j).getAsJsonPrimitive().isNumber()) return null;
                    points[i * each + j] = row.get(j).getAsFloat();
                }
            }
            return new SightBulk(points, type == Type.FILLS, colors(o, rows.size()));
        }

        /** Splits a text at its {formula:format} holes; returns what follows the last. */
        private String holes(String text, List<Hole> out) {
            Matcher m = HOLE.matcher(text);
            int end = 0;
            while (m.find()) {
                String source = m.group(1), format = "";
                Formula f = null;
                Matcher split = FORMAT.matcher(source);
                if (split.matches()) {
                    try {
                        f = Formula.parse(split.group(1), uses);
                        format = split.group(2).matches("\\+?0[1-9]") ? split.group(2).replaceFirst("0[1-9]$", "0".repeat(split.group(2).charAt(split.group(2).length() - 1) - '0')) : split.group(2);
                    } catch (IllegalArgumentException e) {
                        f = null; // "a ? 1 : 0" ends like a format and is none
                    }
                }
                if (f == null) f = parse(source);
                out.add(new Hole(text.substring(end, m.start()), f, format));
                end = m.end();
            }
            return text.substring(end);
        }

        private Formula parse(String source) {
            try {
                return Formula.parse(source, uses);
            } catch (IllegalArgumentException e) {
                throw bad(e.getMessage());
            }
        }

        private Formula formula(JsonElement e) {
            if (!e.isJsonPrimitive()) throw bad("a number or a formula expected, not " + e);
            if (e.getAsJsonPrimitive().isNumber()) return Formula.constant(e.getAsDouble());
            return e.getAsJsonPrimitive().isBoolean() ? Formula.constant(e.getAsBoolean()) : parse(e.getAsString());
        }

        private Formula formula(JsonObject o, String key) {
            return o.has(key) ? formula(o.get(key)) : null;
        }

        private Formula[] formulas(JsonElement list) {
            Formula[] f = new Formula[list.getAsJsonArray().size()];
            for (int i = 0; i < f.length; i++) f[i] = formula(list.getAsJsonArray().get(i));
            return f;
        }

        private List<Window> windows(JsonObject o) {
            if (!o.has("clip")) return List.of();
            List<Window> out = new ArrayList<>();
            JsonArray list = o.get("clip").isJsonArray() ? o.getAsJsonArray("clip") : new JsonArray();
            if (list.isEmpty()) list.add(o.get("clip"));
            for (JsonElement w : list) {
                if (!w.isJsonObject()) throw bad("clip must be {\"box\": [..]} or {\"circle\": [..]} or {\"ellipse\": [..]}");
                JsonObject c = w.getAsJsonObject();
                out.add(c.has("circle") ? new Window(point(c, "circle", 3), true) : c.has("ellipse") ? new Window(point(c, "ellipse", 4), true) : new Window(point(c, "box", 4), false));
            }
            return List.copyOf(out);
        }

        private Map<String, Formula> formulas(JsonObject o, String key, String at) {
            Map<String, Formula> out = new LinkedHashMap<>();
            if (o.has(key)) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
                own.add(e.getKey());
                out.put(e.getKey(), formula(e.getValue()));
            }
            return out;
        }

        private Formula[] point(JsonObject o, String key, int size) {
            if (!o.has(key) || !o.get(key).isJsonArray() || o.getAsJsonArray(key).size() != size) throw bad("\"" + key + "\" must be " + size + " numbers");
            return formulas(o.get(key));
        }

        private Formula[][] rows(JsonObject o, String key, int least, int most) {
            JsonArray list = array(o, key);
            Formula[][] f = new Formula[list.size()][];
            for (int i = 0; i < f.length; i++) {
                f[i] = formulas(list.get(i));
                if (f[i].length < least || f[i].length > most) throw bad(key + "[" + i + "] has " + f[i].length + " numbers");
            }
            return f;
        }

        /** "colors" beside "fills": one for each quad, "" for the element's own. */
        private int[] colors(JsonObject o, int rows) {
            if (!o.has("colors")) return null;
            JsonArray list = array(o, "colors");
            if (list.size() != rows) throw bad("colors: one for each row");
            int[] out = new int[rows];
            boolean any = false;
            for (int i = 0; i < rows; i++) {
                String c = list.get(i).getAsString();
                if (!c.isEmpty()) any |= (out[i] = color(c)) != 0;
            }
            return any ? out : null;
        }

        private JsonArray array(JsonObject o, String key) {
            if (!o.has(key) || !o.get(key).isJsonArray()) throw bad("\"" + key + "\" must be a list");
            return o.getAsJsonArray(key);
        }

        private String text(JsonObject o, String key) {
            if (!o.has(key) || !o.get(key).isJsonPrimitive()) throw bad("\"" + key + "\" is needed");
            return o.get(key).getAsString();
        }

        private static boolean flag(JsonObject o, String key) {
            return o.has(key) && o.get(key).getAsBoolean();
        }

        private int color(String c) {
            if (c.equals("palette")) return PALETTE;
            if (!c.matches("#[0-9a-fA-F]{6}")) throw bad("a colour is \"#RRGGBB\" or \"palette\", not " + c);
            return 0xFF000000 | Integer.parseInt(c.substring(1), 16);
        }
    }
}
