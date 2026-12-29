package dev.modernarsenal.compat.qmodeling;

import dev.modernarsenal.MAConfig;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.qmodeling.client.MountRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** qModeling: the mounts' blocks are workspaces of it. */
public final class QModelingCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        if (!MAConfig.moduleEnabled("mount")) return;
        QModelingMounts.init();
        modBus.addListener((RegisterPayloadHandlersEvent e) ->
                e.registrar("1").playToServer(MountAxisPacket.TYPE, MountAxisPacket.CODEC, MountAxisPacket::handle));
        if (FMLEnvironment.dist.isClient()) MountRenderer.init(modBus);
    }
}
