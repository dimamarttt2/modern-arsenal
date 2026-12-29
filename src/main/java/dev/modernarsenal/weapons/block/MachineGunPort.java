package dev.modernarsenal.weapons.block;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import dev.modernarsenal.synaxis.BlockPlantPort;

final class MachineGunPort extends BlockPlantPort<MachineGunBlockEntity> {

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/machine_gun");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(GunBus.inputs(), GunBus.outputs());

    MachineGunPort(MachineGunBlockEntity gun, EndpointId endpoint) {
        super(gun, endpoint, "");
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
        GunBus.apply(blockEntity.gun(), memory(GunBus.Memory::new), name, value);
    }

    @Override
    public SignalValue readOutput(String name) {
        SignalValue value = GunBus.read(blockEntity.gun(), name);
        return value != null ? value : new SignalValue.Real(0);
    }
}
