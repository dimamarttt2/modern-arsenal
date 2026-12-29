package dev.modernarsenal.offset;

import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.ContraptionPartsClient;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.solid.SolidParts;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;

/** Offset parts shared by the modules (optics modules, machine guns) and the adjuster that moves them. */
public final class OffsetFeature {

    /** Moves offset parts like a 3D editor gizmo; the picking and dragging happen on the client, see AdjusterClient. */
    public static final DeferredItem<Item> ADJUSTER =
            MARegistries.ITEMS.registerSimpleItem("optics_adjuster", new Item.Properties().stacksTo(1));

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(OffsetPacket.TYPE, OffsetPacket.CODEC, OffsetPacket::handle)
                .playToServer(ContraptionPartPacket.TYPE, ContraptionPartPacket.CODEC, ContraptionPartPacket::handle)
                .playToClient(ContraptionPartSyncPacket.TYPE, ContraptionPartSyncPacket.CODEC, ContraptionPartSyncPacket::handle));
        TabSection.VEHICLE.items.add(ADJUSTER);
        SolidParts.init();
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(AdjusterClient.HUD, AdjusterClient::renderHud));
            AdjusterClient.init();
            ContraptionPartsClient.init();
            dev.modernarsenal.offset.client.OffsetPick.init();
        }
    }

    private OffsetFeature() {}
}
