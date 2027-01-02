package dev.modernarsenal.optics;

import dev.modernarsenal.weapons.atgm.launcher.AtgmLaunchers;
import java.util.UUID;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import dev.modernarsenal.optics.fcs.Guidance;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.core.module.MAModule;
import dev.modernarsenal.optics.binoculars.BinocularsEditPacket;
import dev.modernarsenal.optics.binoculars.BinocularsHud;
import dev.modernarsenal.optics.binoculars.BinocularsHudPacket;
import dev.modernarsenal.optics.binoculars.BinocularsWeaponsPacket;
import dev.modernarsenal.optics.binoculars.BinocularsLua;
import dev.modernarsenal.optics.binoculars.BinocularsMenuPacket;
import dev.modernarsenal.optics.binoculars.BinocularsRangePacket;
import dev.modernarsenal.optics.client.BinocularsClient;
import dev.modernarsenal.optics.client.BinocularsHudClient;
import dev.modernarsenal.optics.client.BinocularsRangeClient;
import dev.modernarsenal.optics.fcs.Fcs;
import dev.modernarsenal.optics.client.BinocularsScreen;
import dev.modernarsenal.optics.client.OpticsClient;
import dev.modernarsenal.ponder.PonderScenes;
import net.createmod.ponder.foundation.PonderIndex;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.optics.net.ConnectorScrollPacket;
import dev.modernarsenal.optics.net.ChairViewPacket;
import dev.modernarsenal.optics.net.WeaponPacket;
import dev.modernarsenal.optics.client.ManagerScreen;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.optics.net.ManagerEditPacket;
import dev.modernarsenal.optics.net.ManagerPacket;
import dev.modernarsenal.optics.net.SystemPacket;
import dev.modernarsenal.optics.loader.LoaderOrder;
import dev.modernarsenal.optics.loader.LoaderPort;
import dev.modernarsenal.optics.loader.RoundStats;
import dev.modernarsenal.synaxis.PlantPorts;
import dev.modernarsenal.weapons.MagazineItem;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import dev.modernarsenal.optics.net.DesignatePacket;
import dev.modernarsenal.optics.net.GazePacket;
import dev.modernarsenal.optics.net.RangePacket;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class OpticsModule implements MAModule {

    @Override
    public String id() {
        return "optics";
    }

    @Override
    public void init(IEventBus modBus) {
        OpticsRegistries.init();
        modBus.addListener((FMLCommonSetupEvent e) -> SubstepStabilizer.register());
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(GazePacket.TYPE, GazePacket.CODEC, GazePacket::handle)
                .playToServer(ConnectorScrollPacket.TYPE, ConnectorScrollPacket.CODEC, ConnectorScrollPacket::handle)
                .playToServer(RangePacket.TYPE, RangePacket.CODEC, RangePacket::handle)
                .playToServer(DesignatePacket.TYPE, DesignatePacket.CODEC, DesignatePacket::handle)
                .playToServer(ChairViewPacket.TYPE, ChairViewPacket.CODEC, ChairViewPacket::handle)
                .playToServer(WeaponPacket.TYPE, WeaponPacket.CODEC, WeaponPacket::handle)
                .playToServer(SystemPacket.TYPE, SystemPacket.CODEC, SystemPacket::handle)
                .playToServer(LoaderPacket.TYPE, LoaderPacket.CODEC, LoaderPacket::handle)
                .playToServer(ManagerEditPacket.TYPE, ManagerEditPacket.CODEC, ManagerEditPacket::handle)
                .playToClient(ManagerPacket.TYPE, ManagerPacket.CODEC, (p, ctx) -> ManagerScreen.show(p))
                .playToServer(BinocularsEditPacket.TYPE, BinocularsEditPacket.CODEC, BinocularsEditPacket::handle)
                .playToClient(BinocularsMenuPacket.TYPE, BinocularsMenuPacket.CODEC, (p, ctx) -> BinocularsScreen.show(p))
                .playToClient(BinocularsHudPacket.TYPE, BinocularsHudPacket.CODEC, (p, ctx) -> BinocularsHudClient.accept(p))
                .playToClient(BinocularsWeaponsPacket.TYPE, BinocularsWeaponsPacket.CODEC, (p, ctx) -> BinocularsClient.accept(p, ctx.player().registryAccess()))
                .playToClient(BinocularsRangePacket.TYPE, BinocularsRangePacket.CODEC, (p, ctx) -> BinocularsRangeClient.accept(p)));
        NeoForge.EVENT_BUS.addListener(BinocularsHud::tick);
        NeoForge.EVENT_BUS.addListener(BinocularsHud::onLogout);
        NeoForge.EVENT_BUS.addListener(TurretDrive::onServerTick);
        AtgmLaunchers.init(modBus);
        RoundStats.init();
        LoaderOrder.registerSupply(stack -> stack.getItem() instanceof MagazineItem);
        PlantPorts.register(AllBlockEntityTypes.MECHANICAL_ARM, ArmBlockEntity.class, LoaderPort::new);
        Atgm.guide(new Atgm.Guide() {
            @Override
            public Optional<Atgm.Target> target(ServerLevel level, UUID missile) {
                return Guidance.target(level, missile).map(a -> new Atgm.Target(a.point(), a.velocity(), a.locked(), a.mark()));
            }

            @Override
            public void launch(ServerLevel level, UUID missile, BlockPos channel) {
                if (channel != null) Guidance.bind(level, missile, channel);
            }
        });
        BinocularsLua.register();
        Fcs.init();
        TabSection.OPTICS.items.add(OpticsRegistries.SIGHT_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.OPTICS_MODULE_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.THERMAL_MODULE_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.DUAL_MODULE_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.COMMANDER_OPTICS_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.COMMANDER_THERMAL_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.COMMANDER_DUAL_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.LASER_RECEIVER_ITEM);
        TabSection.OPTICS.items.add(OpticsRegistries.OPTICS_CONNECTOR);
        TabSection.OPTICS.items.add(OpticsRegistries.BINOCULARS);
        TabSection.OPTICS.items.add(OpticsRegistries.OPTICAL_LENS);
        TabSection.OPTICS.items.add(OpticsRegistries.THERMAL_MATRIX);
    }

    @Override
    public void initClient(IEventBus modBus) {
        OpticsClient.init(modBus);
        PonderIndex.addPlugin(new PonderScenes());
    }
}
