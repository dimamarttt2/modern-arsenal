package dev.modernarsenal.compat.computercraft.computer;

import com.verr1.synaxis.foundation.cimulink.core.component.ExecutionDomain;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantRecord;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointAddress;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.cimulink.game.lua.LuacuitPhysSnapshot;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkGameServices;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntime;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntimes;
import com.verr1.synaxis.foundation.physics.BodyId;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.LuaException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a Luacuit's {@code bus} and {@code phys} see, for a CC computer: the Synaxis devices of the bodies joined to its
 * own, and that body. Runs on the server thread, in the game-tick domain, like a Luacuit stepping by ticks.
 */
final class ComputerBody {

    private final IComputerSystem computer;
    private final EndpointId id = EndpointId.random();

    ComputerBody(IComputerSystem computer) {
        this.computer = computer;
    }

    Object read(String device, String port, Object fallback) {
        CimulinkGameServices services = runtime().gameServices();
        for (PlantRecord r : devices(services, device)) {
            String name = port(r.capabilities().readableOutputs(), port);
            if (name == null) continue;
            Object value = toJava(services.readPlantOutput(ExecutionDomain.GAME_TICK, r.endpointId(), name));
            if (value != null) return value;
        }
        return fallback;
    }

    /** Writes to every device of that name, as a Luacuit does; the number written. */
    int write(String device, String port, Object value) throws LuaException {
        SignalValue signal = toSignal(value);
        CimulinkWorldRuntime runtime = runtime();
        CimulinkGameServices services = runtime.gameServices();
        int written = 0;
        for (PlantRecord r : devices(services, device)) {
            String name = port(r.capabilities().writableInputs(), port);
            if (name == null) continue;
            services.writePlantInput(ExecutionDomain.GAME_TICK, r.endpointId(), name, signal, runtime.tick());
            written++;
        }
        return written;
    }

    LuacuitPhysSnapshot phys() {
        CimulinkGameServices services = runtime().gameServices();
        return body().flatMap(services::bodyPhysics)
                .map(p -> new LuacuitPhysSnapshot(anchor(), p))
                .orElse(LuacuitPhysSnapshot.EMPTY);
    }

    private CimulinkWorldRuntime runtime() {
        return CimulinkWorldRuntimes.forLevel(computer.getLevel()).runtime();
    }

    private Optional<BodyId> body() {
        return SynaxisPhysics.bodyAt(computer.getLevel(), computer.getPosition());
    }

    private Vector3dc anchor() {
        BlockPos pos = computer.getPosition();
        return new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    private List<PlantRecord> devices(CimulinkGameServices services, String device) {
        ServerLevel level = computer.getLevel();
        Optional<BodyId> body = body();
        CimulinkExecutionOwner owner = new CimulinkExecutionOwner(id,
                EndpointAddress.of(level, computer.getPosition()).withBody(body), body.orElse(null), anchor(),
                body.flatMap(services::bodyPhysics).orElse(null));
        return services.queryOwnerClusterPlantPorts(owner, device).stream()
                .filter(r -> r.loaded() && r.capabilities().supportsGameTick()).toList();
    }

    static String port(List<String> ports, String wanted) {
        String key = wanted.trim();
        for (String p : ports) if (p.equalsIgnoreCase(key)) return p;
        return null;
    }

    static Map<String, Double> vector(Vector3dc v) {
        return Map.of("x", v.x(), "y", v.y(), "z", v.z());
    }

    static Map<String, Double> quaternion(Quaterniondc q) {
        return Map.of("x", q.x(), "y", q.y(), "z", q.z(), "w", q.w());
    }

    static Object toJava(SignalValue value) {
        return switch (value) {
            case null -> null;
            case SignalValue.Real r -> r.value();
            case SignalValue.Bool b -> b.value();
            case SignalValue.Vec3 v -> Map.of("x", v.x(), "y", v.y(), "z", v.z());
            case SignalValue.Quaternion q -> Map.of("x", q.x(), "y", q.y(), "z", q.z(), "w", q.w());
            default -> value.toString();
        };
    }

    static SignalValue toSignal(Object value) throws LuaException {
        if (value instanceof Number n) return new SignalValue.Real(n.doubleValue());
        if (value instanceof Boolean b) return new SignalValue.Bool(b);
        if (value instanceof Map<?, ?> m && m.get("x") instanceof Number x && m.get("y") instanceof Number y
                && m.get("z") instanceof Number z) {
            return m.get("w") instanceof Number w
                    ? new SignalValue.Quaternion(x.doubleValue(), y.doubleValue(), z.doubleValue(), w.doubleValue())
                    : new SignalValue.Vec3(x.doubleValue(), y.doubleValue(), z.doubleValue());
        }
        throw new LuaException("bus values are numbers, booleans, {x, y, z} or {x, y, z, w}");
    }
}
