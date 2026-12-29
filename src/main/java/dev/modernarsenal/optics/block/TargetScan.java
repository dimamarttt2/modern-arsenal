package dev.modernarsenal.optics.block;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The vehicles a channel could see, for a script that picks its target itself: passive, no laser leaves the sight. */
final class TargetScan {

    private static final int MAX_TARGETS = 16;

    /** The centres of the vehicles in sight within {@code range} and {@code cone} degrees of {@code forward}, nearest first. */
    static List<Vec3> scan(ServerLevel level, Vec3 eye, Vec3 forward, Collection<SubLevel> crew, double cone, double range) {
        double limit = Math.cos(Math.toRadians(Math.clamp(cone, 0, 180)));
        List<SubLevel> bodies = new ArrayList<>(SubLevelContainer.getContainer(level).getAllSubLevels());
        // the biggest body of a vehicle stands for it
        bodies.sort(Comparator.comparingDouble((SubLevel b) -> b.boundingBox().toMojang().getSize()).reversed());
        Set<SubLevel> seen = new HashSet<>(crew);
        List<Vec3> found = new ArrayList<>();
        for (SubLevel body : bodies) {
            if (body.isRemoved() || seen.contains(body)) continue;
            AABB bounds = body.boundingBox().toMojang();
            Vec3 way = bounds.getCenter().subtract(eye);
            if (way.length() > range || way.normalize().dot(forward) < limit) continue;
            Collection<SubLevel> vehicle = SubLevelHelper.getConnectedChain(body);
            FireControl.Hit hit = FireControl.cast(level, eye, way.normalize(), crew);
            if (hit == null || hit.block() == null || !vehicle.contains(Sable.HELPER.getContaining(level, hit.block()))) continue;
            seen.addAll(vehicle);
            found.add(bounds.getCenter());
        }
        found.sort(Comparator.comparingDouble(eye::distanceToSqr));
        return found.size() > MAX_TARGETS ? found.subList(0, MAX_TARGETS) : found;
    }

    private TargetScan() {}
}
