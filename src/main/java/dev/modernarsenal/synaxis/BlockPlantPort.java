package dev.modernarsenal.synaxis;

import com.verr1.synaxis.foundation.cimulink.core.component.ExecutionDomain;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.body.GameThreadPlantPort;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointAddress;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * A block entity of another mod seen by the Synaxis bus as a device (plant), on the game tick.
 * Same address logic as Synaxis' own Create adapters (SpeedControllerPlantPort, 1.6.3).
 * Subclasses give the component type, schema and the port reads/writes.
 */
public abstract class BlockPlantPort<T extends BlockEntity> implements GameThreadPlantPort {

    protected final T blockEntity;
    private final EndpointId endpointId;
    private final String name;

    protected BlockPlantPort(T blockEntity, EndpointId endpointId, String name) {
        this.blockEntity = blockEntity;
        this.endpointId = endpointId;
        this.name = name;
    }

    @Override
    public EndpointId endpointId() {
        return endpointId;
    }

    @Override
    public String deviceName() {
        return name;
    }

    @Override
    public EndpointAddress address() {
        Level level = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        if (level == null) return EndpointAddress.of(Level.OVERWORLD, pos);
        return EndpointAddress.of(level, pos).withBody(SynaxisPhysics.bodyAt(level, pos));
    }

    @Override
    public boolean supportsDomain(ExecutionDomain domain) {
        return domain == ExecutionDomain.GAME_TICK;
    }

    protected static double real(SignalValue value) {
        return value instanceof SignalValue.Real r ? r.value() : 0;
    }

    protected static boolean bool(SignalValue value) {
        return value instanceof SignalValue.Bool b && b.value();
    }
}
