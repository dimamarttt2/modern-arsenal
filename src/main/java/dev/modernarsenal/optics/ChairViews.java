package dev.modernarsenal.optics;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The cameras of seated players, as their clients report them: the gunner's line of sight for a gun laid without
 * optics. A view is kept only while fresh and close to the player.
 */
public final class ChairViews {

    /** A camera this far from the player's eyes is not theirs (third person stays well within). */
    private static final double MAX_OFFSET = 16;
    private static final int FRESH_TICKS = 10;

    /** A camera in the world: where it is and the unit direction it looks. */
    public record View(Vec3 from, Vec3 direction) {}

    private record Entry(View view, long tick) {}

    private static final Map<UUID, Entry> VIEWS = new ConcurrentHashMap<>();

    public static void put(ServerPlayer player, Vec3 from, Vec3 direction) {
        if (!player.isPassenger() || !Double.isFinite(from.lengthSqr()) || !Double.isFinite(direction.lengthSqr())
                || direction.lengthSqr() < 0.25 || from.distanceTo(player.getEyePosition()) > MAX_OFFSET) return;
        VIEWS.put(player.getUUID(), new Entry(new View(from, direction.normalize()), player.serverLevel().getGameTime()));
    }

    /** The view of a player seated on the vehicle that carries {@code pos}, if one is reported. */
    public static Optional<View> onVehicle(ServerLevel level, BlockPos pos) {
        SubLevel own = Sable.HELPER.getContaining(level, pos);
        if (own == null) return Optional.empty();
        var chain = SubLevelHelper.getConnectedChain(own);
        long now = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            Entry entry = VIEWS.get(player.getUUID());
            if (entry == null || now - entry.tick > FRESH_TICKS || !player.isPassenger()) continue;
            Vec3 eye = player.getEyePosition();
            for (SubLevel body : chain) {
                if (body.boundingBox().toMojang().inflate(1).contains(eye)) return Optional.of(entry.view);
            }
        }
        return Optional.empty();
    }

    private ChairViews() {}
}
