package dev.modernarsenal.weapons;

import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A machine gun linked to a sight as a weapon: its round, muzzle and barrel for the fire control, like a loaded
 * cannon's, so the sight lays the turret for the bullet's flight.
 */
public final class MachineGunShots {

    public static void init() {
        Ballistics.registerLoaded(MachineGunShots::loaded);
        Ballistics.registerAxis(MachineGunShots::axis);
        WeaponInfo.register((level, pos) -> GunHost.at(level, pos).isPresent() ? new WeaponInfo("machine_gun", null) : null);
    }

    /** The round at the gun's muzzle speed, muzzle and barrel in the body's block space; null for another block. */
    private static Shot loaded(ServerLevel level, BlockPos pos) {
        Gun gun = GunHost.at(level, pos).orElse(null);
        if (gun == null) return null;
        return gun.profile().map(p -> {
            Shot probe = Bullets.probe(level, p.round());
            if (probe == null) return null;
            float mountYaw = gun.yaw(1) - gun.swivel(1);
            Vec3 pivot = gun.local(p, mountYaw, gun.yaw(1), gun.pitch(1), Vec3.ZERO);
            Vec3 muzzle = gun.local(p, mountYaw, gun.yaw(1), gun.pitch(1), new Vec3(0, 0, -p.muzzle()));
            return new Shot(muzzle, barrel(gun), p.speed(), probe.power(), probe.type(), probe.data(), probe.round(),
                    muzzle.distanceTo(pivot));
        }).orElse(null);
    }

    /** The barrel in the world now. */
    private static Vec3 axis(ServerLevel level, BlockPos pos) {
        Gun gun = GunHost.at(level, pos).orElse(null);
        if (gun == null) return null;
        Vec3 dir = barrel(gun);
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body == null ? dir : body.logicalPose().transformNormal(dir);
    }

    private static Vec3 barrel(Gun gun) {
        Vector3f d = gun.aim(gun.yaw(1), gun.pitch(1)).transform(new Vector3f(0, 0, -1));
        return new Vec3(d.x, d.y, d.z).normalize();
    }

    private MachineGunShots() {}
}
