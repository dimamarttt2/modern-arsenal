package dev.modernarsenal.compat.shaolib;

import com.verr1.shaolib.api.projectile.ProjectileInstance;
import com.verr1.shaolib.api.projectile.ProjectileType;
import com.verr1.shaolib.api.projectile.ProjectileTypes;
import com.verr1.shaolib.api.projectile.ShaolibProjectiles;
import com.verr1.shaolib.api.projectile.motion.ProjectileMotionModel;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraShots;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.core.era.Threat;
import dev.modernarsenal.core.era.ThreatNames;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shaolib's rounds are not entities: its runtime steps them on the server tick's end, by their velocity in blocks per
 * tick. Just before it, each one in flight meets the reactive armour on this tick's way ({@link EraShots#strike});
 * what it is comes from its type id ({@code shaolib_munitions:ap_shell}...). Rounds fired by cannons (the dual cannons
 * of CBC Military Supplement) are recorded for the fire control as they leave, and their flight is stepped by their
 * type's own motion model.
 */
public final class ShaolibCompat implements CompatModule {

    private static final double MIN_SPEED = 0.3;
    private static final Map<ResourceLocation, Optional<Threat.Kind>> KINDS = new ConcurrentHashMap<>();
    private static Set<Long> seen = Set.of();

    @Override
    public void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ShaolibCompat::recordShots);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ShaolibCompat::beforeStep);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ShaolibGuidance::steer);
        Ballistics.registerModel(ShaolibCompat::model);
    }

    /** Rounds that joined this tick, still at the muzzle before their first step, go to the cannon they left. */
    private static void recordShots(ServerTickEvent.Post event) {
        Collection<ProjectileInstance> active = ShaolibProjectiles.activeProjectiles();
        if (active.isEmpty()) {
            seen = Set.of();
            return;
        }
        Set<Long> now = new HashSet<>();
        for (ProjectileInstance round : List.copyOf(active)) {
            now.add(round.id());
            if (round.ageTicks() > 0 || seen.contains(round.id())) continue;
            ServerLevel level = level(event.getServer(), round.dimensionId());
            if (level == null) continue;
            ResourceLocation type = round.type().id();
            GunLayer.record(level, round.position(), round.velocity(),
                    new Shot(Vec3.ZERO, Vec3.ZERO, 0, -1, type, new CompoundTag(), Shot.roundOf(type), 0));
        }
        seen = now;
    }

    private static ServerLevel level(MinecraftServer server, String dimension) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(dimension)) return level;
        }
        return null;
    }

    /** A round of a shaolib type, stepped by a copy that never enters the runtime: its acceleration is one step's change. */
    private static Ballistics.ShotModel model(ServerLevel level, Shot shot) {
        ProjectileType<?> type = ProjectileTypes.get(shot.type()).orElse(null);
        if (type == null) return null;
        ProjectileMotionModel motion = type.motionModel();
        ProjectileInstance probe = new ProjectileInstance(-1, type, level.dimension().location().toString(), Vec3.ZERO, Vec3.ZERO);
        Ballistics.ShotModel model = (tick, position, velocity) -> {
            // a flight starts pointed along its velocity, not turning: a rocket keeps its body's heading after that
            if (tick == 0) {
                probe.clearOrientation();
                probe.setAngularVelocity(Vec3.ZERO);
            }
            probe.setPosition(position);
            probe.setVelocity(velocity);
            probe.setAgeTicks(tick);
            motion.integrate(probe, 1.0);
            return probe.velocity().subtract(velocity);
        };
        try {
            model.accel(0, Vec3.ZERO, new Vec3(0, 0, 1));
        } catch (RuntimeException e) {
            return null;
        }
        return model;
    }

    private static void beforeStep(ServerTickEvent.Post event) {
        Collection<ProjectileInstance> active = ShaolibProjectiles.activeProjectiles();
        if (active.isEmpty()) return;
        Map<String, ServerLevel> armoured = new HashMap<>();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (EraNodeBlockEntity.any(level)) armoured.put(level.dimension().location().toString(), level);
        }
        if (armoured.isEmpty()) return;
        for (ProjectileInstance round : List.copyOf(active)) {
            ServerLevel level = armoured.get(round.dimensionId());
            Vec3 velocity = round.velocity();
            if (level == null || !round.isAlive() || round.isEmbedded() || velocity.lengthSqr() < MIN_SPEED * MIN_SPEED) continue;
            Threat.Kind kind = KINDS.computeIfAbsent(round.type().id(), id -> Optional.ofNullable(ThreatNames.kind(id.getPath())))
                    .orElse(null);
            if (kind == null) continue;
            Vec3 from = round.position();
            EraShots.Result result = EraShots.strike(level, from, from.add(velocity), kind, velocity.length());
            switch (result.outcome()) {
                case STOPPED -> round.discard("modernarsenal:era");
                case SLOWED -> {
                    round.setVelocity(velocity.scale(result.keep()));
                    round.requestMotionSync();
                }
                case NONE -> {}
            }
        }
    }
}
