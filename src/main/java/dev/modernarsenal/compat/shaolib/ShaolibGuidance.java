package dev.modernarsenal.compat.shaolib;

import com.verr1.shaolib.api.projectile.ProjectileHandle;
import com.verr1.shaolib.api.projectile.ProjectileInstance;
import com.verr1.shaolib.api.projectile.ShaolibProjectiles;
import com.verr1.shaolib.munitions.projectile.guided.GuidedMissileState;
import dev.modernarsenal.optics.fcs.Guidance;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Shaolib's guided missiles ({@link GuidedMissileState}: Tau, Hellfire) steered from the sight. A missile is bound at
 * launch to the channel whose weapon it left ({@link Guidance#claim}); each tick, before the runtime steps it, its
 * straight-ahead order is dropped and its target is the channel's crosshair point.
 */
final class ShaolibGuidance {

    private record Bound(ServerLevel level, BlockPos channel) {}

    /** Missiles in flight and their channel; an empty optional for one no channel fired. */
    private static final Map<Long, Optional<Bound>> BOUND = new HashMap<>();

    private ShaolibGuidance() {}

    static void steer(ServerTickEvent.Post event) {
        Collection<ProjectileInstance> active = ShaolibProjectiles.activeProjectiles();
        if (active.isEmpty()) {
            BOUND.clear();
            return;
        }
        Set<Long> alive = new HashSet<>();
        for (ProjectileInstance round : List.copyOf(active)) {
            ProjectileHandle<?> handle = ShaolibProjectiles.getHandle(round.id()).orElse(null);
            if (handle == null || !handle.alive() || !(handle.state() instanceof GuidedMissileState state)) continue;
            alive.add(round.id());
            Optional<Bound> bound = BOUND.computeIfAbsent(round.id(), id -> bind(event.getServer(), round));
            if (bound.isEmpty()) continue;
            Guidance.point(bound.get().level(), bound.get().channel()).ifPresent(point -> {
                state.clearTargetDirection();
                state.clearGuidanceRay();
                state.setTargetPosition(point);
                state.setTargetVelocity(Vec3.ZERO);
            });
        }
        BOUND.keySet().retainAll(alive);
    }

    private static Optional<Bound> bind(MinecraftServer server, ProjectileInstance round) {
        for (ServerLevel level : server.getAllLevels()) {
            if (!level.dimension().location().toString().equals(round.dimensionId())) continue;
            return Guidance.claim(level, round.position()).map(channel -> new Bound(level, channel));
        }
        return Optional.empty();
    }
}
