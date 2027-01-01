package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.sight.Look;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * How a sight looks, read from {@code assets/<ns>/sights/<id>.json}. Lengths are pixels of a 1080 px high screen,
 * from its centre, y down; the reticle sits on the bore (or the impact point), corner marks on the screen centre.
 *
 * @param vignette    16:9 texture over the picture, the sides of a wider screen black
 * @param frameAspect when above 0, black bars outside a picture this wide (width / height)
 * @param continuous  the wheel zooms smoothly from the first step's magnification to the last one's
 * @param angular     the reticle grows with the magnification, as one in the front focal plane
 * @param fixedWidth  strokes and circles of an angular reticle keep their width, as a drawn (electronic) one
 * @param look        what the file makes of the picture: the day channel's tone ({@link TvView}), a thermal palette of its own
 * @param osd         a thermal camera's black strip at the bottom: date, time and three level bars
 * @param dial        a range scale on a disc that turns the range under a fixed index
 * @param ladders     range marks from the flights of what is loaded
 * @param rangeLine   a line the range set lifts by the angle the loaded round falls, read against the scales
 * @param lead        side marks for a crossing target, from the loaded round's time of flight to the range set
 * @param stadia      a rangefinder scale by the height of the target
 */
public record SightStyle(@Nullable ResourceLocation vignette, float frameAspect, Hud hud, Readout readout,
                         boolean continuous, boolean angular, boolean fixedWidth, Look look, boolean osd, List<Step> steps, @Nullable Dial dial,
                         List<Ladder> ladders, @Nullable RangeLine rangeLine, @Nullable Lead lead, @Nullable Stadia stadia) {

    /** The eyepiece's apparent field, degrees: a magnification m shows the world 2·atan(tan(field/2)/m) high. */
    public static final double APPARENT_FIELD = 50;

    /**
     * READOUT: ready box, a line and four range digits under the reticle. READY_BOX: a square at the lower left of the centre, filled when the gun is laid.
     * TIS: the M1's thermal sight, a heading tape in a box with the field of view, big range digits at the bottom, the
     * round and ready in the lower corners, in the readout's colour.
     */
    public enum Hud { NONE, READOUT, READY_BOX, TIS }

    public record Readout(float y, float scale, int color) {}

    /**
     * A range scale on a disc about {x, y}, turned so the range stands under the index straight below the centre:
     * a tick every 1/{@code minor} km, longer ones with the km number at each km.
     *
     * @param minor     ticks per km
     * @param tick      {inner, outer} radius of a tick, {inner, outer} of a km tick
     * @param label     {radius, degrees past its tick, size} of the km numbers
     * @param clip      ticks further than this from the screen centre are hidden by the eyepiece
     */
    public record Dial(float x, float y, float degreesPerKm, int km, int minor, float[] tick, float[] label, float width,
                       float clip, int color) {}

    /**
     * Range marks every {@code every} hundred blocks from {@code from} to {@code to} hundred, each off {x, y} by the
     * angle the flight falls (below, or above when {@code up}) and {@code dx} further right per hundred: a chevron, or a
     * bar {x0, x1} ({@code minorTick} for ranges not a multiple of {@code majorEvery}). Numbers in hundreds at
     * {labelX, labelDy} from the mark, from {@code labelFrom} every {@code labelEvery}. On the reticle the point is from
     * the reticle's centre and grows with it, else from the screen centre. A {@code kind} (Б, О, К) draws only for that
     * kind of round loaded; {@code minZoom} hides it below that magnification.
     */
    public record Ladder(boolean gun, String kind, boolean onReticle, float x, float y, boolean up, float dx, int from,
                         int to, int every, @Nullable float[] tick, @Nullable float[] minorTick, int majorEvery,
                         float tickWidth, float labelX, float labelDy, int labelFrom, int labelEvery, float size,
                         int color, float minZoom) {}

    /** A line {x0..x1} at y on the reticle, lifted by the angle the loaded round falls at the range set. */
    public record RangeLine(float y, float x0, float x1, float width, int color) {}

    /**
     * Side marks on the reticle at y, both ways from its centre: mark i stands where to lay on a target crossing at
     * i·{@code step} km/h, from the loaded round's time of flight to the range set (the default range before). Every
     * {@code chevronEvery}-th mark is a chevron {half width, height}, every {@code longEvery}-th a long tick, the rest
     * short ticks {short, long} hanging down; the speed above every {@code labelEvery}-th, the unit past the last.
     */
    public record Lead(float y, float step, int count, int chevronEvery, int longEvery, float[] chevron, float[] tick,
                       float width, int labelEvery, float labelDy, float size, String unit, int color) {}

    /**
     * A rangefinder scale on the reticle: a base line at y and a mark for each range from {@code from} to {@code to}
     * hundred blocks every {@code every}, {@code dx} apart from x on: a foot of half width {@code foot} as high above the
     * line as a target {@code height} blocks tall stands at that range, a stem {@code stem} up from it and the range in
     * hundreds over it; the height under the line's end.
     */
    public record Stadia(float x, float y, float dx, float height, int from, int to, int every, float foot, float stem,
                         float width, float size, int color) {}

    /**
     * One magnification and what it shows. A step with {@code reticleFrom} draws that step's reticle.
     *
     * @param rects    filled boxes {x0, y0, x1, y1}
     * @param lines    strokes {x0, y0, x1, y1, width}
     * @param rings    circles {x, y, radius, width}
     * @param brackets corners {half width, half height, leg x, leg y, width} around the next narrower field
     * @param texts    numbers and letters of the scales, centred on a point
     * @param labels   boxes of the sight's display, fixed on the screen
     * @param ringColor colour of the circles, 0 for the step's colour
     */
    public record Step(double magnification, int color, boolean palette, float scale, int reticleFrom,
                       @Nullable ResourceLocation texture, List<float[]> rects, List<float[]> lines,
                       List<float[]> rings, @Nullable float[] brackets, List<Text> texts, List<Label> labels, int ringColor) {}

    public record Text(float x, float y, float size, String text) {}

    /**
     * A filled box {x0, y0, x1, y1} with text centred in it; {round} and {range} stand for the loaded round and the
     * range, {round_en} for the round as AP, HE, HEAT. A label marked ready shows only when the gun is laid. Fill 0 draws no box.
     */
    public record Label(float[] box, String text, float size, int color, int fill, boolean ready) {}

    public static final SightStyle FALLBACK = new SightStyle(null, 0, Hud.NONE, new Readout(0, 1, -1), false, false, false, Look.NONE, false,
            List.of(new Step(4, 0, true, 1, -1, null, List.of(new float[]{-150, -1, 150, 1}, new float[]{-1, -80, 1, 80}),
                    List.of(), List.of(), null, List.of(), List.of(), 0)), null, List.of(), null, null, null);

    /** Vertical field of view at a magnification, degrees. */
    public static double field(double magnification) {
        return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(APPARENT_FIELD) / 2) / magnification));
    }

    public Step step(int index) {
        return steps.get(Math.max(0, Math.min(steps.size() - 1, index)));
    }

    /** The step whose reticle a step draws. */
    public Step source(Step step) {
        return step.reticleFrom() >= 0 ? step(step.reticleFrom()) : step;
    }

    public double minZoom() {
        return steps.getFirst().magnification();
    }

    public double maxZoom() {
        return steps.getLast().magnification();
    }

    static SightStyle parse(JsonObject json) {
        Readout readout = new Readout(0, 1, -1);
        if (json.has("readout")) {
            JsonObject r = GsonHelper.getAsJsonObject(json, "readout");
            readout = new Readout(GsonHelper.getAsFloat(r, "y"), GsonHelper.getAsFloat(r, "scale", 1),
                    color(GsonHelper.getAsString(r, "color", "#FFFFFF")));
        }
        List<Step> steps = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "steps")) {
            JsonObject s = e.getAsJsonObject();
            String color = GsonHelper.getAsString(s, "color", "palette");
            steps.add(new Step(GsonHelper.getAsDouble(s, "magnification"), "palette".equals(color) ? 0 : color(color),
                    "palette".equals(color), GsonHelper.getAsFloat(s, "scale", 1), GsonHelper.getAsInt(s, "reticle_from", -1),
                    s.has("texture") ? ResourceLocation.parse(GsonHelper.getAsString(s, "texture")) : null,
                    numbers(s, "rects"), numbers(s, "lines"), numbers(s, "rings"),
                    s.has("brackets") ? floats(GsonHelper.getAsJsonArray(s, "brackets")) : null, texts(s), labels(s),
                    s.has("ring_color") ? color(GsonHelper.getAsString(s, "ring_color")) : 0));
        }
        if (steps.isEmpty()) throw new IllegalArgumentException("a sight needs at least one step");
        return new SightStyle(json.has("vignette") ? ResourceLocation.parse(GsonHelper.getAsString(json, "vignette")) : null,
                GsonHelper.getAsFloat(json, "frame_aspect", 0),
                Hud.valueOf(GsonHelper.getAsString(json, "hud", "none").toUpperCase()), readout,
                GsonHelper.getAsBoolean(json, "continuous", false), GsonHelper.getAsBoolean(json, "angular", false),
                GsonHelper.getAsBoolean(json, "fixed_width", false), Look.parse(json),
                GsonHelper.getAsBoolean(json, "osd", false), List.copyOf(steps), dial(json), ladders(json),
                rangeLine(json), lead(json), stadia(json));
    }

    private static Lead lead(JsonObject json) {
        if (!json.has("lead")) return null;
        JsonObject l = GsonHelper.getAsJsonObject(json, "lead");
        return new Lead(GsonHelper.getAsFloat(l, "y", 0), GsonHelper.getAsFloat(l, "step"), GsonHelper.getAsInt(l, "count"),
                GsonHelper.getAsInt(l, "chevron_every"), GsonHelper.getAsInt(l, "long_every", 1),
                floats(GsonHelper.getAsJsonArray(l, "chevron")), floats(GsonHelper.getAsJsonArray(l, "tick")),
                GsonHelper.getAsFloat(l, "width", 1), GsonHelper.getAsInt(l, "label_every", 1),
                GsonHelper.getAsFloat(l, "label_dy", -8), GsonHelper.getAsFloat(l, "size", 9),
                GsonHelper.getAsString(l, "unit", ""), color(GsonHelper.getAsString(l, "color", "#000000")));
    }

    private static Stadia stadia(JsonObject json) {
        if (!json.has("stadia")) return null;
        JsonObject s = GsonHelper.getAsJsonObject(json, "stadia");
        return new Stadia(GsonHelper.getAsFloat(s, "x"), GsonHelper.getAsFloat(s, "y"), GsonHelper.getAsFloat(s, "dx"),
                GsonHelper.getAsFloat(s, "height"), GsonHelper.getAsInt(s, "from"), GsonHelper.getAsInt(s, "to"),
                GsonHelper.getAsInt(s, "every"), GsonHelper.getAsFloat(s, "foot"), GsonHelper.getAsFloat(s, "stem"),
                GsonHelper.getAsFloat(s, "width", 1), GsonHelper.getAsFloat(s, "size", 10),
                color(GsonHelper.getAsString(s, "color", "#000000")));
    }

    private static Dial dial(JsonObject json) {
        if (!json.has("dial")) return null;
        JsonObject d = GsonHelper.getAsJsonObject(json, "dial");
        float[] at = floats(GsonHelper.getAsJsonArray(d, "center"));
        return new Dial(at[0], at[1], GsonHelper.getAsFloat(d, "degrees_per_km"), GsonHelper.getAsInt(d, "km"),
                GsonHelper.getAsInt(d, "minor"), floats(GsonHelper.getAsJsonArray(d, "tick")),
                floats(GsonHelper.getAsJsonArray(d, "label")), GsonHelper.getAsFloat(d, "width", 2),
                GsonHelper.getAsFloat(d, "clip"), color(GsonHelper.getAsString(d, "color", "#000000")));
    }

    private static List<Ladder> ladders(JsonObject json) {
        if (!json.has("ladders")) return List.of();
        List<Ladder> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "ladders")) {
            JsonObject l = e.getAsJsonObject();
            out.add(new Ladder("gun".equals(GsonHelper.getAsString(l, "weapon")), GsonHelper.getAsString(l, "kind", ""),
                    GsonHelper.getAsBoolean(l, "on_reticle", false), GsonHelper.getAsFloat(l, "x"),
                    GsonHelper.getAsFloat(l, "y", 0), GsonHelper.getAsBoolean(l, "up", false), GsonHelper.getAsFloat(l, "dx", 0),
                    GsonHelper.getAsInt(l, "from"), GsonHelper.getAsInt(l, "to"), GsonHelper.getAsInt(l, "every", 1),
                    l.has("tick") ? floats(GsonHelper.getAsJsonArray(l, "tick")) : null,
                    l.has("minor_tick") ? floats(GsonHelper.getAsJsonArray(l, "minor_tick")) : null,
                    GsonHelper.getAsInt(l, "major_every", 1), GsonHelper.getAsFloat(l, "tick_width", 1),
                    GsonHelper.getAsFloat(l, "label_x"), GsonHelper.getAsFloat(l, "label_dy", 3),
                    GsonHelper.getAsInt(l, "label_from", 0), GsonHelper.getAsInt(l, "label_every", 2),
                    GsonHelper.getAsFloat(l, "size", 10), color(GsonHelper.getAsString(l, "color", "#000000")),
                    GsonHelper.getAsFloat(l, "min_zoom", 0)));
        }
        return List.copyOf(out);
    }

    private static RangeLine rangeLine(JsonObject json) {
        if (!json.has("range_line")) return null;
        JsonObject r = GsonHelper.getAsJsonObject(json, "range_line");
        return new RangeLine(GsonHelper.getAsFloat(r, "y"), GsonHelper.getAsFloat(r, "x0"), GsonHelper.getAsFloat(r, "x1"),
                GsonHelper.getAsFloat(r, "width", 1), color(GsonHelper.getAsString(r, "color", "#000000")));
    }

    private static List<float[]> numbers(JsonObject o, String key) {
        if (!o.has(key)) return List.of();
        List<float[]> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, key)) out.add(floats(e.getAsJsonArray()));
        return List.copyOf(out);
    }

    private static List<Text> texts(JsonObject o) {
        if (!o.has("texts")) return List.of();
        List<Text> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "texts")) {
            JsonObject t = e.getAsJsonObject();
            out.add(new Text(GsonHelper.getAsFloat(t, "x"), GsonHelper.getAsFloat(t, "y"), GsonHelper.getAsFloat(t, "size"),
                    GsonHelper.getAsString(t, "text")));
        }
        return List.copyOf(out);
    }

    private static List<Label> labels(JsonObject o) {
        if (!o.has("labels")) return List.of();
        List<Label> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "labels")) {
            JsonObject l = e.getAsJsonObject();
            float[] box = floats(GsonHelper.getAsJsonArray(l, "box"));
            String fill = GsonHelper.getAsString(l, "fill", "#000000");
            out.add(new Label(box, GsonHelper.getAsString(l, "text", ""), GsonHelper.getAsFloat(l, "size", (box[3] - box[1]) * 0.75F),
                    color(GsonHelper.getAsString(l, "color", "#FFFFFF")), "none".equals(fill) ? 0 : color(fill),
                    GsonHelper.getAsBoolean(l, "ready", false)));
        }
        return List.copyOf(out);
    }

    private static float[] floats(JsonArray a) {
        float[] f = new float[a.size()];
        for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
        return f;
    }

    private static int color(String hex) {
        return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
    }
}
