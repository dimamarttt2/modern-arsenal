package dev.modernarsenal.weapons;

import dev.modernarsenal.core.module.MAModule;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.client.WeaponsClient;
import dev.modernarsenal.weapons.net.BeltPacket;
import dev.modernarsenal.weapons.net.GunnerPacket;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/** Machine guns on turrets: one block per kind of mount, real guns as its variants; belt boxes as magazines. */
public final class WeaponsModule implements MAModule {

    @Override
    public String id() {
        return "weapons";
    }

    @Override
    public void init(IEventBus modBus) {
        WeaponsRegistries.init();
        CoaxFire.init();
        CoaxMount.init();
        MachineGunShots.init();
        WeaponsRegistries.ARM_POINTS.register(modBus);
        WeaponsRegistries.SOUNDS.register(modBus);
        modBus.addListener((DataPackRegistryEvent.NewRegistry e) ->
                e.dataPackRegistry(MachineGunProfile.KEY, MachineGunProfile.CODEC, MachineGunProfile.CODEC));
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                WeaponsRegistries.MACHINE_GUN_BE.get(), (gun, side) -> gun.gun().items()));
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                WeaponsRegistries.WEAPON_STATION_BE.get(), (station, side) -> station.gun().items()));
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(GunnerPacket.TYPE, GunnerPacket.CODEC, GunnerPacket::handle)
                .playToServer(BeltPacket.TYPE, BeltPacket.CODEC, BeltPacket::handle));
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.PKT_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.COAX_12_7_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.PIVOT_7_62_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.KORD_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.RAIL_MG_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.STATION_MG_ITEM);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.BELT_7_62);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.BELT_12_7);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.CREATIVE_BELT);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.CARTRIDGES_7_62);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.CARTRIDGES_12_7);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.GUN_BARREL);
        TabSection.MACHINE_GUNS.items.add(WeaponsRegistries.GUN_RECEIVER);
    }

    @Override
    public void initClient(IEventBus modBus) {
        WeaponsClient.init(modBus);
    }
}
