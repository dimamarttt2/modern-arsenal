package dev.modernarsenal.compat.tracks;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.offroad.OffroadCompat;
import dev.modernarsenal.compat.offroad.WheelTuning;
import dev.modernarsenal.synaxis.PlantPorts;
import dev.qwxon.tracks.index.TracksBlockEntityTypes;
import dev.qwxon.tracks.mixin_interface.WheelMountOffsetAccess;
import dev.ryanhcode.offroad.index.OffroadBlockEntityTypes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

/** Tracks+: track blocks and offroad wheel mounts get a Synaxis face with their Suspension Key values. */
public final class TracksCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        PlantPorts.register(TracksBlockEntityTypes.SABLE_TRACK, KineticBlockEntity.class, TracksCompat::port);
        PlantPorts.register(OffroadBlockEntityTypes.WHEEL_MOUNT, KineticBlockEntity.class, TracksCompat::port);
        PlantPorts.register(OffroadCompat.WHEEL_MOUNT_BE, KineticBlockEntity.class, TracksCompat::port);
        WheelTuning.source(be -> tuning((WheelMountOffsetAccess) be));
        if (FMLEnvironment.dist.isClient()) TracksClient.init();
        ModernArsenal.LOGGER.info("Tracks+ integration on");
    }

    private static WheelTuning tuning(WheelMountOffsetAccess w) {
        return new WheelTuning(w.tracks$getTuning("spring"), w.tracks$getTuning("damping"), w.tracks$getTuning("drive"),
                w.tracks$getTuning("grip"), w.tracks$getLerpedLateralOffset(1), w.tracks$getLerpedLongitudinalOffset(1),
                w.tracks$getLerpedHeightOffset(1));
    }

    private static TracksPort port(KineticBlockEntity be, EndpointId id, String name) {
        return TracksPort.supports(be) ? new TracksPort(be, id, name) : null;
    }
}
