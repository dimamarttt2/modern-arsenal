package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * {@code signal} picks one of {@code signals}, 0 is the most dangerous. Of that one: {@code kind} (0 holds this vehicle,
 * 1 tracking radar, 2 search radar, -1 none), {@code azimuth} from the bow mark (+ right, degrees), world
 * {@code direction}, {@code strength} 0..1. {@code held}: some radar holds this vehicle now.
 */
final class WarnerPort extends BlockPlantPort<WarnerBlockEntity> {

    private static final class Memory {
        int signal;
    }

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/radar_warner");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(List.of(PortDef.input("signal", SignalType.REAL)),
            List.of(PortDef.output("signals", SignalType.REAL), PortDef.output("held", SignalType.BOOLEAN),
                    PortDef.output("kind", SignalType.REAL), PortDef.output("azimuth", SignalType.REAL),
                    PortDef.output("direction", SignalType.VEC3), PortDef.output("strength", SignalType.REAL)));

    private final Memory memory = memory(Memory::new);

    WarnerPort(WarnerBlockEntity warner, EndpointId endpoint) {
        super(warner, endpoint, "");
    }

    @Override
    public String deviceName() {
        return blockEntity.deviceName();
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
        if (name.equals("signal")) memory.signal = (int) real(value);
    }

    @Override
    public SignalValue readOutput(String name) {
        List<WarnerBlockEntity.Signal> all = blockEntity.signals();
        WarnerBlockEntity.Signal s = memory.signal >= 0 && memory.signal < all.size() ? all.get(memory.signal) : null;
        return switch (name) {
            case "signals" -> new SignalValue.Real(all.size());
            case "held" -> new SignalValue.Bool(all.stream().anyMatch(x -> x.kind == WarnerBlockEntity.Kind.HELD));
            case "kind" -> new SignalValue.Real(s == null ? -1 : s.kind.ordinal());
            case "azimuth" -> new SignalValue.Real(s == null ? 0 : blockEntity.fromBow(s.way));
            case "strength" -> new SignalValue.Real(s == null ? 0 : s.strength);
            default -> RadarPort.vector(s == null ? Vec3.ZERO : s.way);
        };
    }
}
