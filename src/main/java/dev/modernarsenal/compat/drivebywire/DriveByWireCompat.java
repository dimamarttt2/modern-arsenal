package dev.modernarsenal.compat.drivebywire;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.offroad.BrakeSignal;
import edn.stratodonut.drivebywire.compat.WireRedstoneCompat;
import net.neoforged.bus.api.IEventBus;

/** Drive-by-Wire: its wires brake our wheel as they brake offroad's. */
public final class DriveByWireCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        BrakeSignal.add(WireRedstoneCompat::getSignalIncludingReverseWire);
        ModernArsenal.LOGGER.info("Drive-by-Wire integration on");
    }
}
