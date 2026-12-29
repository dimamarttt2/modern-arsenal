package dev.modernarsenal.compat.computercraft.computer;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.component.ExecutionDomain;
import com.verr1.synaxis.foundation.cimulink.game.body.GameThreadPlantPort;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantCapabilities;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantPortProviders;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantRecord;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointAddress;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkGameServices;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntime;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntimes;
import com.verr1.synaxis.foundation.physics.BodyId;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3d;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A block's Synaxis face as a CC peripheral, for a cable: the ports of its own Synaxis device (an optics channel,
 * a resistor), else of the adapter a Plant Proxy would make for it (a Bits'n'Tracks or Tracks+ track, a CBC mount).
 * The type is the port kind ({@code bnt_track}, {@code tracks}, {@code optics_module}, ...).
 */
public final class SynaxisPeripheral implements IPeripheral {

    private final ServerLevel level;
    private final BlockPos pos;
    private final String type;
    private final EndpointId id = EndpointId.random();

    private SynaxisPeripheral(ServerLevel level, BlockPos pos, String type) {
        this.level = level;
        this.pos = pos.immutable();
        this.type = type;
    }

    /** The block's Synaxis face, or null if it has none. */
    public static SynaxisPeripheral at(ServerLevel level, BlockPos pos) {
        SynaxisPeripheral p = new SynaxisPeripheral(level, pos, "");
        ComponentTypeId kind = p.record().map(PlantRecord::componentType)
                .or(() -> p.adapter().map(GameThreadPlantPort::componentType)).orElse(null);
        if (kind == null) return null;
        String path = kind.path();
        return new SynaxisPeripheral(level, pos, path.substring(path.lastIndexOf('/') + 1));
    }

    @Override
    public String getType() {
        return type;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof SynaxisPeripheral o && o.level == level && o.pos.equals(pos);
    }

    /** {@code getPorts()}: {inputs = {...}, outputs = {...}}. */
    @LuaFunction(mainThread = true)
    public final Map<String, List<String>> getPorts() {
        PlantCapabilities c = record().map(PlantRecord::capabilities)
                .or(() -> adapter().map(PlantCapabilities::from)).orElse(null);
        return c == null ? Map.of() : Map.of("inputs", c.writableInputs(), "outputs", c.readableOutputs());
    }

    /** {@code read(port)}: the output's value, nil if there is no such output. */
    @LuaFunction(mainThread = true)
    public final Object read(String port) {
        Optional<PlantRecord> r = record();
        if (r.isPresent()) {
            String name = ComputerBody.port(r.get().capabilities().readableOutputs(), port);
            return name == null ? null : ComputerBody.toJava(
                    services().readPlantOutput(ExecutionDomain.GAME_TICK, r.get().endpointId(), name));
        }
        return adapter().map(a -> {
            String name = ComputerBody.port(PlantCapabilities.from(a).readableOutputs(), port);
            return name == null ? null : ComputerBody.toJava(a.readOutput(name));
        }).orElse(null);
    }

    /** {@code write(port, value)}: whether the block has that input. */
    @LuaFunction(mainThread = true)
    public final boolean write(String port, Object value) throws LuaException {
        var signal = ComputerBody.toSignal(value);
        Optional<PlantRecord> r = record();
        if (r.isPresent()) {
            String name = ComputerBody.port(r.get().capabilities().writableInputs(), port);
            if (name == null) return false;
            CimulinkWorldRuntime runtime = runtime();
            runtime.gameServices().writePlantInput(ExecutionDomain.GAME_TICK, r.get().endpointId(), name, signal,
                    runtime.tick());
            return true;
        }
        Optional<GameThreadPlantPort> a = adapter();
        String name = a.map(p -> ComputerBody.port(PlantCapabilities.from(p).writableInputs(), port)).orElse(null);
        if (name == null) return false;
        a.get().applyInput(name, signal);
        return true;
    }

    private Optional<PlantRecord> record() {
        Optional<BodyId> body = SynaxisPhysics.bodyAt(level, pos);
        CimulinkGameServices services = services();
        CimulinkExecutionOwner owner = new CimulinkExecutionOwner(id, EndpointAddress.of(level, pos).withBody(body),
                body.orElse(null), new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                body.flatMap(services::bodyPhysics).orElse(null));
        return services.queryOwnerBodyPlantPorts(owner).stream()
                .filter(r -> r.loaded() && r.address().pos().equals(pos)).findFirst();
    }

    private Optional<GameThreadPlantPort> adapter() {
        BlockEntity be = level.getBlockEntity(pos);
        return be == null ? Optional.empty() : PlantPortProviders.tryCreate(be, id, "")
                .filter(GameThreadPlantPort.class::isInstance).map(GameThreadPlantPort.class::cast);
    }

    private CimulinkGameServices services() {
        return runtime().gameServices();
    }

    private CimulinkWorldRuntime runtime() {
        return CimulinkWorldRuntimes.forLevel(level).runtime();
    }
}
