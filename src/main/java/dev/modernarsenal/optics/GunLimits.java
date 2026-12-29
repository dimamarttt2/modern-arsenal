package dev.modernarsenal.optics;

import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.Seat;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * How far the chosen gun and its turret turn, degrees: the gun above the hull's deck, the turret clockwise from the hull's
 * front (past 180 when the arc goes through the rear). A null range turns freely or is not known.
 */
public record GunLimits(Range gun, Range turret) {

    public record Range(float min, float max) {

        private Range within(Range other) {
            return other == null ? this : new Range(Math.max(min, other.min), Math.min(max, other.max));
        }

        private boolean near(Range other) {
            return other != null && Math.abs(min - other.min) < STEP && Math.abs(max - other.max) < STEP;
        }
    }

    public static final GunLimits NONE = new GunLimits(null, null);
    /** The angles are measured on moving bodies: a smaller change is not sent. */
    private static final float STEP = 0.5F;
    private static final double TURN = 2 * Math.PI;
    private static final List<Function<BlockEntity, Range>> CANNONS = new ArrayList<>();

    /** Mods whose cannon mounts have elevation limits of their own; null for other blocks. */
    public static void registerCannon(Function<BlockEntity, Range> reader) {
        CANNONS.add(reader);
    }

    /** The block on the hull that carries the channel's turret, else its gun, else the channel. */
    public static BlockPos hull(OpticsModuleBlockEntity module) {
        return module.parts(LinkType.TURRET_BEARING).stream().findFirst()
                .or(() -> module.layingGunBearings().stream().findFirst()).orElse(module.getBlockPos());
    }

    public static GunLimits of(ServerLevel level, OpticsModuleBlockEntity module) {
        Vector3f up = rotation(level, hull(module)).transform(new Vector3f(0, 1, 0));
        return new GunLimits(gun(level, module, up), turret(level, module, up));
    }

    private static Range gun(ServerLevel level, OpticsModuleBlockEntity module, Vector3f up) {
        Range cannon = module.selectedCannon().map(pos -> cannon(level, pos)).orElse(null);
        Optional<BlockPos> bearing = module.layingGunBearings().stream().filter(level::hasChunkAt).findFirst();
        Vector3f barrel = module.barrel();
        // a mount that carries the gun or the channel needs no bearing linked
        Mount carrier = seated(level, module.selectedCannon().orElse(null), module.getBlockPos());
        if (bearing.isEmpty() && carrier == null) return cannon;
        if (barrel == null || barrel.lengthSquared() < 1e-6F) return null;
        barrel = new Vector3f(barrel).normalize();
        double pitch = Math.toDegrees(Math.asin(Math.clamp(barrel.dot(up), -1F, 1F)));
        Mount mount = bearing.flatMap(pos -> Mount.at(level, pos)).orElse(carrier);
        if (mount != null) {
            if (!mount.assembled()) return null;
            Range own = mount.limits(false);
            float rest = (float) pitch - mount.pitch(1);
            return new Range(own.min + rest, own.max + rest).within(cannon);
        }
        if (!(level.getBlockEntity(bearing.get()) instanceof AbstractDynamicMotorBlockEntity motor)) return null;
        float raises = axis(level, motor).cross(barrel).dot(up);
        return Math.abs(raises) < 0.5F ? null : range(motor, Math.signum(raises) * sign(module, bearing.get()), pitch);
    }

    private static Range turret(ServerLevel level, OpticsModuleBlockEntity module, Vector3f up) {
        Optional<BlockPos> bearing = module.parts(LinkType.TURRET_BEARING).stream().filter(level::hasChunkAt).findFirst();
        Mount mount = bearing.flatMap(pos -> Mount.at(level, pos))
                .orElse(seated(level, module.getBlockPos(), module.selectedCannon().orElse(null)));
        if (mount != null) return mount.assembled() ? mount.limits(true) : null;
        if (bearing.isEmpty()) return null;
        if (!(level.getBlockEntity(bearing.get()) instanceof AbstractDynamicMotorBlockEntity motor)) return null;
        float upright = axis(level, motor).dot(up);
        return Math.abs(upright) < 0.7F ? null : range(motor, -Math.signum(upright) * sign(module, bearing.get()), turned(level, module, bearing.get()));
    }

    /** The mount carrying the first of the blocks, else the second; null when neither rides one. */
    private static Mount seated(Level level, BlockPos first, BlockPos second) {
        for (BlockPos pos : new BlockPos[]{first, second}) {
            var seat = pos == null ? Optional.<Seat>empty() : Seat.at(level, pos);
            if (seat.isPresent()) return seat.get().mount();
        }
        return null;
    }

    /** The turret from the hull's front, degrees clockwise: the front is where the channel looks with the turret at zero. */
    public static float turned(Level level, OpticsModuleBlockEntity module, BlockPos bearing) {
        Vector3f front = module.forwardLocal();
        Vector3f now = rotation(level, bearing).conjugate().mul(rotation(level, module.getBlockPos())).transform(new Vector3f(front));
        double turn = Math.atan2(now.x, -now.z) - Math.atan2(front.x, -front.z);
        return (float) Math.toDegrees(Math.IEEEremainder(turn, TURN));
    }

    /** A motor's limits as those of an angle that is {@code value} now and grows ({@code way} 1) or falls (-1) with the motor's. */
    private static Range range(AbstractDynamicMotorBlockEntity motor, double way, double value) {
        if (!motor.jointLimitEnabled()) return null;
        return range(motor.jointLimitMin(), motor.jointLimitMax(), motor.jointLimitAcrossWrap(), motor.currentAngle(), way, value);
    }

    /** Synaxis takes the arc between the two angles, or with {@code acrossWrap} the one through half a turn. */
    static Range range(double a, double b, boolean acrossWrap, double now, double way, double value) {
        double low = Math.min(a, b), high = Math.max(a, b);
        double start = acrossWrap ? high : low, width = acrossWrap ? TURN - (high - low) : high - low;
        if (width >= TURN - 1e-6) return null;
        double below = ((now - start) % TURN + TURN) % TURN;
        // pressed past a limit, it is just outside the arc
        if (below > (width + TURN) / 2) below -= TURN;
        double above = width - below;
        return new Range((float) (value - Math.toDegrees(way > 0 ? below : above)), (float) (value + Math.toDegrees(way > 0 ? above : below)));
    }

    private static Range cannon(Level level, BlockPos pos) {
        BlockEntity be = level.hasChunkAt(pos) ? level.getBlockEntity(pos) : null;
        for (var reader : CANNONS) {
            Range range = be == null ? null : reader.apply(be);
            if (range != null) return range;
        }
        return null;
    }

    private static double sign(OpticsModuleBlockEntity module, BlockPos bearing) {
        return module.station().map(s -> s.drive(bearing).sign).orElse(1.0);
    }

    private static Vector3f axis(Level level, AbstractDynamicMotorBlockEntity motor) {
        return rotation(level, motor.getBlockPos()).transform(motor.renderAxis().step());
    }

    public static Quaternionf rotation(Level level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body == null ? new Quaternionf() : new Quaternionf(body.logicalPose().orientation());
    }

    public boolean near(GunLimits other) {
        return (gun == null ? other.gun == null : gun.near(other.gun)) && (turret == null ? other.turret == null : turret.near(other.turret));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        save(tag, "gun", gun);
        save(tag, "turret", turret);
        return tag;
    }

    private static void save(CompoundTag tag, String name, Range range) {
        if (range == null) return;
        tag.putFloat(name + "Min", range.min);
        tag.putFloat(name + "Max", range.max);
    }

    public static GunLimits load(CompoundTag tag) {
        return new GunLimits(load(tag, "gun"), load(tag, "turret"));
    }

    private static Range load(CompoundTag tag, String name) {
        return tag.contains(name + "Min") ? new Range(tag.getFloat(name + "Min"), tag.getFloat(name + "Max")) : null;
    }
}
