package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

/**
 * The target chosen on a monitor: {@code target} says there is one and it is seen, {@code azimuth} from the bow (+ right,
 * degrees), {@code distance} -1 when only the direction is known, world {@code position} and {@code velocity}. The input
 * {@code auto} switches the choice of the nearest target by itself.
 */
final class MonitorPort extends BlockPlantPort<MonitorBlockEntity> {

    private static final class Memory {
        boolean auto;
    }

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/monitor");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(List.of(PortDef.input("auto", SignalType.BOOLEAN)),
            List.of(PortDef.output("contacts", SignalType.REAL), PortDef.output("target", SignalType.BOOLEAN),
                    PortDef.output("azimuth", SignalType.REAL), PortDef.output("distance", SignalType.REAL),
                    PortDef.output("position", SignalType.VEC3), PortDef.output("velocity", SignalType.VEC3)));

    private final Memory memory = memory(Memory::new);

    MonitorPort(MonitorBlockEntity monitor, EndpointId endpoint) {
        super(monitor, endpoint, "");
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
        boolean on = bool(value);
        // a wire at rest leaves the button on the glass alone
        if (on != memory.auto) blockEntity.auto(on);
        memory.auto = on;
    }

    @Override
    public SignalValue readOutput(String name) {
        MonitorBlockEntity.Contact c = blockEntity.target();
        Vec3 at = c == null ? null : c.at();
        return switch (name) {
            case "contacts" -> new SignalValue.Real(blockEntity.contacts().size());
            case "target" -> new SignalValue.Bool(c != null);
            case "azimuth" -> new SignalValue.Real(c == null ? 0 : blockEntity.azimuth(c));
            case "distance" -> new SignalValue.Real(at == null ? -1 : at.distanceTo(blockEntity.centre()));
            case "velocity" -> vector(c == null || c.velocity() == null ? Vec3.ZERO : c.velocity());
            default -> vector(at == null ? Vec3.ZERO : at);
        };
    }

    private static SignalValue vector(Vec3 v) {
        return new SignalValue.Vec3(new Vector3d(v.x, v.y, v.z));
    }
}
