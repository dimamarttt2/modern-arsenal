package dev.modernarsenal.compat.bnt;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Bool;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Real;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.qwxon.bitsntracks.content.suspension.BntSuspensionControllerBlockEntity;
import dev.qwxon.bitsntracks.content.suspension.BntSuspensionControllerBlockEntity.Channel;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * BnT 3.2.0's Suspension Controller: {@code height}, {@code pitch} and {@code roll}, each -1..1. An input wins over
 * the block's slider and redstone, as a computer does; without a wire it reads NaN and the slider keeps the channel.
 * The {@code _now} outputs say how far the suspension has moved: it goes at the speed of the shaft.
 */
final class SuspensionControllerPort extends BlockPlantPort<BntSuspensionControllerBlockEntity> {

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/bnt_suspension");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(input("height"), input("pitch"), input("roll")),
            List.of(
                    PortDef.output("height_now", SignalType.REAL),
                    PortDef.output("pitch_now", SignalType.REAL),
                    PortDef.output("roll_now", SignalType.REAL),
                    PortDef.output("moving", SignalType.BOOLEAN)
            )
    );

    private static final class Written {
        final Object[] owners = {new Object(), new Object(), new Object()};
        final double[] values = new double[Channel.COUNT];

        Written() {
            Arrays.fill(values, Double.NaN);
        }
    }

    private final Written written = memory(Written::new);

    SuspensionControllerPort(BntSuspensionControllerBlockEntity controller, EndpointId endpointId, String name) {
        super(controller, endpointId, name);
    }

    private static PortDef input(String name) {
        return PortDef.input(name, SignalType.REAL, new Real(Double.NaN));
    }

    private static Channel channel(String name) {
        return Channel.valueOf(name.toUpperCase(Locale.ROOT));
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
        if (SCHEMA.inputs().stream().noneMatch(p -> p.name().equals(name))) return;
        Channel channel = channel(name);
        int i = channel.ordinal();
        double v = real(value);
        // every program() is synced to the players: only on change
        if (Double.compare(v, written.values[i]) == 0) return;
        written.values[i] = v;
        if (Double.isNaN(v)) blockEntity.releaseProgram(written.owners[i]);
        else blockEntity.program(written.owners[i], channel, v);
    }

    @Override
    public SignalValue readOutput(String name) {
        return name.equals("moving") ? new Bool(blockEntity.isAdjusting()) : new Real(blockEntity.actuator(channel(name.replace("_now", ""))));
    }
}
