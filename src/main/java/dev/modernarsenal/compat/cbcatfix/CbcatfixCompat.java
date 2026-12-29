package dev.modernarsenal.compat.cbcatfix;

import com.cbcatfix.rocket.RocketPayloadAccess;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.cbc.CbcShots;
import net.neoforged.bus.api.IEventBus;

/**
 * CBC AT rockets as cbcatfix flies them: for their powered ticks they keep the heading they left with and speed up
 * to their cruise, then fall as a plain CBC shell. The fire control's copy of a rocket gets its burn left and its
 * heading set before each step, as the rocket's own tick would.
 */
public final class CbcatfixCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        CbcShots.registerFlightState(probe -> {
            if (!(probe instanceof RocketPayloadAccess rocket)) return null;
            int burn = rocket.cbcatfix$getPoweredFlightTicks();
            return (tick, launch) -> {
                rocket.cbcatfix$setPoweredFlightTicks(Math.max(0, burn - tick));
                if (launch.lengthSqr() > 1e-8) probe.setOrientation(launch.normalize());
            };
        });
    }
}
