package dev.modernarsenal.weapons.atgm;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A script flying a missile: while it keeps giving orders the missile flies straight at the order's point, no faster
 * than its throttle, whatever guides it otherwise. The turn limit stays the missile's own.
 */
public final class AtgmScript {

    /** An order stands this long without a new one, ticks. */
    private static final long FRESH = 10;
    /** A launch is new for this long, ticks. */
    private static final int LAUNCHED = 40;

    record Order(Vec3 point, double speed, long tick) {}

    private static final Map<UUID, Order> ORDERS = new ConcurrentHashMap<>();

    /** The youngest missile just launched within {@code range} of a point. */
    public static Optional<AtgmMissile> launched(ServerLevel level, Vec3 near, double range) {
        return level.getEntitiesOfClass(AtgmMissile.class, AABB.ofSize(near, range * 2, range * 2, range * 2),
                m -> m.tickCount < LAUNCHED).stream().min(Comparator.comparingInt(m -> m.tickCount));
    }

    /** {@code point} null only reads; {@code speed} is in blocks a tick. */
    public static void order(ServerLevel level, UUID missile, Vec3 point, double speed) {
        ORDERS.values().removeIf(o -> level.getGameTime() - o.tick() > FRESH);
        if (point != null) ORDERS.put(missile, new Order(point, Math.max(0.5, speed), level.getGameTime()));
    }

    static Order of(UUID missile, long time) {
        Order order = ORDERS.get(missile);
        return order == null || time - order.tick() > FRESH ? null : order;
    }

    private AtgmScript() {}
}
