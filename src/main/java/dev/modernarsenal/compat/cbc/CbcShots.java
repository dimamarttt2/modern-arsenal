package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.compat.cbc.mixin.CannonProjectileAccessor;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.FarShells;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * CBC shots for the fire control: every cannon projectile that joins the level is recorded as it leaves the
 * muzzle (after the other mods have had their say), the loaded cannon is read by {@link CbcLoaded}, and the flight is stepped with a copy of it that never enters the level, through its own
 * {@code getForces}, so the prediction flies exactly like the shell.
 */
public final class CbcShots {

    /**
     * A shell that carries its own flight state (a rocket's burn) gets it set on the copy before each step, from the
     * tick and the direction it left in; given the copy as loaded, a mod answers null for shells it does not know.
     */
    public interface FlightState {
        void at(int tick, Vec3 launch);
    }

    private static final List<Function<AbstractCannonProjectile, FlightState>> STATES = new ArrayList<>();

    public static void registerFlightState(Function<AbstractCannonProjectile, FlightState> state) {
        STATES.add(state);
    }

    static void init() {
        // last: other mods (CBC Realistic Ballistics) set the muzzle speed as the projectile joins
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CbcShots::onJoin);
        Ballistics.registerModel(CbcShots::model);
        Ballistics.registerLoaded(CbcLoaded::shot);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk() || CbcBullets.spawning
                || !(event.getEntity() instanceof AbstractCannonProjectile projectile)) return;
        ResourceLocation type = EntityType.getKey(projectile.getType());
        CompoundTag data = projectile.saveWithoutId(new CompoundTag());
        FarShells.track(projectile);
        Shot shot = new Shot(Vec3.ZERO, Vec3.ZERO, 0, -1, type, data, Shot.roundOf(type), 0);
        GunLayer.record(level, projectile.position(), projectile.getDeltaMovement(), shot);
    }

    private static Ballistics.ShotModel model(ServerLevel level, Shot shot) {
        var type = EntityType.byString(shot.type().toString());
        if (type.isEmpty() || !(type.get().create(level) instanceof AbstractCannonProjectile probe)) return null;
        try {
            probe.load(shot.data());
        } catch (RuntimeException e) {
            return null;
        }
        // a guided round neither drops nor slows: the sight lays the gun straight
        if (probe instanceof GunMissileProjectile) return (tick, position, velocity) -> Vec3.ZERO;
        CannonProjectileAccessor forces = (CannonProjectileAccessor) probe;
        List<FlightState> states = new ArrayList<>();
        for (Function<AbstractCannonProjectile, FlightState> f : STATES) {
            FlightState state = f.apply(probe);
            if (state != null) states.add(state);
        }
        Vec3[] launch = {Vec3.ZERO};
        return (tick, position, velocity) -> {
            if (tick == 0 || launch[0] == Vec3.ZERO) launch[0] = velocity;
            for (FlightState state : states) state.at(tick, launch[0]);
            probe.tickCount = tick; // spin drift builds up with the flight time
            probe.setPos(position);
            probe.setDeltaMovement(velocity);
            return forces.modernarsenal$getForces(position, velocity);
        };
    }

    /** Б armour piercing, К shaped charge, О everything that bursts. */
    private CbcShots() {}
}
