package dev.modernarsenal.compat.mianbao;

import dev.modernarsenal.optics.ballistics.GunTables;
import dev.modernarsenal.ModernArsenal;
import net.mcreator.myfirstmod.entity.LegacyProjectileArrow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How each kind of Mianbao round really flies, measured on its first shots. The rounds are arrows, but each kind's
 * trail procedure changes the flight every tick after the arrow's own step: the VT autocannon round turns gravity off,
 * the HE round adds a push down, the machine gun trajectory swaps one for the other, and there are a hundred kinds.
 * So a fired round is watched for a few ticks: each tick it keeps {@code k} of its speed across and falls by {@code g},
 * {@code v' = k·v − (0, g, 0)}. Until a kind is measured it flies as a plain arrow (0.99, 0.05).
 */
final class MianbaoFlights {

    /** One kind's flight: speed kept each tick, fall each tick. */
    record Physics(double keep, double fall) {}

    static final Physics ARROW = new Physics(0.99, 0.05);
    /** Rounds slower than this are dropped by their trail procedures. */
    static final double MIN_SPEED = 1.0;

    /** The first ticks are left out: an arrow falls by its gravity on its first tick before the trail turns it off. */
    private static final int SKIP_TICKS = 2;
    private static final int SAMPLES = 8;
    private static final double MIN_ACROSS = 0.1;

    private static final Map<ResourceLocation, Physics> MEASURED = new ConcurrentHashMap<>();
    private static final List<Watch> WATCHED = new ArrayList<>();

    private static final class Watch {
        final LegacyProjectileArrow round;
        final ResourceLocation type;
        Vec3 last;
        int lastTick = -1;
        double keep;
        double fall;
        int samples;

        Watch(LegacyProjectileArrow round, ResourceLocation type) {
            this.round = round;
            this.type = type;
        }
    }

    static Physics of(ResourceLocation type) {
        Physics measured = MEASURED.get(type);
        if (measured != null) return measured;
        GunTables.Flight table = GunTables.flight(type);
        return table == null ? ARROW : new Physics(table.keep(), table.fall());
    }

    /** A round just fired: watched unless its kind is measured or one of its kind is already watched. */
    static void watch(LegacyProjectileArrow round) {
        ResourceLocation type = EntityType.getKey(round.getType());
        if (MEASURED.containsKey(type) || WATCHED.stream().anyMatch(w -> w.type.equals(type))) return;
        WATCHED.add(new Watch(round, type));
    }

    static void tick(ServerTickEvent.Post event) {
        if (WATCHED.isEmpty()) return;
        WATCHED.removeIf(w -> {
            LegacyProjectileArrow round = w.round;
            if (round.isRemoved() || round.isInWater()) return true;
            Vec3 v = round.getDeltaMovement();
            // a round held at unloaded chunks does not tick: only one tick's step is a sample
            boolean step = round.tickCount == w.lastTick + 1;
            Vec3 last = w.last;
            w.last = v;
            w.lastTick = round.tickCount;
            if (last == null || !step || round.tickCount <= SKIP_TICKS) return false;
            double across = last.horizontalDistance();
            if (across < MIN_ACROSS) return true;
            double keep = v.horizontalDistance() / across;
            // a round that struck something this tick: the watch is spoilt, the next round of the kind is watched
            if (keep < 0.8 || keep > 1.01) return true;
            w.keep += keep;
            w.fall += keep * last.y - v.y;
            if (++w.samples < SAMPLES) return false;
            Physics physics = new Physics(w.keep / w.samples, w.fall / w.samples);
            MEASURED.put(w.type, physics);
            ModernArsenal.LOGGER.debug("[fcs] {} flies keeping {} of its speed and falling {} a tick", w.type,
                    String.format(Locale.ROOT, "%.4f", physics.keep()), String.format(Locale.ROOT, "%.4f", physics.fall()));
            return true;
        });
    }

    private MianbaoFlights() {}
}
