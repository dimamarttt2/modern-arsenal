package dev.modernarsenal.mount;

import dev.modernarsenal.offset.OffsetBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The place of a block on an assembled mount. {@code of} is the block its part was attached by: the part moves about it. */
public record Seat(Mount mount, BlockPos pos, MountPart.Slot slot, BlockPos of) implements OffsetBlockEntity.Carrier {

    private static final Map<Level, Map<BlockPos, Seat>> TAKEN = new ConcurrentHashMap<>();

    /** The seat of the block at {@code pos}, empty when no mount carries it. */
    public static Optional<Seat> at(Level level, BlockPos pos) {
        Seat seat = TAKEN.getOrDefault(level, Map.of()).get(pos);
        return seat == null || seat.gone() ? Optional.empty() : Optional.of(seat);
    }

    void take() {
        TAKEN.computeIfAbsent(mount.level(), l -> new ConcurrentHashMap<>()).put(pos, this);
    }

    void leave() {
        Map<BlockPos, Seat> seats = mount.level() == null ? null : TAKEN.get(mount.level());
        if (seats != null) seats.computeIfPresent(pos, (p, seat) -> seat.mount == mount ? null : seat);
    }

    static void forget(Level level) {
        TAKEN.remove(level);
    }

    @Override
    public Vec3 move(Vec3 point, float partialTick) {
        return mount.move(point, this, partialTick);
    }

    @Override
    public Quaternionf turn(float partialTick) {
        return mount.turn(slot, partialTick);
    }

    @Override
    public boolean gone() {
        return mount.gone() || !mount.carries(this);
    }

    /** Where the part points in the block space with the mount taken apart, null when nowhere. */
    public Vector3f axis() {
        if (pos.equals(mount.pos())) return mount.front().step();
        var be = mount.level().getBlockEntity(pos);
        return MountPart.of(be).map(kind -> kind.axis(be)).orElse(null);
    }
}
