package dev.modernarsenal.weapons.navy;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** The Sable bodies standing in water, as sound finds them. */
public final class Hulls {

    /**
     * @param mark      its middle, brought under the surface when it is above
     * @param depth     of its top under the surface, 0 for one that shows above it
     * @param speed     blocks a second
     */
    public record Hull(SubLevel body, AABB box, Vec3 mark, double depth, double speed) {}

    private record Way(Vec3 at, long tick, double speed) {}

    /** Smaller bodies are debris. */
    private static final double LEAST = 3;
    /** Ticks a speed is measured over, and after which the place before is forgotten. */
    private static final int MEASURE = 5, FORGET = 40;

    private static final Map<SubLevel, Way> WAYS = new WeakHashMap<>();

    /** Hulls within {@code range} of a point, but for those joined to {@code own}; bodies joined together are one hull, by the largest. */
    public static List<Hull> near(ServerLevel level, Vec3 from, double range, UUID own) {
        List<Hull> out = new ArrayList<>();
        Set<SubLevel> counted = new HashSet<>();
        List<SubLevel> bodies = new ArrayList<>(SubLevelContainer.getContainer(level).getAllSubLevels());
        bodies.removeIf(SubLevel::isRemoved);
        bodies.sort(Comparator.comparingDouble(b -> -b.boundingBox().toMojang().getSize()));
        for (SubLevel body : bodies) {
            if (counted.contains(body)) continue;
            AABB box = body.boundingBox().toMojang();
            Vec3 centre = box.getCenter(), keel = new Vec3(centre.x, box.minY + 0.2, centre.z);
            if (box.getSize() < LEAST || centre.distanceToSqr(from) > range * range || !Water.at(level, keel) || joined(body, own)) continue;
            counted.addAll(SubLevelHelper.getConnectedChain(body));
            double surface = Water.surface(level, keel);
            out.add(new Hull(body, box, new Vec3(centre.x, Math.max(keel.y, Math.min(centre.y, surface - 1)), centre.z),
                    Math.max(0, surface - box.maxY), speed(level, body, centre)));
        }
        return out;
    }

    public static boolean joined(SubLevel body, UUID own) {
        return own != null && SubLevelHelper.getConnectedChain(body).stream().anyMatch(b -> b.getUniqueId().equals(own));
    }

    /** Measured between two calls: nothing moves at the first one. */
    public static double speed(ServerLevel level, SubLevel body, Vec3 centre) {
        long now = level.getGameTime();
        Way last = WAYS.get(body);
        long passed = last == null ? Long.MAX_VALUE : now - last.tick;
        if (passed >= 0 && passed < MEASURE) return last.speed;
        double speed = passed < 0 || passed > FORGET ? 0 : centre.distanceTo(last.at) / passed * 20;
        WAYS.put(body, new Way(centre, now, speed));
        return speed;
    }

    private Hulls() {}
}
