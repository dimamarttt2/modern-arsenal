package dev.modernarsenal.ponder;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.compat.Integrations;
import dev.modernarsenal.synaxis.cable.Cables;
import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLaunchers;
import dev.modernarsenal.weapons.navy.Navy;
import net.neoforged.neoforge.registries.DeferredHolder;
import java.util.stream.Stream;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.optics.OpticsRegistries;
import net.createmod.ponder.api.registration.MultiSceneBuilder;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/** The mod's scenes in Create's Ponder. Their structures come from scripts/ponder_plates.py, their texts from the language files. */
public final class PonderScenes implements PonderPlugin {

    @Override
    public String getModId() {
        return ModernArsenal.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        MultiSceneBuilder channels = helper.forComponents(OpticsRegistries.SIGHT_ITEM.getId(), OpticsRegistries.OPTICS_MODULE.getId(), OpticsRegistries.THERMAL_MODULE.getId(),
                OpticsRegistries.DUAL_MODULE.getId(), OpticsRegistries.COMMANDER_OPTICS.getId(),
                OpticsRegistries.COMMANDER_THERMAL.getId(), OpticsRegistries.COMMANDER_DUAL.getId());
        channels.addStoryBoard("optics_channel/linking", OpticsChannelScenes::linking);
        if (ModList.get().isLoaded("createbigcannons")) channels.addStoryBoard("optics_channel/aiming", OpticsChannelScenes::aiming);
        channels.addStoryBoard("optics_channel/several", OpticsChannelScenes::several);
        channels.addStoryBoard("optics_channel/wires", OpticsChannelScenes::wires);
        channels.addStoryBoard("navy/monitor", NavyScenes::monitorMap);
        helper.forComponents(OffsetFeature.ADJUSTER.getId()).addStoryBoard("optics_adjuster", ToolScenes::adjuster);
        MultiSceneBuilder connector = helper.forComponents(OpticsRegistries.OPTICS_CONNECTOR.getId())
                .addStoryBoard("optics_connector/linking", ToolScenes::linking)
                .addStoryBoard("optics_connector/modes", ToolScenes::modes)
                .addStoryBoard("navy/monitor", NavyScenes::monitor);
        helper.forComponents(OpticsRegistries.LASER_RECEIVER_ITEM.getId()).addStoryBoard("laser_receiver", GearScenes::laserReceiver);
        MultiSceneBuilder binoculars = helper.forComponents(OpticsRegistries.BINOCULARS.getId()).addStoryBoard("binoculars", GearScenes::binoculars);
        if (ModList.get().isLoaded("createbigcannons")) binoculars.addStoryBoard("binoculars_battery", WeaponScenes::battery);

        helper.forComponents(WeaponsRegistries.KORD_ITEM.getId(), WeaponsRegistries.PIVOT_7_62_ITEM.getId(), WeaponsRegistries.RAIL_MG_ITEM.getId(),
                        WeaponsRegistries.BELT_7_62.getId(), WeaponsRegistries.BELT_12_7.getId(), WeaponsRegistries.CARTRIDGES_7_62.getId(),
                        WeaponsRegistries.CARTRIDGES_12_7.getId())
                .addStoryBoard("machine_gun/pintle", WeaponScenes::machineGun);
        helper.forComponents(WeaponsRegistries.STATION_MG_ITEM.getId()).addStoryBoard("machine_gun/station", WeaponScenes::station);
        helper.forComponents(Stream.concat(Atgm.ROUNDS.stream(), AtgmLaunchers.TUBE_ITEMS.stream().filter(tube -> tube.getId().getPath().startsWith("atgm"))).map(DeferredHolder::getId).toList())
                .addStoryBoard("atgm/linking", WeaponScenes::linkTube)
                .addStoryBoard("atgm/tubes", WeaponScenes::tubes);
        helper.forComponents(ModernArsenal.id("torpedo_tube"), Atgm.STRAIGHT_TORPEDO.getId(), Atgm.ACOUSTIC_TORPEDO.getId())
                .addStoryBoard("navy/torpedo_tube", NavyScenes::torpedoTube)
                .addStoryBoard("atgm/linking", WeaponScenes::linkTube)
                .addStoryBoard("navy/torpedo_tube", NavyScenes::torpedoAssembly);
        helper.forComponents(Stream.of(Atgm.MODULAR_TORPEDO, Atgm.HEAD_STRAIGHT, Atgm.HEAD_ACOUSTIC, Atgm.FUSE_CONTACT,
                        Atgm.FUSE_MAGNETIC, Atgm.FUSE_REMOTE, Atgm.CHARGE, Atgm.FUEL, Atgm.ENGINE_GAS, Atgm.ENGINE_ELECTRIC)
                .map(DeferredHolder::getId).toList()).addStoryBoard("navy/torpedo_tube", NavyScenes::torpedoAssembly);
        helper.forComponents(Navy.SONAR_ITEM.getId()).addStoryBoard("navy/sonar", NavyScenes::sonar);
        helper.forComponents(Navy.MONITOR.getId(), Navy.SONAR_ITEM.getId(), Navy.RADAR_SEARCH.getId(), Navy.RADAR_TRACK.getId(), Navy.RADAR_WARNER.getId())
                .addStoryBoard("navy/monitor", NavyScenes::monitor);
        if (ModList.get().isLoaded("createbigcannons")) {
            connector.addStoryBoard("navy/monitor_guns", NavyScenes::monitorGuns);
            helper.forComponents(Navy.MONITOR.getId(), Navy.RADAR_TRACK.getId(), ModernArsenal.id("torpedo_tube")).addStoryBoard("navy/monitor_guns", NavyScenes::monitorGuns);
        }
        helper.forComponents(Navy.TABLET.getId(), Navy.MONITOR.getId()).addStoryBoard("navy/monitor", NavyScenes::monitorMap);
        helper.forComponents(Navy.RADAR_SEARCH.getId()).addStoryBoard("navy/radar_search", NavyScenes::searchRadar);
        helper.forComponents(Navy.RADAR_TRACK.getId()).addStoryBoard("navy/radar_track", NavyScenes::trackRadar);
        helper.forComponents(Navy.RADAR_WARNER.getId()).addStoryBoard("navy/radar_warner", NavyScenes::warner);
        if (ModList.get().isLoaded("createaddition")) {
            helper.forComponents(Navy.SONAR_ITEM.getId(), Navy.RADAR_SEARCH.getId(), Navy.RADAR_TRACK.getId()).addStoryBoard("navy/power", NavyScenes::power);
        }
        helper.forComponents(Stream.concat(Stream.of(ArmorRegistries.ERA_NODE_ITEM), ArmorRegistries.CELLS.stream()).map(DeferredHolder::getId).toList())
                .addStoryBoard("era", ArmorScenes::placing)
                .addStoryBoard("era", ArmorScenes::hits);
        if (ModList.get().isLoaded("createbigcannons")) {
            helper.forComponents(WeaponsRegistries.PKT_ITEM.getId(), WeaponsRegistries.COAX_12_7_ITEM.getId())
                    .addStoryBoard("machine_gun/coaxial", WeaponScenes::coaxial);
            helper.forComponents(ModernArsenal.id("atgm_9m119m")).addStoryBoard("atgm/gun_launched", WeaponScenes::gunMissile);
        }
        if (Integrations.active("computercraft")) helper.forComponents(Cables.CABLE.getId()).addStoryBoard("luacuit_cable", GearScenes::cable);
        if (Integrations.active("offroad")) helper.forComponents(ModernArsenal.id("wheel_mount")).addStoryBoard("wheel_mount", GearScenes::wheel);
        if (ModList.get().isLoaded("qmodeling")) {
            connector.addStoryBoard("optics_connector/mount", MountScenes::connector);
            helper.forComponents(MountScenes.FULL).addStoryBoard("mount/full", MountScenes::full);
            helper.forComponents(MountScenes.VERTICAL).addStoryBoard("mount/vertical", MountScenes::vertical);
            MultiSceneBuilder mounts = helper.forComponents(MountScenes.FULL, MountScenes.VERTICAL)
                    .addStoryBoard("optics_connector/mount", MountScenes::connector);
            if (ModList.get().isLoaded("createbigcannons")) {
                mounts.addStoryBoard("mount/cannon", MountScenes::cannon).addStoryBoard("optics_channel/battery", MountScenes::battery);
                channels.addStoryBoard("optics_channel/battery", MountScenes::battery);
            }
        }
    }
}
