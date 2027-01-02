package dev.modernarsenal.weapons.atgm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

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

    /** The launchers each missile left: only a script cabled to one of them may fly it. */
    private static final Map<UUID, Set<GlobalPos>> LAUNCHERS = new ConcurrentHashMap<>();

    public static void launchedFrom(ServerLevel level, UUID missile, Collection<BlockPos> mounts) {
        LAUNCHERS.put(missile, mounts.stream().map(p -> GlobalPos.of(level.dimension(), p)).collect(Collectors.toUnmodifiableSet()));
    }

    /** Whether the missile left a launcher standing at one of {@code cabled}. */
    public static boolean from(ServerLevel level, UUID missile, Collection<BlockPos> cabled) {
        Set<GlobalPos> mounts = LAUNCHERS.getOrDefault(missile, Set.of());
        return cabled.stream().anyMatch(p -> mounts.contains(GlobalPos.of(level.dimension(), p)));
    }

    /** The youngest missile just launched from one of {@code cabled}. */
    public static Optional<AtgmMissile> launched(ServerLevel level, Collection<BlockPos> cabled) {
        return LAUNCHERS.keySet().stream().filter(id -> from(level, id, cabled))
                .map(level::getEntity).filter(e -> e instanceof AtgmMissile && e.tickCount < LAUNCHED)
                .map(AtgmMissile.class::cast).min(Comparator.comparingInt(m -> m.tickCount));
    }

    /** Sets off every remote-fused torpedo in the water that left one of {@code mounts}; false when there was none. */
    public static boolean detonate(ServerLevel level, Collection<BlockPos> mounts) {
        boolean any = false;
        for (UUID id : java.util.List.copyOf(LAUNCHERS.keySet())) {
            if (from(level, id, mounts) && level.getEntity(id) instanceof Torpedo torpedo) any |= torpedo.command(level);
        }
        return any;
    }

    static void gone(UUID missile) {
        ORDERS.remove(missile);
        LAUNCHERS.remove(missile);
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
