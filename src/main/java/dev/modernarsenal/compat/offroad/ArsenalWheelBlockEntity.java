package dev.modernarsenal.compat.offroad;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.modernarsenal.compat.offroad.mixin.WheelMountAccess;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.components.TireLike;
import dev.ryanhcode.offroad.index.OffroadDataComponents;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Offroad's wheel mount whose tire is a solid wheel. Within the suspension's travel the spring, damping, drive and
 * grip are offroad's own, so a tuned mount rides the same; the ground is felt by the whole round tire, and past the
 * end of the travel, as against walls, the wheel is a hard contact that cannot be pushed through by weight.
 */
public class ArsenalWheelBlockEntity extends WheelMountBlockEntity {

    /** Offroad's suspension: travel, and the length of it left when the axle stands at zero extension. */
    private static final double TRAVEL = 0.65;
    static final double STOP = 0.10833333333333334;
    private static final double STEER_LIMIT = Math.PI / 6;
    /** Share of a hard contact's depth taken out per substep, the depth let be, and the speed it may push out at. */
    private static final double PUSH_OUT = 0.25;
    private static final double SLOP = 0.02;
    private static final double MAX_PUSH_SPEED = 3.0;
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final int CREW_REFRESH = 10;

    /**
     * What a body's wheels have pushed it by in this substep, in its frame about the centre of mass. The batch reaches
     * the body only at the end, so a hard contact reads it here: blind to each other, many wheels throw the body up.
     */
    private static final class Pending {
        int round;
        final Vector3d linear = new Vector3d();
        final Vector3d angular = new Vector3d();

        void add(MassData mass, Vector3dc point, Vector3dc impulse) {
            linear.add(impulse);
            angular.add(new Vector3d(point).sub(mass.getCenterOfMass()).cross(impulse));
        }

        Vector3d velocity(MassData mass, Vector3dc point) {
            return mass.getInverseInertiaTensor().transform(angular, new Vector3d())
                    .cross(new Vector3d(point).sub(mass.getCenterOfMass())).fma(mass.getInverseMass(), linear);
        }
    }

    private static final Map<SubLevel, Pending> PENDING = new WeakHashMap<>();
    private int round;

    private Collection<SubLevel> crew = List.of();
    private long crewTick = Long.MIN_VALUE;

    private double extension = 0.5;
    private double lastExtension = 0.5;
    private boolean grounded;
    /** Bus values in place of redstone, NaN until written. */
    private double busSteer = Double.NaN;
    private double busBrake = Double.NaN;

    public ArsenalWheelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    // --- physics ---

    @Override
    public void sable$physicsTick(ServerSubLevel body, RigidBodyHandle handle, double dt) {
        TireLike tire = tire();
        grounded = false;
        if (tire == null) return;
        MassData mass = body.getMassTracker();
        if (mass.isInvalid()) return;
        Pose3dc pose = body.logicalPose();
        WheelTuning tuning = WheelTuning.of(this);
        Direction facing = facing();
        double radius = tire.radius();
        Vector3d axle = axle(tuning);
        Vector3d forward = steered(alongAxis(facing));
        WheelProbe.Result touch = new WheelProbe(level, pose, crew(body))
                .probe(axle, extension, radius, forward, steered(vector(facing)));

        extension = Mth.clamp(touch.extension(), -radius, TRAVEL);
        Pending pending = pending(body);
        for (WheelProbe.Wall wall : touch.walls()) {
            push(body, mass, pose, pending, wall.hit(), wall.hit().normal(), wall.depth(), dt);
        }
        WheelProbe.Hit ground = touch.ground();
        if (ground != null) {
            grounded = true;
            suspension(body, mass, pose, pending, tuning, tire, touch, forward, dt);
            double depth = -STOP - touch.extension();
            if (depth > 0) {
                // from the ground to the axle at its upper stop: a kerb pushes back as well as up
                Vector3d normal = new Vector3d(axle).add(0, STOP, 0).sub(ground.point());
                normal.fma(-normal.dot(steered(vector(facing))), steered(vector(facing)));
                if (ground.inside() || normal.y < 0.2 * radius) normal.set(UP);
                push(body, mass, pose, pending, ground, normal.normalize(), depth, dt);
            }
        }
        WheelMountAccess.modernarsenal$queue().add(this);
    }

    /** Offroad's own forces at offroad's own point, so that every setting means what it did there. */
    private void suspension(ServerSubLevel body, MassData mass, Pose3dc pose, Pending pending, WheelTuning tuning,
                            TireLike tire, WheelProbe.Result touch, Vector3dc forward, double dt) {
        Direction facing = facing();
        Vector3d point = blockCentre().add(vector(facing).mul(1 + tuning.longitudinal()))
                .add(vector(facing.getClockWise()).mul(tuning.lateral())).add(0, tuning.height(), 0);
        double strength = getBehaviour(ScrollValueBehaviour.TYPE).getValue();
        double m = Math.min(1.0 / mass.getInverseNormalMass(point, UP), strength) * 10.0 * tuning.damping();
        Vector3d velocity = pose.transformNormalInverse(Sable.HELPER.getVelocity(level, point, new Vector3d()));

        double length = Mth.clamp(STOP + touch.extension(), 0.0, TRAVEL);
        double spring = (TRAVEL - length) * m * 40.0 * tuning.spring() - velocity.y * m;
        Vector3d impulse = new Vector3d(touch.ground().normal()).mul(spring * dt);

        double friction = Math.max(tire.minimumFriction(),
                fudgeFriction(PhysicsBlockPropertyHelper.getFriction(level.getBlockState(touch.ground().block()))));
        double surface = Math.min(friction, 1.0);
        double brake = brake();
        double speed = facing.getAxis() == Direction.Axis.X ? getSpeed() : -getSpeed();
        double rolling = velocity.dot(forward) * -(0.075 + brake * 0.3) * surface * 2.0 * m
                + speed * (1.0 - brake) * surface * 1.75 * tuning.drive();
        impulse.fma(rolling * dt, forward);
        Vector3d side = steered(vector(Direction.get(Direction.AxisDirection.POSITIVE, facing.getAxis())));
        impulse.fma(velocity.dot(side) * -0.6 * tuning.grip() * friction * 2.0 * m * dt, side);
        pending.add(mass, point, impulse);
        ((WheelMountAccess) this).modernarsenal$forces().applyImpulseAtPoint(body, point, impulse);
    }

    /**
     * A hard contact: stops the wheel's approach along {@code normal} and eases it out of {@code depth}. The body it
     * stands on takes the opposite impulse.
     */
    private void push(ServerSubLevel body, MassData mass, Pose3dc pose, Pending pending, WheelProbe.Hit hit,
                      Vector3dc normal, double depth, double dt) {
        Vector3d velocity = Sable.HELPER.getVelocity(level, hit.point(), new Vector3d());
        double inverse = mass.getInverseNormalMass(hit.point(), normal);
        ServerSubLevel other = hit.other() instanceof ServerSubLevel s && !s.getMassTracker().isInvalid() ? s : null;
        Vector3d otherPoint = null;
        Vector3d otherNormal = null;
        if (other != null) {
            otherPoint = new Vector3d(hit.otherPoint().x, hit.otherPoint().y, hit.otherPoint().z);
            otherNormal = other.logicalPose().transformNormalInverse(pose.transformNormal(new Vector3d(normal)));
            velocity.sub(Sable.HELPER.getVelocity(level, otherPoint, new Vector3d()));
            inverse += other.getMassTracker().getInverseNormalMass(otherPoint, otherNormal);
        }
        double out = pose.transformNormalInverse(velocity).add(pending.velocity(mass, hit.point())).dot(normal);
        double wanted = Math.min(Math.max(0, depth - SLOP) * PUSH_OUT / dt, MAX_PUSH_SPEED);
        if (out >= wanted) return;
        double impulse = (wanted - out) / inverse;
        Vector3d push = new Vector3d(normal).mul(impulse);
        pending.add(mass, hit.point(), push);
        ((WheelMountAccess) this).modernarsenal$forces().applyImpulseAtPoint(body, hit.point(), push);
        if (other != null) {
            RigidBodyHandle.of(other).applyImpulseAtPoint(otherPoint, otherNormal.mul(-impulse));
        }
    }

    /** The body's sum of this substep; the first wheel to come round again opens the next one. */
    private Pending pending(SubLevel body) {
        Pending p = PENDING.computeIfAbsent(body, b -> new Pending());
        if (round == p.round) {
            p.round++;
            p.linear.zero();
            p.angular.zero();
        }
        round = p.round;
        return p;
    }

    // --- geometry, in the frame of the mount's body ---

    /** The wheel's centre at zero extension where it is drawn: the steering knuckle, then the hub on it. */
    private Vector3d axle(WheelTuning tuning) {
        Direction facing = facing();
        return blockCentre().add(vector(facing).mul(0.75 - tuning.longitudinal()))
                .add(steered(vector(facing)).mul(0.625))
                .add(vector(facing.getClockWise()).mul(tuning.lateral())).add(0, tuning.height(), 0);
    }

    private Vector3d blockCentre() {
        Vec3 c = getBlockPos().getCenter();
        return new Vector3d(c.x, c.y, c.z);
    }

    private Vector3d steered(Vector3d direction) {
        return direction.rotateY(getChasingYaw());
    }

    /** The way the tire rolls when not steered, with offroad's sign. */
    private static Vector3d alongAxis(Direction facing) {
        return facing.getAxis() == Direction.Axis.X ? new Vector3d(0, 0, 1) : new Vector3d(1, 0, 0);
    }

    private static Vector3d vector(Direction d) {
        return new Vector3d(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    private Direction facing() {
        return getBlockState().getValue(WheelMountBlock.HORIZONTAL_FACING);
    }

    private TireLike tire() {
        return getHeldItem().get(OffroadDataComponents.TIRE);
    }

    private Collection<SubLevel> crew(SubLevel body) {
        long now = level.getGameTime();
        if (crewTick == Long.MIN_VALUE || now - crewTick >= CREW_REFRESH) {
            crewTick = now;
            crew = SubLevelHelper.getConnectedChain(body);
        }
        return crew;
    }

    // --- control ---

    @Override
    protected double computeYaw() {
        // offroad's redstone reading also tells the client about the signal lamps
        double redstone = super.computeYaw();
        return Double.isNaN(busSteer) ? redstone : -busSteer * STEER_LIMIT;
    }

    private double brake() {
        return Double.isNaN(busBrake) ? BrakeSignal.at(level, getBlockPos()) / 15.0 : busBrake;
    }

    /** -1..1, positive as a signal from the clockwise side; takes over from redstone until the block is reloaded. */
    public void steer(double value) {
        double next = Math.round(Mth.clamp(value, -1, 1) * 60) / 60.0;
        if (next == busSteer) return;
        busSteer = next;
        sendData();
    }

    /** 0..1; takes over from redstone until the block is reloaded. */
    public void brake(double value) {
        busBrake = Mth.clamp(value, 0, 1);
    }

    public double extension() {
        return extension;
    }

    public boolean grounded() {
        return grounded;
    }

    // --- client ---

    @Override
    public void tick() {
        super.tick();
        if (!level.isClientSide) return;
        lastExtension = extension;
        TireLike tire = tire();
        SubLevel body = Sable.HELPER.getContaining(this);
        if (tire == null || body == null) {
            extension = super.getLerpedExtension(1);
            return;
        }
        Direction facing = facing();
        double touch = new WheelProbe(level, body.logicalPose(), crew(body)).probe(axle(WheelTuning.of(this)), extension,
                tire.radius(), steered(alongAxis(facing)), steered(vector(facing))).extension();
        extension = Mth.lerp(0.7, extension, Mth.clamp(touch, -0.45, TRAVEL));
    }

    @Override
    public double getLerpedExtension(float partialTick) {
        return Mth.lerp(partialTick, lastExtension, extension);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket && !Double.isNaN(busSteer)) tag.putDouble("BusSteer", busSteer);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) busSteer = tag.contains("BusSteer") ? tag.getDouble("BusSteer") : Double.NaN;
    }
}
