package dev.modernarsenal.compat.tracks;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Real;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.compat.offroad.ArsenalWheelBlockEntity;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.qwxon.tracks.content.blocks.sable_track.SableTrackBlockEntity;
import dev.qwxon.tracks.mixin_interface.WheelMountOffsetAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

/**
 * A Tracks+ track block or offroad wheel mount, with the values its Suspension Key sets: {@code height} (blocks, the
 * whole track for a track block) and the tuning multipliers. A write moves the value in the key's own steps, so it
 * lands on what a player could set; reading gives the current value. Our own wheel also takes {@code steer} (-1..1)
 * and {@code brake} (0..1) and tells its {@code extension} and whether it is {@code grounded}.
 */
final class TracksPort extends BlockPlantPort<KineticBlockEntity> {
    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/tracks");
    private static final List<String> WHEEL = List.of("spring", "damping", "drive", "grip");
    private static final List<String> TRACK = List.of("strength", "spring", "damping", "drive", "grip",
            "bump_clearance", "bump_force", "max_impulse");
    private static final int MAX_STEPS = 400;

    private final List<String> tunings;
    private final ComponentSchema schema;

    TracksPort(KineticBlockEntity be, EndpointId endpointId, String name) {
        super(be, endpointId, name);
        tunings = be instanceof SableTrackBlockEntity ? TRACK : WHEEL;
        List<PortDef> in = new ArrayList<>(), out = new ArrayList<>();
        for (String n : names()) {
            in.add(PortDef.input(n, SignalType.REAL));
            out.add(PortDef.output(n, SignalType.REAL));
        }
        if (be instanceof ArsenalWheelBlockEntity) {
            in.add(PortDef.input("steer", SignalType.REAL));
            in.add(PortDef.input("brake", SignalType.REAL));
            out.add(PortDef.output("extension", SignalType.REAL));
            out.add(PortDef.output("grounded", SignalType.BOOLEAN));
        }
        schema = ComponentSchema.of(in, out);
    }

    static boolean supports(Object be) {
        return be instanceof SableTrackBlockEntity || be instanceof WheelMountOffsetAccess;
    }

    @Override
    public ComponentTypeId componentType() {
        return TYPE;
    }

    @Override
    public ComponentSchema schema() {
        return schema;
    }

    @Override
    public void applyInput(String name, SignalValue value) {
        if (!(value instanceof Real r)) return;
        if (blockEntity instanceof ArsenalWheelBlockEntity wheel) {
            if (name.equals("steer")) wheel.steer(r.value());
            if (name.equals("brake")) wheel.brake(r.value());
        }
        if (name.equals("height")) moveTo(height(), r.value(), steps -> adjustHeight(steps));
        else if (tunings.contains(name)) moveTo(get(name), r.value(), steps -> adjust(name, steps));
    }

    @Override
    public SignalValue readOutput(String name) {
        if (blockEntity instanceof ArsenalWheelBlockEntity wheel) {
            if (name.equals("extension")) return new Real(wheel.extension());
            if (name.equals("grounded")) return new SignalValue.Bool(wheel.grounded());
        }
        return new Real(name.equals("height") ? height() : tunings.contains(name) ? get(name) : 0);
    }

    private List<String> names() {
        List<String> all = new ArrayList<>(tunings);
        all.addFirst("height");
        return all;
    }

    /** Steps one way toward the target; stops at a limit or on reaching it, keeping the nearer of the last two. */
    private static void moveTo(double now, double target, IntToDoubleFunction step) {
        if (Math.abs(target - now) < 1e-9) return;
        int dir = target > now ? 1 : -1;
        for (int i = 0; i < MAX_STEPS; i++) {
            double next = step.applyAsDouble(dir);
            if (next == now) return;
            if ((target - next) * dir <= 0) {
                if (Math.abs(target - next) > Math.abs(target - now)) step.applyAsDouble(-dir);
                return;
            }
            now = next;
        }
    }

    private double height() {
        return blockEntity instanceof SableTrackBlockEntity t ? t.getLerpedHeightOffset(1)
                : ((WheelMountOffsetAccess) blockEntity).tracks$getLerpedHeightOffset(1);
    }

    private double adjustHeight(int steps) {
        return blockEntity instanceof SableTrackBlockEntity t ? t.adjustHeightOffset(steps, true)
                : ((WheelMountOffsetAccess) blockEntity).tracks$adjustHeightOffset(steps, false);
    }

    private double get(String key) {
        return blockEntity instanceof SableTrackBlockEntity t ? t.getTuning(key)
                : ((WheelMountOffsetAccess) blockEntity).tracks$getTuning(key);
    }

    private double adjust(String key, int steps) {
        return blockEntity instanceof SableTrackBlockEntity t ? t.adjustTuning(key, steps)
                : ((WheelMountOffsetAccess) blockEntity).tracks$adjustTuning(key, steps);
    }
}
