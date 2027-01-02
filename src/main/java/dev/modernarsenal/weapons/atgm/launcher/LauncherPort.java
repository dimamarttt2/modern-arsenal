package dev.modernarsenal.weapons.atgm.launcher;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import dev.modernarsenal.synaxis.BlockPlantPort;

import java.util.List;

/**
 * An ATGM mount on the bus: {@code fire} launches one missile each time it turns on, {@code detonate} sets off its
 * remote-fused torpedoes; counts are of its whole group.
 */
final class LauncherPort extends BlockPlantPort<AtgmLauncherBlockEntity> {

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/atgm_launcher");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(PortDef.input("fire", SignalType.BOOLEAN), PortDef.input("detonate", SignalType.BOOLEAN)),
            List.of(PortDef.output("loaded", SignalType.REAL), PortDef.output("tubes", SignalType.REAL),
                    PortDef.output("ready", SignalType.BOOLEAN)));

    private static final class Memory {
        private boolean fire, detonate;
    }

    LauncherPort(AtgmLauncherBlockEntity mount, EndpointId endpoint) {
        super(mount, endpoint, "");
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
        Memory memory = memory(Memory::new);
        boolean on = bool(value);
        if (name.equals("detonate")) {
            if (on && !memory.detonate) blockEntity.detonate();
            memory.detonate = on;
        } else {
            if (on && !memory.fire) blockEntity.fire();
            memory.fire = on;
        }
    }

    @Override
    public SignalValue readOutput(String name) {
        return switch (name) {
            case "loaded" -> new SignalValue.Real(blockEntity.loaded());
            case "tubes" -> new SignalValue.Real(blockEntity.tubes());
            case "ready" -> new SignalValue.Bool(blockEntity.ready());
            default -> new SignalValue.Real(0);
        };
    }
}
