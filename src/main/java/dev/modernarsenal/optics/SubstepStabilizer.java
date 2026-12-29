package dev.modernarsenal.optics;

import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import com.verr1.synaxis.foundation.physics.BodyId;
import com.verr1.synaxis.foundation.physics.PhysicsBodyView;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import com.verr1.synaxis.foundation.physics.event.PhysicsSubstepContext;
import com.verr1.synaxis.foundation.physics.event.PhysicsSubstepPhase;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The stabilizer between game ticks. {@link TurretDrive} lays each bearing once a tick; here, every physics substep
 * before the motors run, the bearing's target is moved by how far its body has turned since that tick about the
 * bearing's axis, so the barrel holds its world aim however the hull turns in between.
 */
public final class SubstepStabilizer {

    private record Key(ResourceKey<Level> dimension, BlockPos pos) {}

    /** One tick's laying: the motor's target then, the world aim, and the aim in the body's frame at the first substep. */
    private static final class Hold {
        final BodyId body;
        final AbstractDynamicMotorBlockEntity motor;
        final double base;
        final double sign;
        final Vector3f axis;
        final Vector3f target;
        volatile Vector3f was;

        Hold(BodyId body, AbstractDynamicMotorBlockEntity motor, double base, double sign, Vector3f axis, Vector3f target) {
            this.body = body;
            this.motor = motor;
            this.base = base;
            this.sign = sign;
            this.axis = axis;
            this.target = target;
        }
    }

    private static final Map<Key, Hold> HOLDS = new ConcurrentHashMap<>();
    /** More than this within one tick is not a hull turn to follow: the correction is skipped. */
    private static final double MAX_TURN = Math.toRadians(20.0);

    static void register() {
        SynaxisPhysics.substepEvents().register(ModernArsenal.id("turret_stabilizer"), PhysicsSubstepPhase.BEFORE_CONTROLS,
                SubstepStabilizer::onSubstep);
    }

    /**
     * Holds the bearing's world aim until the next tick: {@code base} is the joint target just sent, {@code sign} the
     * bearing's polarity, {@code axis} its axis in the body's frame, {@code target} the world aim direction.
     */
    static void hold(ServerLevel level, AbstractDynamicMotorBlockEntity motor, double base, double sign, Vector3f axis,
                     Vector3f target) {
        Key key = new Key(level.dimension(), motor.getBlockPos());
        Optional<BodyId> body = SynaxisPhysics.bodyAt(level, motor.getBlockPos());
        if (body.isEmpty() || body.get().isGround() || Double.isNaN(base)) {
            HOLDS.remove(key);
            return;
        }
        HOLDS.put(key, new Hold(body.get(), motor, base, sign, new Vector3f(axis), new Vector3f(target)));
    }

    static void drop(ServerLevel level, BlockPos pos) {
        HOLDS.remove(new Key(level.dimension(), pos));
    }

    private static void onSubstep(PhysicsSubstepContext ctx) {
        for (Map.Entry<Key, Hold> e : HOLDS.entrySet()) {
            if (!e.getKey().dimension().equals(ctx.dimension())) continue;
            Hold h = e.getValue();
            if (h.motor.isRemoved()) {
                HOLDS.remove(e.getKey(), h);
                continue;
            }
            Optional<PhysicsBodyView> view = ctx.body(h.body);
            if (view.isEmpty()) continue;
            Vector3d local = view.get().worldToModel().transformDirection(new Vector3d(h.target.x, h.target.y, h.target.z));
            if (local.lengthSquared() < 1.0e-12) continue;
            local.normalize();
            Vector3f is = new Vector3f((float) local.x, (float) local.y, (float) local.z);
            if (h.was == null) {
                h.was = is;
                continue;
            }
            AimMath.signedAngle(h.axis, h.was, is)
                    .filter(turn -> Math.abs(turn) < MAX_TURN)
                    .ifPresent(turn -> h.motor.setTarget(h.base + h.sign * turn));
        }
    }

    private SubstepStabilizer() {}
}
