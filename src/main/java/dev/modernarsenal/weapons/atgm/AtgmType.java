package dev.modernarsenal.weapons.atgm;

import com.google.gson.JsonObject;
import dev.modernarsenal.weapons.navy.UnderwaterBlast;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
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
 * One with a {@code torpedo} part runs in water ({@link Torpedo}) and has no jet; with {@code modules} in it the numbers
 * are a base that each stack's {@link TorpedoBuild} completes.
 */
public record AtgmType(ResourceLocation id, ResourceLocation ammo, double launchSpeed, int boostTicks, double boostAccel,
                       int sustainTicks, double sustainAccel, double maxSpeed, int lifeTicks, double maxG,
                       double penetrationMm, boolean tandem, float blast, boolean wire, double overfly, double armDistance,
                       boolean fireAndForget, boolean laser, @Nullable Torpedo torpedo) {

    /**
     * Runs {@code depth} blocks under the surface and is armed after {@code arm} blocks; {@code seekerRange} 0 is a
     * straight runner, else it hears hulls that far within the cone; {@code fuse} blocks under a keel it goes off, 0
     * only on a hit. A {@code remote} one also goes off on command. {@code noise} scales how far a sonar hears it.
     */
    public record Torpedo(double depth, double arm, double seekerRange, double seekerCos, double fuse,
                          UnderwaterBlast.Charge charge, boolean remote, double noise, @Nullable Modules modules) {

        private static Torpedo parse(JsonObject o) {
            return new Torpedo(GsonHelper.getAsDouble(o, "depth"), GsonHelper.getAsDouble(o, "arm_distance"),
                    GsonHelper.getAsDouble(o, "seeker_range", 0), cone(GsonHelper.getAsDouble(o, "seeker_cone", 90)),
                    GsonHelper.getAsDouble(o, "fuse"), blastCharge(o), false, 1,
                    o.has("modules") ? Modules.parse(GsonHelper.getAsJsonObject(o, "modules")) : null);
        }
    }

    /** What the modules of a modular torpedo add: a charge section to the blast, an engine and a fuel section to the run. */
    public record Modules(UnderwaterBlast.Charge perCharge, Engine gas, Engine electric, double seekerRange,
                          double seekerCos, double seekerG) {

        private static Modules parse(JsonObject o) {
            JsonObject head = GsonHelper.getAsJsonObject(o, "acoustic");
            return new Modules(blastCharge(GsonHelper.getAsJsonObject(o, "charge")),
                    Engine.parse(GsonHelper.getAsJsonObject(o, "gas")), Engine.parse(GsonHelper.getAsJsonObject(o, "electric")),
                    GsonHelper.getAsDouble(head, "seeker_range"), cone(GsonHelper.getAsDouble(head, "seeker_cone")),
                    GsonHelper.getAsDouble(head, "max_g"));
        }
    }

    public record Engine(double maxSpeed, int ticksPerFuel, double noise) {

        private static Engine parse(JsonObject o) {
            return new Engine(GsonHelper.getAsDouble(o, "max_speed"), GsonHelper.getAsInt(o, "ticks_per_fuel"),
                    GsonHelper.getAsDouble(o, "noise"));
        }
    }

    private static double cone(double degrees) {
        return Math.cos(Math.toRadians(degrees / 2));
    }

    private static UnderwaterBlast.Charge blastCharge(JsonObject o) {
        return new UnderwaterBlast.Charge(GsonHelper.getAsDouble(o, "blast_radius"),
                GsonHelper.getAsDouble(o, "blast_pressure"), GsonHelper.getAsDouble(o, "blast_energy"));
    }

    /** This kind as the round {@code stack} was built; itself for anything but a modular torpedo. */
    AtgmType of(ItemStack stack) {
        if (torpedo == null || torpedo.modules == null) return this;
        Modules m = torpedo.modules;
        TorpedoBuild build = TorpedoItem.build(stack);
        Engine engine = build.electric() ? m.electric : m.gas;
        UnderwaterBlast.Charge base = torpedo.charge, each = m.perCharge;
        int n = build.charge();
        Torpedo run = new Torpedo(build.depth(), torpedo.arm, build.acoustic() ? m.seekerRange : 0, m.seekerCos,
                build.fuse() == TorpedoBuild.Fuse.MAGNETIC ? torpedo.fuse : 0,
                new UnderwaterBlast.Charge(base.radius() + n * each.radius(), base.pressure() + n * each.pressure(),
                        base.energy() + n * each.energy()),
                build.fuse() == TorpedoBuild.Fuse.REMOTE, engine.noise, m);
        return new AtgmType(id, ammo, launchSpeed, boostTicks, boostAccel, sustainTicks, sustainAccel, engine.maxSpeed,
                engine.ticksPerFuel * build.fuel(), build.acoustic() ? m.seekerG : maxG, penetrationMm, tandem, blast,
                wire, overfly, armDistance, fireAndForget, laser, run);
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
