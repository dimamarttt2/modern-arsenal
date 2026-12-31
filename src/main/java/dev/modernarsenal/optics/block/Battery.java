package dev.modernarsenal.optics.block;

import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.optics.GazeMode;
import dev.modernarsenal.optics.GunLimits;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Battery fire of one channel. The sight stays the chosen weapon's; every other cannon of the channel that sits on a
 * mount of its own lays its own shot on the point that weapon is aimed at, and the battery button fires those that
 * got there. So the sight type only decides how the gunner picks the point.
 */
final class Battery {

    /** What the weapon list shows of a gun. */
    static final byte NONE = 0, LAYING = 1, READY = 2, OUT = 3, BLOCKED = 4;

    private static final double ON_TARGET = Math.toRadians(0.5);
    /** A block of the own vehicle this close ahead of the muzzle holds the fire. */
    private static final double CLEAR = 24;

    private static final class Gunner {
        GunLayer layer;
        GunLayer.Solver solver;
        double ticks;
    }

    private final OpticsModuleBlockEntity module;
    private final Map<BlockPos, Gunner> gunners = new HashMap<>();
    private byte[] states = new byte[0];

    Battery(OpticsModuleBlockEntity module) {
        this.module = module;
    }

    byte[] states() {
        return states;
    }

    void states(byte[] synced) {
        states = synced;
    }

    /** Whether the battery lays this mount, so the station leaves it alone. */
    boolean takes(Mount mount) {
        if (!module.battery() || mount == leading()) return false;
        List<BlockPos> weapons = module.weapons();
        for (int i = 0; i < weapons.size(); i++) if (mount == mountOf(weapons.get(i), i)) return true;
        return false;
    }

    @Nullable
    private Mount leading() {
        return module.selectedCannon().flatMap(c -> Seat.at(module.getLevel(), c)).map(Seat::mount).orElse(null);
    }

    /** The assembled mount of a weapon that takes part, null for one that does not. */
    @Nullable
    private Mount mountOf(BlockPos weapon, int index) {
        if (!module.inBattery(index) || !module.parts(LinkType.CANNON).contains(weapon)) return null;
        return Seat.at(module.getLevel(), weapon).map(Seat::mount).filter(Mount::assembled).orElse(null);
    }

    void tick(ServerLevel level, SightBlockEntity.Gaze gaze, boolean fire) {
        if (!module.battery() || gaze == null) {
            publish(new byte[0]);
            return;
        }
        List<BlockPos> weapons = module.weapons();
        BlockPos chosen = module.selectedCannon().orElse(null);
        Mount leading = leading();
        FireControl control = module.fireControl();
        Vec3 point = control.batteryPoint(level, gaze);
        // zero without a lock, and with one every gun leads by its own flight time
        Vec3 motion = control.targetMotion();
        byte[] next = new byte[weapons.size()];
        Map<Mount, Byte> laid = new HashMap<>();
        Set<Mount> ready = new LinkedHashSet<>();
        for (int i = 0; i < weapons.size(); i++) {
            BlockPos cannon = weapons.get(i);
            Mount mount = mountOf(cannon, i);
            if (mount == null) continue;
            // the gunner lays the chosen one, and what shares its mount goes with it
            byte state = mount == leading || cannon.equals(chosen) ? READY
                    : laid.computeIfAbsent(mount, m -> lay(level, cannon, m, point, motion));
            next[i] = state;
            if (state == READY) ready.add(mount);
        }
        publish(next);
        if (!fire || ready.isEmpty()) return;
        int interval = module.batteryInterval();
        if (interval == 0) ready.forEach(Mount::fire);
        else new ArrayList<>(ready).get((int) (level.getGameTime() / interval % ready.size())).fire();
    }

    private byte lay(ServerLevel level, BlockPos cannon, Mount mount, Vec3 point, Vec3 motion) {
        Gunner gunner = gunners.computeIfAbsent(cannon.immutable(), p -> new Gunner());
        GunLayer layer = GunLayer.of(level, cannon);
        layer.readLoaded(level);
        if (gunner.layer != layer) {
            gunner.layer = layer;
            gunner.solver = layer.solver();
        }
        GunLayer.Aim aim = gunner.solver.solve(level, point.add(motion.scale(gunner.ticks)));
        if (aim == null) return NONE;
        gunner.ticks = aim.reaches() ? aim.ticks() : 0;
        Vector3f dir = aim.dir().toVector3f();
        boolean steady = module.gazeMode() == GazeMode.STABILIZED;
        double yaw = mount.lay(true, cannon, dir, module.drives() && mount.full, module.rate(LinkType.TURRET_BEARING), steady);
        double pitch = mount.lay(false, cannon, dir, module.drives(), module.rate(LinkType.GUN_BEARING), steady);
        if (!aim.reaches() || !mount.full && Math.abs(yaw) > ON_TARGET
                || outside(mount.limits(true), mount.yaw(1), yaw) || outside(mount.limits(false), mount.pitch(1), pitch)) return OUT;
        if (Math.abs(yaw) > ON_TARGET || Math.abs(pitch) > ON_TARGET) return LAYING;
        return blocked(level, cannon, layer, aim.dir()) ? BLOCKED : READY;
    }

    /** Whether the angle asked for, the one now plus what is left to turn, lies past the stops. */
    private static boolean outside(@Nullable GunLimits.Range range, float now, double left) {
        if (range == null) return false;
        float middle = (range.min() + range.max()) / 2;
        float wanted = middle + Mth.wrapDegrees((float) (now + Math.toDegrees(left)) - middle);
        return wanted < range.min() - 0.5F || wanted > range.max() + 0.5F;
    }

    /** A superstructure of the own vehicle ahead of the muzzle. */
    private static boolean blocked(ServerLevel level, BlockPos cannon, GunLayer layer, Vec3 dir) {
        Shot shot = layer.shot();
        Vec3 muzzle = layer.pivot(level).add(dir.scale(Math.max(shot.reach(), 1.5) + 0.5));
        var hit = level.clip(new ClipContext(muzzle, muzzle.add(dir.scale(CLEAR)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK || Seat.at(level, hit.getBlockPos()).isPresent()) return false;
        SubLevel own = Sable.HELPER.getContaining(level, cannon), there = Sable.HELPER.getContaining(level, hit.getBlockPos());
        // a mount standing in the world has the world's blocks for its own
        return own == null ? there == null : there != null && SubLevelHelper.getConnectedChain(own).contains(there);
    }

    private void publish(byte[] next) {
        if (Arrays.equals(next, states)) return;
        states = next;
        module.fireControlChanged();
    }
}
