package dev.modernarsenal.optics.bus;

import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkWorldRuntimes;
import dev.modernarsenal.synaxis.BlockPlantPort;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Keeps a block's own port on the Synaxis bus, as Synaxis' control chair does: registered on the first server tick,
 * refreshed every tick after (the body it stands on may change), taken off when the block goes away.
 */
public final class PortRegistration {

    private final EndpointId endpoint = EndpointId.random();
    private boolean registered;

    public EndpointId endpoint() {
        return endpoint;
    }

    public void tick(ServerLevel level, BlockPlantPort<?> port) {
        port.sync();
        var runtime = CimulinkWorldRuntimes.forLevel(level);
        if (registered) {
            runtime.refreshPlantPort(port);
        } else {
            runtime.registerPlantPort(port);
            registered = true;
        }
    }

    public void remove(Level level) {
        if (registered && level instanceof ServerLevel server) {
            CimulinkWorldRuntimes.forLevel(server).unregisterPlantPort(endpoint);
        }
        registered = false;
    }
}
