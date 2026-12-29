package dev.modernarsenal.optics.laser;

import dev.modernarsenal.optics.block.FireControl;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every laser beam our sights send out, told to the laser receivers of the vehicles it falls on. Beams are momentary:
 * whoever keeps one on a target sends it again.
 */
public final class Lasers {

    /** What a beam is for; a later one is the worse threat. */
    public enum Kind { RANGEFINDER, MISSILE }

    /** A beam this close to a vehicle's bounds is noticed: the spot is wider than the ray. */
    private static final double SPOT = 2;
    /** A beam sent from this close to a receiver is its own crew's. */
    private static final double OWN = 8;

    private static final Set<LaserReceiverBlockEntity> RECEIVERS = Collections.newSetFromMap(new WeakHashMap<>());

    static void add(LaserReceiverBlockEntity receiver) {
        RECEIVERS.add(receiver);
    }

    static void remove(LaserReceiverBlockEntity receiver) {
        RECEIVERS.remove(receiver);
    }

    /** {@link FireControl#cast} with a laser: whoever it falls on is told. {@code own} is the sender's vehicle. */
    public static FireControl.Hit cast(ServerLevel level, Vec3 eye, Vec3 look, Collection<SubLevel> own, Kind kind) {
        FireControl.Hit hit = FireControl.cast(level, eye, look, own);
        Vec3 end = hit == null ? null : hit.at(level);
        shine(level, eye, end == null ? eye.add(look.scale(FireControl.MAX_RANGE)) : end, own, kind);
        return hit;
    }

    private static void shine(ServerLevel level, Vec3 from, Vec3 to, Collection<SubLevel> own, Kind kind) {
        for (LaserReceiverBlockEntity receiver : Set.copyOf(RECEIVERS)) {
            if (receiver.getLevel() != level || receiver.isRemoved()) continue;
            SubLevel body = Sable.HELPER.getContaining(level, receiver.getBlockPos());
            if (body != null && own.contains(body) || receiver.inWorld().distanceTo(from) < OWN) continue;
            if (body == null ? crosses(new AABB(receiver.getBlockPos()), from, to)
                    : SubLevelHelper.getConnectedChain(body).stream().anyMatch(b -> crosses(b.boundingBox().toMojang(), from, to))) {
                receiver.lit(from, kind);
            }
        }
    }

    private static boolean crosses(AABB bounds, Vec3 from, Vec3 to) {
        AABB spot = bounds.inflate(SPOT);
        return spot.contains(to) || spot.clip(from, to).isPresent();
    }

    private Lasers() {}
}
