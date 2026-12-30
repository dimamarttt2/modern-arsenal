package dev.modernarsenal.compat.bnt;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.synaxis.PlantPorts;
import dev.qwxon.bitsntracks.content.suspension.BntSuspensionControllerBlockEntity;
import dev.qwxon.bitsntracks.index.BitsNTracksBlockEntityTypes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/**
 * Bits'n'Tracks CE: a Plant Proxy on any wheel of a track drives that track's hydropneumatic suspension, one on
 * a Suspension Controller drives the whole vehicle's.
 */
public final class BntCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        PlantPorts.register(AllBlockEntityTypes.BRACKETED_KINETIC, KineticBlockEntity.class, TrackPort::new);
        PlantPorts.register(BitsNTracksBlockEntityTypes.SIMPLE_KINETIC, KineticBlockEntity.class, TrackPort::new);
        if (hasSuspensionController()) Controller.register();
        ModernArsenal.LOGGER.info("Bits'n'Tracks integration on");
    }

    private static boolean hasSuspensionController() {
        return ModList.get().getModContainerById("bits_n_tracks").orElseThrow().getModInfo().getVersion()
                .compareTo(new DefaultArtifactVersion("3.2.0")) >= 0;
    }

    /** Apart, as its classes are missing before 3.2.0. */
    private static final class Controller {
        static void register() {
            PlantPorts.register(BitsNTracksBlockEntityTypes.SUSPENSION_CONTROLLER,
                    BntSuspensionControllerBlockEntity.class, SuspensionControllerPort::new);
        }
    }
}
