package dev.modernarsenal.weapons.navy;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The Sable bodies standing in water, as sound finds them. */
public final class Hulls {

    /**
     * @param mark      its middle, brought under the surface when it is above
     * @param depth     of its top under the surface, 0 for one that shows above it
     * @param speed     over the water, blocks a second: heaving and a turning turret are no way
     */
    public record Hull(SubLevel body, AABB box, Vec3 mark, double depth, double speed) {}

    /** Smaller bodies are debris. */
    private static final double LEAST = 3;

    /** Hulls within {@code range} of a point, but for those joined to {@code own}; bodies joined together are one hull, by the largest. */
    public static List<Hull> near(ServerLevel level, Vec3 from, double range, UUID own) {
        List<Hull> out = new ArrayList<>();
        Set<SubLevel> counted = new HashSet<>();
        AABB ownBox = own == null ? null : box(level, own);
        List<SubLevel> bodies = new ArrayList<>(SubLevelContainer.getContainer(level).getAllSubLevels());
        bodies.removeIf(SubLevel::isRemoved);
        bodies.sort(Comparator.comparingDouble(b -> -b.boundingBox().toMojang().getSize()));
        for (SubLevel body : bodies) {
            if (counted.contains(body)) continue;
            AABB box = body.boundingBox().toMojang();
            Vec3 centre = box.getCenter();
            if (box.getSize() < LEAST || centre.distanceToSqr(from) > range * range || joined(body, own)) continue;
            // a part of the own ship on a joint Sable does not know of
            if (ownBox != null && ownBox.contains(centre)) continue;
            Vec3 keel = keel(level, box, centre);
            if (keel == null) continue;
            counted.addAll(SubLevelHelper.getConnectedChain(body));
            double surface = Water.surface(level, keel);
            out.add(new Hull(body, box, new Vec3(centre.x, Math.max(keel.y, Math.min(centre.y, surface - 1)), centre.z),
                    Math.max(0, surface - box.maxY), speed(body)));
        }
        return out;
    }

    /** The lowest water under the middle: a hull aground has its bottom in the sea bed. */
    private static Vec3 keel(ServerLevel level, AABB box, Vec3 centre) {
        for (double y = box.minY + 0.2; y <= centre.y; y++) {
            Vec3 at = new Vec3(centre.x, y, centre.z);
            if (Water.at(level, at)) return at;
        }
        return null;
    }

    private static AABB box(ServerLevel level, UUID body) {
        SubLevel found = SubLevelContainer.getContainer(level).getSubLevel(body);
        return found == null ? null : found.boundingBox().toMojang();
    }

    public static boolean joined(SubLevel body, UUID own) {
        return own != null && SubLevelHelper.getConnectedChain(body).stream().anyMatch(b -> b.getUniqueId().equals(own));
    }

    public static double speed(SubLevel body) {
        return body instanceof ServerSubLevel server ? Math.hypot(server.latestLinearVelocity.x, server.latestLinearVelocity.z) : 0;
    }

    private Hulls() {}
}
