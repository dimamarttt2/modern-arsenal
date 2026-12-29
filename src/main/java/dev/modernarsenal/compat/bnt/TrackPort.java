package dev.modernarsenal.compat.bnt;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Real;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.qwxon.bitsntracks.access.KineticBlockEntityPhysicsAccess;
import dev.qwxon.bitsntracks.content.BntCogwheelPairing;
import dev.qwxon.bitsntracks.content.kinetics.cogwheel_chain.BntBeltTension;
import dev.qwxon.bitsntracks.content.suspension.BntSuspension;
import dev.qwxon.bitsntracks.physics.BntTuning;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One track's hydropneumatic suspension, through the wheels' arm rest point: {@code travel} below 0 lowers the hull
 * in blocks (0 = as built: an arm hardly drops lower), {@code pitch} tilts it in degrees along the track, raising the
 * +X / +Z end; {@code stiffness} and {@code damping} multiply the wrench values (0 = as set). Only wheels on BnT
 * suspension arms move.
 */
final class TrackPort extends BlockPlantPort<KineticBlockEntity> {
    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/bnt_track");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(
                    PortDef.input("travel", SignalType.REAL),
                    PortDef.input("pitch", SignalType.REAL),
                    PortDef.input("stiffness", SignalType.REAL),
                    PortDef.input("damping", SignalType.REAL)
            ),
            List.of(
                    PortDef.output("wheels", SignalType.REAL),
                    PortDef.output("extension", SignalType.REAL)
            )
    );

    private static final class Setting {
        double travel, pitch, stiffness, damping;
        List<KineticBlockEntity> wheels = List.of();
        long wheelsAt = -1000;
        boolean dirty;
    }

    private static final int WHEELS_TTL = 40;

    private final Setting set = memory(Setting::new);

    TrackPort(KineticBlockEntity wheel, EndpointId endpointId, String name) {
        super(wheel, endpointId, name);
    }

    @Override
    public ComponentTypeId componentType() {
        return TYPE;
    }

    @Override
    public ComponentSchema schema() {
        return SCHEMA;
    }

    @Override
    public void applyInput(String name, SignalValue value) {
        double v = real(value);
        double old = switch (name) {
            case "travel" -> set.travel;
            case "pitch" -> set.pitch;
            case "stiffness" -> set.stiffness;
            case "damping" -> set.damping;
            default -> Double.NaN;
        };
        switch (name) {
            case "travel" -> set.travel = Math.max(-1, Math.min(0, v));
            case "pitch" -> set.pitch = Math.max(-45, Math.min(45, v));
            case "stiffness" -> set.stiffness = Math.max(0, v);
            case "damping" -> set.damping = Math.max(0, v);
            default -> { return; }
        }
        List<KineticBlockEntity> wheels = wheels();
        double now = switch (name) {
            case "travel" -> set.travel;
            case "pitch" -> set.pitch;
            case "stiffness" -> set.stiffness;
            default -> set.damping;
        };
        if (now != old || set.dirty) {
            set.dirty = false;
            apply(wheels);
        }
    }

    @Override
    public SignalValue readOutput(String name) {
        List<KineticBlockEntity> wheels = wheels();
        return switch (name) {
            case "wheels" -> new Real(wheels.size());
            case "extension" -> new Real(wheels.stream()
                    .mapToDouble(w -> ((KineticBlockEntityPhysicsAccess) w).bnt$getExtension()).average().orElse(0));
            default -> new Real(0);
        };
    }

    private void apply(List<KineticBlockEntity> wheels) {
        if (wheels.isEmpty()) return;
        // BnT's along() is the axle; the track runs across it
        Vec3 along = BntSuspension.axis(blockEntity.getBlockState()) == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
        double mid = wheels.stream().mapToDouble(w -> station(w, along)).average().orElse(0);
        double slope = Math.tan(Math.toRadians(set.pitch));
        // arms barely drop below their rest point: the hull only goes down from as built, the tilt lowers one end
        double base = Math.max(0, -set.travel)
                + Math.abs(slope) * wheels.stream().mapToDouble(w -> Math.abs(station(w, along) - mid)).max().orElse(0);
        for (KineticBlockEntity w : wheels) {
            double[] t = new double[BntTuning.values().length];
            Arrays.fill(t, Double.NaN);
            KineticBlockEntityPhysicsAccess bnt = (KineticBlockEntityPhysicsAccess) w;
            if (set.stiffness > 0)
                t[BntTuning.STIFFNESS.ordinal()] = set.stiffness * BntTuning.STIFFNESS.scale(bnt.bnt$getTuning(BntTuning.STIFFNESS));
            if (set.damping > 0)
                t[BntTuning.DAMPING.ordinal()] = set.damping * BntTuning.DAMPING.scale(bnt.bnt$getTuning(BntTuning.DAMPING));
            TuningOverride o = (TuningOverride) w;
            o.modernarsenal$setTunings(t);
            // ride is the wheel's rise toward the hull: a lower hull over it
            o.modernarsenal$setRide(base - slope * (station(w, along) - mid));
        }
    }

    private static double station(KineticBlockEntity w, Vec3 along) {
        return Vec3.atCenterOf(w.getBlockPos()).dot(along);
    }

    /** The track's wheels as BnT's wrench finds them for "whole track": the chain, the paired wheels, the bogies. */
    private List<KineticBlockEntity> wheels() {
        Level level = blockEntity.getLevel();
        if (level == null) return List.of();
        long now = level.getGameTime();
        if (now - set.wheelsAt < WHEELS_TTL) return set.wheels;
        List<KineticBlockEntity> found = findWheels(level);
        if (!found.equals(set.wheels)) set.dirty = true;
        set.wheels = found;
        set.wheelsAt = now;
        return found;
    }

    private List<KineticBlockEntity> findWheels(Level level) {
        Set<BlockPos> chain = new LinkedHashSet<>(BntBeltTension.chainPositions(level, blockEntity.getBlockPos()));
        chain.add(blockEntity.getBlockPos());
        Set<BlockPos> all = new LinkedHashSet<>(chain);
        for (BlockPos p : chain) {
            BlockPos partner = BntCogwheelPairing.partnerPos(level, p);
            if (partner != null) all.add(partner);
            for (KineticBlockEntity cog : BntSuspension.bogieCogs(level, p)) all.add(cog.getBlockPos());
        }
        List<KineticBlockEntity> wheels = new ArrayList<>();
        for (BlockPos p : all) {
            if (level.getBlockEntity(p) instanceof KineticBlockEntity w
                    && w instanceof KineticBlockEntityPhysicsAccess bnt && bnt.bnt$isPhysicsEnabled()) wheels.add(w);
        }
        return wheels;
    }
}
