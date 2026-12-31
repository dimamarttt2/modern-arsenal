package dev.modernarsenal.weapons.atgm;

import com.google.gson.JsonObject;
import dev.modernarsenal.weapons.navy.UnderwaterBlast;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

/**
 * A kind of guided missile, from {@code data/<ns>/modernarsenal_atgm/<id>.json}. Speeds are in blocks per tick,
 * times in ticks: it leaves at {@code launchSpeed}, the boost adds {@code boostAccel} a tick for {@code boostTicks},
 * the sustainer {@code sustainAccel} until {@code sustainTicks}, never past {@code maxSpeed}; after the motors it
 * glides and falls. It turns no harder than {@code maxG} g and is gone after {@code lifeTicks}. The warhead pierces
 * {@code penetrationMm} of steel; a tandem one sets reactive armour off with its precursor first.
 * A {@code wire} one trails its command wire from the tube.
 * A {@code laser} one rides a laser beam, which laser receivers on the target notice.
 * One with {@code overfly} flies that many blocks above its target and fires down into what it passes over
 * ({@link AtgmOverfly}), once it is {@code armDistance} blocks out. A {@code fireAndForget} one takes the lock on a
 * Sable body and follows it without the sight: with {@code overfly} a top-attack one climbs to an arch that crests
 * {@code overfly} blocks over the target and dives steeply onto it; without {@code overfly} it flies straight at it.
 * One with a {@code torpedo} part runs in water ({@link Torpedo}) and has no jet.
 */
public record AtgmType(ResourceLocation id, ResourceLocation ammo, double launchSpeed, int boostTicks, double boostAccel,
                       int sustainTicks, double sustainAccel, double maxSpeed, int lifeTicks, double maxG,
                       double penetrationMm, boolean tandem, float blast, boolean wire, double overfly, double armDistance,
                       boolean fireAndForget, boolean laser, @Nullable Torpedo torpedo) {

    /**
     * Runs {@code depth} blocks under the surface and is armed after {@code arm} blocks; {@code seekerRange} 0 is a
     * straight runner, else it hears hulls that far within the cone; {@code fuse} blocks under a keel it goes off.
     */
    public record Torpedo(double depth, double arm, double seekerRange, double seekerCos, double fuse, UnderwaterBlast.Charge charge) {

        private static Torpedo parse(JsonObject o) {
            return new Torpedo(GsonHelper.getAsDouble(o, "depth"), GsonHelper.getAsDouble(o, "arm_distance"),
                    GsonHelper.getAsDouble(o, "seeker_range", 0), Math.cos(Math.toRadians(GsonHelper.getAsDouble(o, "seeker_cone", 90) / 2)),
                    GsonHelper.getAsDouble(o, "fuse"), new UnderwaterBlast.Charge(GsonHelper.getAsDouble(o, "blast_radius"),
                    GsonHelper.getAsDouble(o, "blast_pressure"), GsonHelper.getAsDouble(o, "blast_energy")));
        }
    }

    static AtgmType parse(ResourceLocation id, JsonObject o) {
        return new AtgmType(id, ResourceLocation.parse(GsonHelper.getAsString(o, "ammo")),
                GsonHelper.getAsDouble(o, "launch_speed"),
                GsonHelper.getAsInt(o, "boost_ticks"), GsonHelper.getAsDouble(o, "boost_accel"),
                GsonHelper.getAsInt(o, "sustain_ticks"), GsonHelper.getAsDouble(o, "sustain_accel"),
                GsonHelper.getAsDouble(o, "max_speed"), GsonHelper.getAsInt(o, "life_ticks"),
                GsonHelper.getAsDouble(o, "max_g"), GsonHelper.getAsDouble(o, "penetration_mm"),
                GsonHelper.getAsBoolean(o, "tandem"), GsonHelper.getAsFloat(o, "blast", 1.5f),
                GsonHelper.getAsBoolean(o, "wire", false),
                GsonHelper.getAsDouble(o, "overfly", 0), GsonHelper.getAsDouble(o, "arm_distance", 0),
                GsonHelper.getAsBoolean(o, "fire_and_forget", false), GsonHelper.getAsBoolean(o, "laser", false),
                o.has("torpedo") ? Torpedo.parse(GsonHelper.getAsJsonObject(o, "torpedo")) : null);
    }
}
