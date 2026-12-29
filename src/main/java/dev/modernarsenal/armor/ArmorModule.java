package dev.modernarsenal.armor;

import dev.modernarsenal.armor.client.ArmorClient;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.armor.era.EraShots;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.armor.net.EraCopiedPacket;
import dev.modernarsenal.armor.net.EraEditPacket;
import dev.modernarsenal.armor.net.EraTouchPacket;
import dev.modernarsenal.core.module.MAModule;
import dev.modernarsenal.registry.TabSection;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/** Armour that tells rounds apart; first of all reactive armour placed freely on a body (docs/ERA.md). */
public final class ArmorModule implements MAModule {

    @Override
    public String id() {
        return "armor";
    }

    @Override
    public void init(IEventBus modBus) {
        ArmorRegistries.init();
        modBus.addListener((DataPackRegistryEvent.NewRegistry e) ->
                e.dataPackRegistry(EraPreset.KEY, EraPreset.CODEC, EraPreset.CODEC));
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_NODE_ITEM);
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_CELL_PLATES);
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_CELL_HEAVY);
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_CELL_DUAL);
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_CELL_CUTTER);
        TabSection.ARMOR.items.add(ArmorRegistries.ERA_CELL_VOLLEY);
        TabSection.ARMOR.items.add(ArmorRegistries.EXPLOSIVE_MIX);
        TabSection.ARMOR.items.add(ArmorRegistries.EXPLOSIVE_SHEET);
        TabSection.ARMOR.items.add(ArmorRegistries.ARMOR_PLATE);
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(EraEditPacket.TYPE, EraEditPacket.CODEC, EraEditPacket::handle)
                .playToServer(EraTouchPacket.TYPE, EraTouchPacket.CODEC, EraTouchPacket::handle)
                .playToServer(EraCopiedPacket.TYPE, EraCopiedPacket.CODEC, EraCopiedPacket::handle));
        EraShots.init();
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate e) -> {
            if (!e.getLevel().isClientSide) EraHits.blast(e.getLevel(), e.getExplosion());
        });
    }

    @Override
    public void initClient(IEventBus modBus) {
        ArmorClient.init(modBus);
    }
}
