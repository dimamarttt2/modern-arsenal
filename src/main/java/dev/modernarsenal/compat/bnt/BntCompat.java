package dev.modernarsenal.compat.bnt;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.synaxis.PlantPorts;
import dev.qwxon.bitsntracks.index.BitsNTracksBlockEntityTypes;
import net.neoforged.bus.api.IEventBus;

/** Bits'n'Tracks CE: a Plant Proxy on any wheel of a track drives that track's hydropneumatic suspension. */
public final class BntCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        PlantPorts.register(AllBlockEntityTypes.BRACKETED_KINETIC, KineticBlockEntity.class, TrackPort::new);
        PlantPorts.register(BitsNTracksBlockEntityTypes.SIMPLE_KINETIC, KineticBlockEntity.class, TrackPort::new);
        ModernArsenal.LOGGER.info("Bits'n'Tracks integration on");
    }
}
