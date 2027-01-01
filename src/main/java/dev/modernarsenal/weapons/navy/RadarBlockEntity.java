package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * A search radar turns its antenna and finds the direction and the distance of everything over the water and land around.
 * A tracking one looks ahead only and holds a few targets, with their height and speed. Both are heard by receivers
 * from twice their range.
 */
public class RadarBlockEntity extends PoweredSensor {

    static final class Contact {

        final int id;
        RadarTargets.Kind kind;
        Vec3 at;
        /** Blocks a second, smoothed. */
        Vec3 velocity = Vec3.ZERO;
        /** When it was last in the beam. */
        long tick;
        SubLevel body;
        private long moved;

        private Contact(int id) {
            this.id = id;
        }
    }

    /** Ticks an antenna takes round. */
    public static final int ROUND = 40;
    /** Half of a tracking radar's sector, degrees. */
    public static final int SECTOR = 60;
    private static final int TRACKS = 4;
    /** Ticks between two parts of the round, between two looks and two measurements of a tracking radar. */
    private static final int SWEEP = 5, LOOK = 10, MEASURE = 2;
    private static final int KEPT = 2 * ROUND + SWEEP, TRACK_KEPT = 20;
    /** How much of a new measurement goes into the speed. */
    private static final double SMOOTH = 0.2;

    private static final Set<RadarBlockEntity> ALL = Collections.newSetFromMap(new WeakHashMap<>());

    private final Map<UUID, Contact> contacts = new HashMap<>();
    private int ids, chosen;

    public RadarBlockEntity(BlockPos pos, BlockState state) {
        super(Navy.RADAR_BE.get(), pos, state);
    }

    static Collection<RadarBlockEntity> all() {
        return ALL;
    }

    @Override
    protected String defaultDeviceName() {
        return tracks() ? "TrackRadar" : "SearchRadar";
    }

    boolean tracks() {
        return getBlockState().getBlock() instanceof RadarBlock block && block.mode == RadarBlock.Mode.TRACK;
    }

    double range() {
        return (tracks() ? MAConfig.RADAR_TRACK_RANGE : MAConfig.RADAR_SEARCH_RANGE).get();
    }

    @Override
    protected int upkeep() {
        return tracks() ? 120 : 80;
    }

    /** Switched on, with energy or without. */
    boolean switched() {
        return getBlockState().getValue(RadarBlock.ON) && MAConfig.RADAR_ENABLED.get();
    }

    /** Radiating now. */
    public boolean on() {
        return switched() && powered();
    }

    public void turnOn(boolean on) {
        if (on != getBlockState().getValue(RadarBlock.ON)) {
            level.setBlock(worldPosition, getBlockState().setValue(RadarBlock.ON, on), Block.UPDATE_ALL);
        }
    }

    /** The target the bus port gives first; asked for again, it is let go. */
    void choose(int id) {
        chosen = chosen == id ? 0 : id;
    }

    /** The vehicle chosen on a monitor, null for none. */
    void choose(UUID vehicle) {
        Contact c = vehicle == null ? null : contacts.get(vehicle);
        chosen = c == null ? 0 : c.id;
    }

    int chosen() {
        return chosen;
    }

    /** The chosen one first, then the nearest. */
    List<Contact> contacts() {
        Vec3 at = inWorld();
        return contacts.values().stream().sorted(Comparator.<Contact>comparingInt(c -> c.id == chosen ? 0 : 1)
                .thenComparingDouble(c -> c.at.distanceToSqr(at))).toList();
    }

    /** Whether its beam ever falls on a point. */
    boolean covers(Vec3 point) {
        return !tracks() || Math.abs(azimuth(point)) <= SECTOR;
    }

    /** Whether it holds the vehicle of this body. */
    boolean holds(UUID vehicle) {
        return tracks() && contacts.values().stream().anyMatch(c -> Hulls.joined(c.body, vehicle));
    }

    /** Where a tracked vehicle is at this very tick and how it moves; null when it is not held now. */
    @Override
    Fix held(UUID vehicle) {
        Contact c = tracks() && on() ? contacts.get(vehicle) : null;
        long old = c == null ? 0 : level.getGameTime() - c.moved;
        return c == null || old > LOOK ? null : new Fix(c.at.add(c.velocity.scale(old / 20.0)), c.velocity, true);
    }

    /** Where the antenna looks at a moment, degrees clockwise from north. */
    public static float beam(double time) {
        return (float) (time % ROUND * 360 / ROUND);
    }

    @Override
    protected void work(ServerLevel level) {
        ALL.add(this);
        consume(switched());
        if (!on()) {
            contacts.clear();
            return;
        }
        long now = level.getGameTime();
        if (tracks()) {
            if (now % LOOK == 0) track(level, now);
            if (now % MEASURE == 0) contacts.values().forEach(c -> measure(c, now));
        } else if (now % SWEEP == 0) {
            sweep(level, now);
        }
        contacts.values().removeIf(c -> c.body.isRemoved() || now - c.tick > (tracks() ? TRACK_KEPT : KEPT));
    }

    private boolean reaches(RadarTargets.Target target, Vec3 from) {
        return target.at().distanceTo(from) < range() * target.reach() && !Hulls.joined(target.body(), own());
    }

    /** The part of the round the antenna has passed since the last call. */
    private void sweep(ServerLevel level, long now) {
        Vec3 from = inWorld();
        double beam = beam(now), part = 360.0 * SWEEP / ROUND;
        for (RadarTargets.Target target : RadarTargets.all(level)) {
            double behind = (beam - bearing(target.at().subtract(from)) + 720) % 360;
            if (behind < part && reaches(target, from) && RadarTargets.open(level, from, target)) seen(target, now);
        }
    }

    /** Holds what it has, then takes the nearest while there is room. */
    private void track(ServerLevel level, long now) {
        Vec3 from = inWorld();
        List<RadarTargets.Target> targets = new ArrayList<>(RadarTargets.all(level));
        targets.removeIf(t -> !reaches(t, from) || !covers(t.at()));
        targets.sort(Comparator.<RadarTargets.Target>comparingInt(t -> contacts.containsKey(t.body().getUniqueId()) ? 0 : 1)
                .thenComparingDouble(t -> t.at().distanceToSqr(from)));
        Set<UUID> held = new HashSet<>();
        for (RadarTargets.Target target : targets) {
            if (held.size() == TRACKS) break;
            if (!RadarTargets.open(level, from, target)) continue;
            held.add(target.body().getUniqueId());
            seen(target, now);
        }
        if (held.size() == TRACKS) contacts.keySet().retainAll(held);
    }

    private void seen(RadarTargets.Target target, long now) {
        Contact c = contacts.computeIfAbsent(target.body().getUniqueId(), u -> new Contact(++ids));
        c.body = target.body();
        c.kind = target.kind();
        c.tick = now;
        if (!tracks() || c.at == null) {
            c.at = target.at();
            c.moved = now;
        }
    }

    private void measure(Contact c, long now) {
        // behind land for a moment: stays where it was last seen
        if (c.moved >= now || now - c.tick >= LOOK) return;
        AABB box = c.body.boundingBox().toMojang();
        Vec3 at = box.getCenter();
        c.velocity = c.velocity.lerp(at.subtract(c.at).scale(20.0 / (now - c.moved)), SMOOTH);
        c.at = at;
        c.moved = now;
    }

    @Override
    protected MonitorView.Station sort() {
        return tracks() ? MonitorView.Station.TRACK : MonitorView.Station.SEARCH;
    }

    @Override
    protected boolean sees() {
        return on();
    }

    @Override
    void report(Consumer<MonitorBlockEntity.Contact> out, long now) {
        Vec3 from = inWorld();
        contacts.forEach((vehicle, c) -> out.accept(new MonitorBlockEntity.Contact(vehicle,
                tracks() ? MonitorBlockEntity.Kind.valueOf(c.kind.name()) : MonitorBlockEntity.Kind.FOUND,
                c.at.subtract(from), c.at, tracks() ? c.velocity : null, -1, 1, (int) (now - c.tick))));
    }

    @Override
    protected CustomPacketPayload view(boolean open) {
        return RadarView.of(this, open);
    }

    @Override
    protected BlockPlantPort<?> port(PortRegistration registration) {
        return new RadarPort(this, registration.endpoint());
    }

    @Override
    protected void gone() {
        ALL.remove(this);
    }
}
