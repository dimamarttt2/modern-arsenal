package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Hears radars and radiates nothing: from twice the range they see at, the direction and what the radar does. Sounds
 * an alarm while one holds its own vehicle.
 */
public class WarnerBlockEntity extends Station {

    /** In the order of danger. */
    enum Kind { HELD, TRACK, SEARCH }

    static final class Signal {

        final int id;
        Kind kind;
        /** Direction to the radar, and 0..1 how strong it is. */
        Vec3 way;
        double strength;
        long tick;

        private Signal(int id) {
            this.id = id;
        }
    }

    /** A radar is heard from this many of its ranges. */
    static final int FARTHER = 2;
    private static final int LISTEN = 10, KEPT = 25;

    private final Map<RadarBlockEntity, Signal> signals = new HashMap<>();
    private int ids;

    public WarnerBlockEntity(BlockPos pos, BlockState state) {
        super(Navy.WARNER_BE.get(), pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "RadarWarner";
    }

    List<Signal> signals() {
        return signals.values().stream().sorted(Comparator.<Signal, Kind>comparing(s -> s.kind)
                .thenComparing(s -> -s.strength).thenComparing(s -> s.id)).toList();
    }

    @Override
    protected void work(ServerLevel level) {
        long now = level.getGameTime();
        if ((now + worldPosition.asLong()) % LISTEN != 0) return;
        Vec3 at = inWorld();
        UUID own = own();
        boolean news = false;
        for (RadarBlockEntity radar : List.copyOf(RadarBlockEntity.all())) {
            if (radar.getLevel() != level || radar.isRemoved() || !radar.on()) continue;
            Vec3 from = radar.inWorld();
            double distance = from.distanceTo(at), range = FARTHER * radar.range();
            if (distance > range || radar.body() != null && Hulls.joined(radar.body(), own)
                    || !radar.covers(at) || !RadarTargets.open(level, at, from)) continue;
            news |= !signals.containsKey(radar);
            Signal s = signals.computeIfAbsent(radar, r -> new Signal(++ids));
            s.kind = !radar.tracks() ? Kind.SEARCH : own != null && radar.holds(own) ? Kind.HELD : Kind.TRACK;
            s.way = from.subtract(at).normalize();
            s.strength = 1 - distance / range;
            s.tick = now;
        }
        signals.values().removeIf(s -> now - s.tick > KEPT);
        if (signals.values().stream().anyMatch(s -> s.kind == Kind.HELD)) sound(at, SoundEvents.NOTE_BLOCK_BIT.value(), 1.5f, 1.9f);
        else if (news) sound(at, SoundEvents.NOTE_BLOCK_BIT.value(), 1, 1.2f);
    }

    @Override
    protected MonitorView.Station sort() {
        return MonitorView.Station.WARNER;
    }

    @Override
    void report(Consumer<MonitorBlockEntity.Contact> out, long now) {
        // apart from the vehicle the radar stands on: that one may be seen as well
        signals.forEach((radar, s) -> out.accept(new MonitorBlockEntity.Contact(new UUID(radar.getBlockPos().asLong(), s.id),
                MonitorBlockEntity.Kind.valueOf(s.kind.name()), s.way, null, null, -1, s.strength, (int) (now - s.tick))));
    }

    @Override
    protected CustomPacketPayload view(boolean open) {
        return RadarView.of(this, open);
    }

    @Override
    protected BlockPlantPort<?> port(PortRegistration registration) {
        return new WarnerPort(this, registration.endpoint());
    }
}
