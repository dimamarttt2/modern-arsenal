package dev.modernarsenal.optics.sight;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * What a sight file's {@code look} makes of the picture, in the sight and on a monitor's map alike.
 *
 * @param day     of the day picture, null: as it is
 * @param thermal colours from cold to hot, evenly apart, null: the palette chosen in the game
 */
public record Look(@Nullable Day day, int @Nullable [] thermal) {

    public static final Look NONE = new Look(null, null);
    public static final int MOST_COLORS = 8;

    /** {@code c = tint * (lift + gain * mix(grey, colour, saturation))}, then grain and darker corners. */
    public record Day(float saturation, float lift, float gain, int tint, float grain, float vignette) {

        /** What {@code "tv": true} says: a black and white camera, washed out. */
        public static final Day TV = new Day(0, 0.30f, 0.80f, 0xFFFFFF, 0.03f, 0.35f);

        /** A colour as this picture shows it, grain and corners aside. */
        public int apply(int argb) {
            float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
            float grey = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            return argb & 0xFF000000 | channel(grey, r, tint >> 16) << 16 | channel(grey, g, tint >> 8) << 8 | channel(grey, b, tint);
        }

        private int channel(float grey, float c, int shade) {
            float v = (lift + gain * (grey + (c - grey) * saturation)) * (shade & 255) / 255f;
            return Math.round(Math.max(0, Math.min(1, v)) * 255);
        }
    }

    /** The colour of this much warmth, 0 to 1, by {@link #thermal}, as ARGB. */
    public int heat(float heat) {
        float at = Math.max(0, Math.min(1, heat)) * (thermal.length - 1);
        int low = Math.min((int) at, thermal.length - 2);
        float t = at - low;
        int argb = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = thermal[low] >> shift & 255, b = thermal[low + 1] >> shift & 255;
            argb |= Math.round(a + (b - a) * t) << shift;
        }
        return argb;
    }

    /** Of a whole sight file: its {@code look}, or what {@code tv} stands for. */
    public static Look parse(JsonObject sight) {
        Day day = sight.has("tv") && sight.get("tv").getAsBoolean() ? Day.TV : null;
        int[] thermal = null;
        if (sight.has("look")) {
            JsonObject look = object(sight, "look", Set.of("day", "thermal"));
            if (look.has("day")) {
                JsonObject d = object(look, "day", Set.of("saturation", "lift", "gain", "tint", "grain", "vignette"));
                day = new Day(number(d, "saturation", 1, 0, 2), number(d, "lift", 0, -1, 1), number(d, "gain", 1, 0, 4),
                        d.has("tint") ? color(d.get("tint").getAsString()) : 0xFFFFFF, number(d, "grain", 0, 0, 1), number(d, "vignette", 0, 0, 1));
            }
            if (look.has("thermal")) {
                JsonObject t = object(look, "thermal", Set.of("colors"));
                JsonArray list = t.has("colors") ? t.getAsJsonArray("colors") : new JsonArray();
                if (list.size() < 2 || list.size() > MOST_COLORS) throw new IllegalArgumentException("look.thermal.colors: 2 to " + MOST_COLORS + " colours");
                thermal = new int[list.size()];
                for (int i = 0; i < thermal.length; i++) thermal[i] = color(list.get(i).getAsString());
            }
        }
        return day == null && thermal == null ? NONE : new Look(day, thermal);
    }

    private static JsonObject object(JsonObject in, String name, Set<String> keys) {
        if (!in.get(name).isJsonObject()) throw new IllegalArgumentException(name + ": must be an object");
        JsonObject o = in.getAsJsonObject(name);
        for (String key : o.keySet()) if (!keys.contains(key)) throw new IllegalArgumentException(name + ": no field \"" + key + "\"");
        return o;
    }

    private static float number(JsonObject o, String key, float usual, float min, float max) {
        float v = o.has(key) ? o.get(key).getAsFloat() : usual;
        if (!(v >= min && v <= max)) throw new IllegalArgumentException(key + ": " + min + " to " + max);
        return v;
    }

    private static int color(String c) {
        if (!c.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("a colour of a look is \"#RRGGBB\", not " + c);
        return Integer.parseInt(c.substring(1), 16);
    }
}
