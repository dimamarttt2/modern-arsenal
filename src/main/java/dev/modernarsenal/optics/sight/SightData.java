package dev.modernarsenal.optics.sight;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * What a sight is drawn from at one moment: the named values of {@link #NAMES}, the numbers scripts give by name, the
 * flights of the gun's loaded round, the machine gun's and the gun's rounds by kind (AP, HEAT, HE), the magnification and the zoom step (from 1). {@code shift}: how
 * far the reticle is moved down, pixels of a 1080 px screen; the points are where elements placed there are drawn from.
 */
public record SightData(Map<String, Object> values, Map<String, Float> sensors, Flight gun, Flight mg, Map<String, Flight> kinds, double zoom, int step,
                        double shift, Map<String, double[]> points) {

    /** Every value a sight file can name; tools/sight/core.js explains them. */
    public static final Set<String> NAMES = Set.of("range", "zoom", "step", "fov", "drawn_zoom", "heading", "elevation", "roll", "hull_roll", "hull_pitch",
            "turret", "turret_min", "turret_max", "gun_elevation", "gun_pitch", "gun_min", "gun_max", "hull_speed", "target_range", "target_speed", "pierce", "blast", "speed", "ammo", "reload", "queue",
            "weapon", "weapons", "channel", "channels", "laser_bearing", "seconds", "hour", "minute", "second", "day", "month", "year",
            "round", "round_local", "round_name", "ap_name", "heat_name", "he_name", "mg_name", "ap_ammo", "heat_ammo", "he_ammo", "mg_ammo", "sight_view", "round_short", "guns_ready", "guns_total", "shell1_name", "shell1_ammo", "shell1_loaded", "shell2_name", "shell2_ammo", "shell2_loaded", "shell3_name", "shell3_ammo", "shell3_loaded", "shell4_name", "shell4_ammo", "shell4_loaded", "mg_heat", "mg_overheated", "mg_rpm", "missiles", "missile_tubes", "altitude", "hull_heading", "drive", "autoalign", "weapon_name", "channel_name", "ready", "loaded", "locked", "laser", "missile", "thermal");

    /** Angles below and to the right of the line of sight and ticks of flight, each at every {@code step} metres. */
    public record Flight(float[] drops, float[] sides, float[] ticks, double step) {

        public static final Flight NONE = new Flight(new float[0], new float[0], new float[0]);

        /** Every 100 metres, as the range scales of the built-in sights have it. */
        public Flight(float[] drops, float[] sides, float[] ticks) {
            this(drops, sides, ticks, 100);
        }

        double drop(double range) {
            return along(drops, range);
        }

        double side(double range) {
            return along(sides, range);
        }

        double seconds(double range) {
            return along(ticks, range) / 20;
        }

        /** Between the steps: 0 at the muzzle, the last value past the end. */
        private double along(float[] values, double range) {
            if (values.length == 0 || Double.isNaN(range)) return Double.NaN;
            if (range <= 0) return 0;
            double at = Math.min(range / step, values.length);
            int i = (int) Math.floor(at);
            double a = i == 0 ? 0 : values[i - 1];
            return at == i ? a : a + (values[i] - a) * (at - i);
        }
    }

    /** Nothing known but the magnification: a sight that is not a channel's. */
    public static SightData bare(double zoom) {
        return new SightData(new HashMap<>(), Map.of(), Flight.NONE, Flight.NONE, Map.of(), zoom, 1, 0, Map.of());
    }

    Flight flight(String kind) {
        return kinds.getOrDefault(kind, kind.equals(values.get("round")) ? gun : Flight.NONE);
    }

    double range() {
        return Formula.number(values.getOrDefault("range", Double.NaN));
    }

    double sensor(String name) {
        Float v = sensors.get(name);
        return v == null ? Double.NaN : v;
    }
}
