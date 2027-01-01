package dev.modernarsenal.optics.block;

import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.weapons.GunTrigger;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.AtgmType;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Fires a channel's chosen weapon for a monitor, whose operator has no chair: each shot only once it is on the target. */
final class Trigger {

    private static final double ON_TARGET = Math.cos(Math.toRadians(0.5));
    /** What is guided needs the tube only about the right way. */
    private static final double MISSILE_CONE = Math.cos(Math.toRadians(10)), TORPEDO_CONE = Math.cos(Math.toRadians(30));
    private static final UUID HAND = new UUID(0x6d6f6e69746f72L, 1);

    private final OpticsModuleBlockEntity module;
    /** The cannon whose trigger is pulled now; saved, as an autocannon goes on by itself until it is let go. */
    private BlockPos held;
    /** This pull has had its missile. */
    private boolean spent;
    private Readiness state;

    Trigger(OpticsModuleBlockEntity module) {
        this.module = module;
    }

    /** Null without an order. */
    Readiness state() {
        return state;
    }

    void tick(ServerLevel level, SightBlockEntity.Gaze gaze, SightBlockEntity.Order order) {
        BlockPos weapon = order == null ? null : module.selectedCannon().filter(level::isLoaded).orElse(null);
        AtgmLauncherBlockEntity launcher = weapon != null && level.getBlockEntity(weapon) instanceof AtgmLauncherBlockEntity l ? l : null;
        if (order == null) state = null;
        else if (weapon == null || level.getBlockState(weapon).isAir()) state = Readiness.UNARMED;
        else state = launcher != null ? launcher(level, launcher, order) : gun(level, weapon, gaze, order);
        boolean pull = state == Readiness.READY && order.fire();
        if (launcher != null) {
            if (!order.fire()) spent = false;
            else if (pull && !spent) spent = launcher.fire(module.getBlockPos());
        }
        hold(level, pull && launcher == null && !module.battery() ? weapon : null);
    }

    /** What is guided is content with an echo: the channel leads it on to where the target is heard next. */
    private static Readiness launcher(ServerLevel level, AtgmLauncherBlockEntity launcher, SightBlockEntity.Order order) {
        AtgmType type = Atgm.typeOf(launcher.next()).orElse(null);
        if (type == null || launcher.loaded() == 0) return Readiness.EMPTY;
        boolean torpedo = type.torpedo() != null;
        Vec3 way = order.at().subtract(SightBlockEntity.inWorld(level, launcher.getBlockPos()));
        if (way.length() > type.maxSpeed() * type.lifeTicks()) return Readiness.FAR;
        Vec3 axis = launcher.axis(level);
        boolean laid = torpedo ? axis.multiply(1, 0, 1).normalize().dot(way.multiply(1, 0, 1).normalize()) > TORPEDO_CONE : axis.dot(way.normalize()) > MISSILE_CONE;
        return !laid ? Readiness.TURNING : launcher.ready() ? Readiness.READY : Readiness.RELOADING;
    }

    /** A shell needs the target's speed to lead it. */
    private Readiness gun(ServerLevel level, BlockPos weapon, SightBlockEntity.Gaze gaze, SightBlockEntity.Order order) {
        if (gaze == null) return Readiness.TURNING;
        GunLayer layer = GunLayer.of(level, weapon);
        Vec3 dir = new Vec3(module.aimDirection(gaze)).normalize();
        Vec3 axis = layer.axis(level);
        if (axis == null) axis = new Vec3(module.barrel());
        if (layer.settling() || axis.normalize().dot(dir) < ON_TARGET) return Readiness.TURNING;
        GunLayer.Aim aim = layer.solve(level, module.crosshair(gaze));
        if (aim == null || !aim.reaches()) return Readiness.FAR;
        if (layer.blocked(level, dir)) return Readiness.BLOCKED;
        return order.tracked() ? Readiness.READY : Readiness.UNTRACKED;
    }

    private void hold(ServerLevel level, BlockPos weapon) {
        if (held != null && !held.equals(weapon)) {
            if (level.isLoaded(held)) let(level, held);
            held = null;
            module.setChanged();
        }
        if (weapon == null) return;
        Gun gun = GunHost.at(level, weapon).orElse(null);
        Mount mount = Seat.at(level, weapon).map(Seat::mount).filter(Mount::assembled).orElse(null);
        if (gun != null) {
            // one that turns by itself is fired with the channel's machine guns
            if (module.parts(LinkType.MACHINE_GUN).contains(weapon) && gun.profile().map(p -> p.control().remote()).orElse(false)) return;
            gun.control(HAND, gun.targetYaw(), gun.targetPitch(), true);
        } else if (mount != null) {
            mount.fire();
            return;
        } else if (held == null) {
            GunTrigger.pullAt(level, weapon, true);
        }
        if (held != null) return;
        held = weapon.immutable();
        module.setChanged();
    }

    private static void let(ServerLevel level, BlockPos weapon) {
        GunHost.at(level, weapon).ifPresentOrElse(gun -> gun.release(HAND), () -> GunTrigger.pullAt(level, weapon, false));
    }

    /** The channel is taken away. */
    void release(ServerLevel level) {
        hold(level, null);
    }

    long save() {
        return held == null ? Long.MIN_VALUE : held.asLong();
    }

    void load(long saved) {
        held = saved == Long.MIN_VALUE ? null : BlockPos.of(saved);
    }
}
