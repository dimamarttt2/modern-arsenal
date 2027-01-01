package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.optics.TurretDrive;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.GunTables;
import dev.modernarsenal.optics.block.LinkRemap;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.GunTrigger;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.AtgmType;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * A gun or a launcher a monitor lays on its target without a sight: the weapon and the bearings that turn it. A mount
 * and a machine gun with drives turn by themselves; what a launcher fires is guided by the monitor. Whoever looks through a channel that drives the same bearings has them.
 */
final class RadarGun {

    /** Where the target is now and how it moves, blocks a second; {@code tracked} when that is known well enough to fire. */
    record Target(Vec3 at, Vec3 velocity, boolean tracked) {}

    private static final double ON_TARGET = Math.toRadians(0.5);
    /** What is guided needs the tube only about the right way: a missile, a torpedo. */
    private static final double MISSILE_CONE = Math.toRadians(10), TORPEDO_CONE = Math.toRadians(30);

    private final Runnable dirty;
    private BlockPos weapon;
    private final Set<BlockPos> bearings = new LinkedHashSet<>();
    private final Map<BlockPos, TurretDrive.State> drives = new HashMap<>();

    private GunLayer layer;
    private GunLayer.Solver solver;
    private double flight;
    private long laid = Long.MIN_VALUE;
    private boolean ready, pulled, holds;
    /** This pull of the trigger has had its missile. */
    private boolean spent;

    RadarGun(BlockPos weapon, Runnable dirty) {
        this.weapon = weapon.immutable();
        this.dirty = dirty;
    }

    /** Whether the block is a weapon that can be laid so. */
    static boolean accepts(ServerLevel level, BlockPos pos) {
        return launcher(level, pos) != null || GunHost.at(level, pos).isPresent() || GunTables.known(level, pos) || Ballistics.axis(level, pos) != null
                || CoaxFire.contraptionAt(level, pos) != null || Ballistics.loaded(level, pos) != null;
    }

    static boolean turns(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AbstractDynamicMotorBlockEntity;
    }

    private static AtgmLauncherBlockEntity launcher(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity launcher ? launcher : null;
    }

    boolean launches(Level level) {
        return launcher(level, weapon) != null;
    }

    BlockPos weapon() {
        return weapon;
    }

    Collection<BlockPos> bearings() {
        return bearings;
    }

    boolean ready() {
        return ready;
    }

    /** It needs no bearings linked. */
    boolean selfLaid(Level level) {
        return Seat.at(level, weapon).map(s -> s.mount().full).orElse(false) || remote(level) != null;
    }

    private Gun remote(Level level) {
        return GunHost.at(level, weapon).filter(g -> g.profile().map(p -> p.control().remote()).orElse(false)).orElse(null);
    }

    /** True when it is linked now. */
    boolean toggle(ServerLevel level, BlockPos bearing) {
        if (bearings.add(bearing.immutable())) return true;
        bearings.remove(bearing);
        TurretDrive.State st = drives.remove(bearing);
        if (st != null) TurretDrive.releaseAt(level, st);
        return false;
    }

    /** Drops what is not there any more; false when the weapon itself is gone. */
    boolean prune(ServerLevel level) {
        if (bearings.removeIf(pos -> level.isLoaded(pos) && !turns(level, pos))) {
            drives.keySet().retainAll(bearings);
            dirty.run();
        }
        return !level.isLoaded(weapon) || !level.getBlockState(weapon).isAir() || CoaxFire.contraptionAt(level, weapon) != null;
    }

    /** The blocks went elsewhere with the vehicle. */
    void carry(Function<BlockPos, BlockPos> moved) {
        weapon = moved.apply(weapon);
        layer = null;
        Map<BlockPos, TurretDrive.State> kept = new HashMap<>();
        drives.forEach((pos, st) -> kept.put(moved.apply(pos), st));
        drives.clear();
        drives.putAll(kept);
        Set<BlockPos> now = new LinkedHashSet<>();
        bearings.forEach(pos -> now.add(moved.apply(pos)));
        bearings.clear();
        bearings.addAll(now);
    }

    /** One tick; {@code driven} are the bearings another gun of this monitor has laid already. Without a target all is let go. */
    void tick(ServerLevel level, BlockPos channel, UUID monitor, Target target, boolean trigger, Set<BlockPos> driven) {
        if (target == null || !level.isLoaded(weapon)) {
            rest(level, monitor);
            return;
        }
        holds = true;
        AtgmLauncherBlockEntity launcher = launcher(level, weapon);
        if (launcher != null) {
            launch(level, launcher, channel, monitor, target, trigger, driven);
            return;
        }
        GunLayer now = GunLayer.of(level, weapon);
        if (layer != now) {
            layer = now;
            solver = now.solver();
        }
        layer.readLoaded(level);
        Vec3 motion = target.velocity.scale(1 / 20.0);
        GunLayer.Aim aim = solver.solve(level, target.at.add(motion.scale(flight)));
        flight = aim == null || !aim.reaches() ? 0 : aim.ticks();
        // before the round is known the barrel at least looks there
        Vec3 dir = aim != null ? aim.dir() : target.at.subtract(inWorld(level)).normalize();
        Vec3 axis = layer.axis(level);
        boolean on = axis != null && axis.normalize().dot(dir) > Math.cos(ON_TARGET);
        ready = on && target.tracked && aim != null && aim.reaches() && !layer.settling() && !layer.blocked(level, dir);
        boolean fire = trigger && ready;
        lay(level, monitor, axis, dir, target.at, fire, driven);
        fire(level, fire);
    }

    /** One missile for each pull of the trigger. A torpedo is content with an echo, a missile needs a tracked target. */
    private void launch(ServerLevel level, AtgmLauncherBlockEntity launcher, BlockPos channel, UUID monitor, Target target, boolean trigger, Set<BlockPos> driven) {
        AtgmType type = Atgm.typeOf(launcher.next()).orElse(null);
        boolean torpedo = type != null && type.torpedo() != null;
        Vec3 from = inWorld(level), way = target.at.subtract(from);
        if (torpedo) {
            double ticks = way.length() / type.maxSpeed();
            way = way.add(target.velocity.scale(ticks / 20)).multiply(1, 0, 1);
        }
        Vec3 dir = way.normalize(), axis = launcher.axis(level);
        ready = type != null && launcher.ready() && (torpedo || target.tracked)
                && way.length() < type.maxSpeed() * type.lifeTicks() && axis.dot(dir) > Math.cos(torpedo ? TORPEDO_CONE : MISSILE_CONE);
        lay(level, monitor, axis, dir, target.at, false, driven);
        if (!trigger) spent = false;
        else if (ready && !spent) spent = launcher.fire(channel);
    }

    private void lay(ServerLevel level, UUID monitor, Vec3 axis, Vec3 dir, Vec3 at, boolean fire, Set<BlockPos> driven) {
        long now = level.getGameTime();
        Mount mount = mount(level);
        // someone at a channel has laid it this tick
        if (mount != null && (mount.laidTick() <= laid || now - mount.laidTick() > 1)) {
            if (mount.full) mount.lay(true, weapon, dir.toVector3f(), true, OpticsModuleBlockEntity.DEFAULT_YAW_RATE, true);
            mount.lay(false, weapon, dir.toVector3f(), true, OpticsModuleBlockEntity.DEFAULT_PITCH_RATE, true);
            laid = now;
        }
        Gun gun = remote(level);
        if (gun != null) {
            Vec3 pivot = layer.pivot(level);
            Vec3 from = pivot != null ? pivot : inWorld(level);
            float[] angles = gun.anglesTo(from.add(dir.scale(Math.max(16, at.distanceTo(from)))));
            if (angles != null) gun.control(monitor, angles[0], angles[1], fire);
        }
        if (axis == null) return;
        for (BlockPos pos : bearings) {
            if (!driven.add(pos)) continue;
            TurretDrive.lay(level, pos, drives.computeIfAbsent(pos, p -> new TurretDrive.State(dirty)), axis.normalize(), dir);
        }
    }

    private Mount mount(Level level) {
        return Seat.at(level, weapon).map(Seat::mount).filter(Mount::assembled).orElse(null);
    }

    private void fire(ServerLevel level, boolean on) {
        Mount mount = mount(level);
        Gun gun = GunHost.at(level, weapon).orElse(null);
        if (gun != null) {
            // one without drives of its own is only held by the trigger
            if (on && remote(level) == null) gun.control(TRIGGER, gun.targetYaw(), gun.targetPitch(), true);
            if (!on && pulled) gun.release(TRIGGER);
        } else if (mount != null) {
            if (on) mount.fire();
        } else if (on != pulled) {
            GunTrigger.pullAt(level, weapon, on);
        }
        if (on != pulled) dirty.run();
        pulled = on;
    }

    /** Whose hand is on the trigger of a gun without drives. */
    private static final UUID TRIGGER = new UUID(0x6d6f6e69746f72L, 1);

    /** Gives the bearings back to their own settings and lets go of the trigger. */
    private void rest(ServerLevel level, UUID monitor) {
        ready = spent = false;
        flight = 0;
        if (!holds) return;
        fire(level, false);
        Gun gun = remote(level);
        if (gun != null) gun.release(monitor);
        // a sight may have them at the moment: then once it is done
        boolean all = true;
        for (TurretDrive.State st : drives.values()) all &= TurretDrive.giveBack(level, st);
        holds = !all;
    }

    /** For good: it is unlinked or the monitor is gone. */
    void release(ServerLevel level, UUID monitor) {
        rest(level, monitor);
        drives.values().forEach(st -> TurretDrive.releaseAt(level, st));
        drives.clear();
        holds = false;
    }

    private Vec3 inWorld(ServerLevel level) {
        SubLevel body = Sable.HELPER.getContaining(level, weapon);
        Vec3 at = Vec3.atCenterOf(weapon);
        return body == null ? at : body.logicalPose().transformPosition(at);
    }

    // --- saved ---

    CompoundTag save(boolean clientPacket) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("weapon", weapon.asLong());
        tag.putLongArray("bearings", bearings.stream().mapToLong(BlockPos::asLong).toArray());
        if (clientPacket) return tag;
        ListTag list = new ListTag();
        drives.values().forEach(st -> list.add(st.save()));
        tag.put("drives", list);
        // an autocannon goes on by itself until it is let go
        tag.putBoolean("pulled", pulled);
        return tag;
    }

    static RadarGun load(CompoundTag tag, Runnable dirty) {
        RadarGun gun = new RadarGun(BlockPos.of(tag.getLong("weapon")), dirty);
        for (long pos : tag.getLongArray("bearings")) gun.bearings.add(BlockPos.of(pos));
        gun.pulled = gun.holds = tag.getBoolean("pulled");
        for (Tag raw : tag.getList("drives", Tag.TAG_COMPOUND)) {
            TurretDrive.State st = new TurretDrive.State(dirty);
            st.load((CompoundTag) raw);
            if (st.bearing() == null) continue;
            gun.drives.put(st.bearing(), st);
            // it was laid when the world was left
            gun.holds = true;
        }
        return gun;
    }

    /** False when its weapon is not in the schematic. */
    static boolean remap(CompoundTag tag, LinkRemap map) {
        Long weapon = map.map(tag.getLong("weapon"));
        if (weapon == null) return false;
        tag.putLong("weapon", weapon);
        tag.putLongArray("bearings", Arrays.stream(tag.getLongArray("bearings")).mapToObj(map::map).filter(Objects::nonNull).mapToLong(Long::longValue).toArray());
        ListTag drives = tag.getList("drives", Tag.TAG_COMPOUND);
        for (int i = drives.size() - 1; i >= 0; i--) {
            CompoundTag drive = drives.getCompound(i);
            if (!drive.contains("bearing")) continue;
            Long bearing = map.map(drive.getLong("bearing"));
            if (bearing == null) drives.remove(i);
            else drive.putLong("bearing", bearing);
        }
        return true;
    }
}
