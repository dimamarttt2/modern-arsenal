package dev.modernarsenal.optics.fcs;

import dev.modernarsenal.weapons.atgm.AtgmMissile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Command guidance from the sight: every channel being looked through says each tick where its weapons stand and which
 * point its crosshair is on. A guided round that leaves next to one of those weapons is bound to that channel and
 * steered onto its crosshair for as long as someone looks through it; after that it keeps the last point.
 */
public final class Guidance {

    /** How far from a weapon's centre a round may appear and still count as fired by it, blocks. */
    private static final double LAUNCH_RADIUS = 6;
    /** How long a channel's point stays valid without a new one, ticks. */
    private static final long FRESH = 5;

    /** How long a missile stays bound to its channel at most, ticks. */
    private static final long BOUND_LIFE = 2400;

    /** A point to fly to, how fast it moves (blocks a tick), whether it is a lock, and the lock or crosshair point. */
    public record Aim(Vec3 point, Vec3 velocity, boolean locked, Vec3 mark) {}

    /** How far ahead of itself along the sight line a missile riding the beam aims, blocks. */
    private static final double LOOKAHEAD = 40;
    /** How much of a lock's new motion goes into its velocity each tick. */
    private static final double SMOOTH = 0.2;

    /** A channel's guidance: the lock or crosshair point; {@code eye} and {@code look} only while riding the beam. */
    private record Entry(List<Vec3> weapons, Vec3 point, Vec3 eye, Vec3 look, Vec3 velocity, long tick) {}

    private record Missile(BlockPos channel, long tick) {}

    private static final Map<ServerLevel, Map<BlockPos, Entry>> CHANNELS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<UUID, Missile>> MISSILES = new WeakHashMap<>();

    private Guidance() {}

    /** A channel with a lock this tick: the point on the locked body, whose motion missiles lead. */
    public static synchronized void publishLock(ServerLevel level, BlockPos channel, List<Vec3> weapons, Vec3 point) {
        Map<BlockPos, Entry> all = CHANNELS.computeIfAbsent(level, l -> new HashMap<>());
        long now = level.getGameTime();
        Entry last = all.get(channel);
        Vec3 velocity = Vec3.ZERO;
        if (last != null && last.eye() == null && now - last.tick() == 1) {
            velocity = last.velocity().scale(1 - SMOOTH).add(point.subtract(last.point()).scale(SMOOTH));
        }
        all.put(channel.immutable(), new Entry(weapons, point, null, null, velocity, now));
    }

    /** As {@link #publishLock}, by one that knows how the point moves, blocks a tick. */
    public static synchronized void publishTarget(ServerLevel level, BlockPos channel, List<Vec3> weapons, Vec3 point, Vec3 velocity) {
        CHANNELS.computeIfAbsent(level, l -> new HashMap<>())
                .put(channel.immutable(), new Entry(weapons, point, null, null, velocity, level.getGameTime()));
    }

    /** A channel looked through this tick without a lock: missiles ride its line of sight onto the crosshair. */
    public static synchronized void publishBeam(ServerLevel level, BlockPos channel, List<Vec3> weapons, Vec3 eye, Vec3 point) {
        Vec3 look = point.subtract(eye).normalize();
        CHANNELS.computeIfAbsent(level, l -> new HashMap<>())
                .put(channel.immutable(), new Entry(weapons, point, eye, look, Vec3.ZERO, level.getGameTime()));
    }

    /** The channel a round leaving at {@code launch} was fired from: the one with the nearest weapon in reach. */
    public static synchronized Optional<BlockPos> claim(ServerLevel level, Vec3 launch) {
        Map<BlockPos, Entry> all = CHANNELS.get(level);
        if (all == null) return Optional.empty();
        BlockPos best = null;
        double bestDist = LAUNCH_RADIUS * LAUNCH_RADIUS;
        for (Map.Entry<BlockPos, Entry> e : all.entrySet()) {
            if (level.getGameTime() - e.getValue().tick() > FRESH) continue;
            for (Vec3 weapon : e.getValue().weapons()) {
                double d = weapon.distanceToSqr(launch);
                if (d < bestDist) {
                    bestDist = d;
                    best = e.getKey();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** A missile our own launcher fired from a channel: it is guided by that channel from now on. */
    public static synchronized void bind(ServerLevel level, UUID missile, BlockPos channel) {
        Map<UUID, Missile> all = MISSILES.computeIfAbsent(level, l -> new HashMap<>());
        long now = level.getGameTime();
        all.values().removeIf(m -> now - m.tick() > BOUND_LIFE);
        all.put(missile, new Missile(channel.immutable(), now));
    }

    /** Whether a missile our launchers fired from this channel is still in the air. */
    public static synchronized boolean inFlight(ServerLevel level, BlockPos channel) {
        Map<UUID, Missile> all = MISSILES.get(level);
        if (all == null) return false;
        all.keySet().removeIf(id -> level.getEntity(id) == null);
        return all.values().stream().anyMatch(m -> m.channel().equals(channel));
    }

    /** Whether one of them is guided by a laser. */
    public static synchronized boolean laserInFlight(ServerLevel level, BlockPos channel) {
        Map<UUID, Missile> all = MISSILES.get(level);
        return all != null && all.entrySet().stream().anyMatch(e -> e.getValue().channel().equals(channel)
                && level.getEntity(e.getKey()) instanceof AtgmMissile m && m.laser());
    }

    /** Where a bound missile flies now and how fast that point moves (blocks a tick); empty with no guidance. */
    public static synchronized Optional<Aim> target(ServerLevel level, UUID missile) {
        Map<UUID, Missile> all = MISSILES.get(level);
        Missile m = all == null ? null : all.get(missile);
        if (m == null) return Optional.empty();
        Map<BlockPos, Entry> channels = CHANNELS.get(level);
        Entry e = channels == null ? null : channels.get(m.channel());
        if (e == null || level.getGameTime() - e.tick() > FRESH) return Optional.empty();
        if (e.eye() == null) return Optional.of(new Aim(e.point(), e.velocity(), true, e.point()));
        // riding the beam: a point on the line of sight a little ahead of the missile, never past the crosshair
        Entity round = level.getEntity(missile);
        if (round == null) return Optional.of(new Aim(e.point(), Vec3.ZERO, false, e.point()));
        double along = Math.max(0, round.position().subtract(e.eye()).dot(e.look()));
        double end = e.point().distanceTo(e.eye());
        return Optional.of(new Aim(e.eye().add(e.look().scale(Math.min(along + LOOKAHEAD, end))), Vec3.ZERO, false, e.point()));
    }

    /** The point a channel's crosshair is on now, empty when nobody has looked through it lately. */
    public static synchronized Optional<Vec3> point(ServerLevel level, BlockPos channel) {
        Map<BlockPos, Entry> all = CHANNELS.get(level);
        Entry e = all == null ? null : all.get(channel);
        if (e == null) return Optional.empty();
        if (level.getGameTime() - e.tick() > FRESH) {
            all.remove(channel);
            return Optional.empty();
        }
        return Optional.ofNullable(e.point());
    }
}
