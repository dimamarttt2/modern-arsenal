package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.navy.client.Monitors;
import dev.modernarsenal.weapons.navy.client.RadarScreen;
import dev.modernarsenal.weapons.navy.client.SonarScreen;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.stream.Stream;

/** What ships find each other with. */
public final class Navy {

    public static final DeferredBlock<SonarBlock> SONAR = MARegistries.BLOCKS.registerBlock("sonar", SonarBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<BlockItem> SONAR_ITEM = MARegistries.ITEMS.registerSimpleBlockItem("sonar", SONAR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SonarBlockEntity>> SONAR_BE =
            MARegistries.BLOCK_ENTITIES.register("sonar",
                    () -> BlockEntityType.Builder.of(SonarBlockEntity::new, SONAR.get()).build(null));

    public static final DeferredBlock<RadarBlock> RADAR_SEARCH = radar("radar_search", RadarBlock.Mode.SEARCH);
    public static final DeferredBlock<RadarBlock> RADAR_TRACK = radar("radar_track", RadarBlock.Mode.TRACK);
    public static final DeferredBlock<RadarBlock> RADAR_WARNER = radar("radar_warner", RadarBlock.Mode.WARNER);
    public static final List<DeferredItem<BlockItem>> RADAR_ITEMS = Stream.of(RADAR_SEARCH, RADAR_TRACK, RADAR_WARNER)
            .map(MARegistries.ITEMS::registerSimpleBlockItem).toList();
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadarBlockEntity>> RADAR_BE =
            MARegistries.BLOCK_ENTITIES.register("radar",
                    () -> BlockEntityType.Builder.of(RadarBlockEntity::new, RADAR_SEARCH.get(), RADAR_TRACK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WarnerBlockEntity>> WARNER_BE =
            MARegistries.BLOCK_ENTITIES.register("radar_warner",
                    () -> BlockEntityType.Builder.of(WarnerBlockEntity::new, RADAR_WARNER.get()).build(null));

    public static final DeferredBlock<MonitorBlock> MONITOR = MARegistries.BLOCKS.registerBlock("monitor", MonitorBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().lightLevel(state -> 4));
    public static final DeferredItem<MonitorItem> MONITOR_ITEM = MARegistries.ITEMS.register("monitor", () -> new MonitorItem(MONITOR.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MonitorBlockEntity>> MONITOR_BE =
            MARegistries.BLOCK_ENTITIES.register("monitor",
                    () -> BlockEntityType.Builder.of(MonitorBlockEntity::new, MONITOR.get()).build(null));

    private static DeferredBlock<RadarBlock> radar(String name, RadarBlock.Mode mode) {
        return MARegistries.BLOCKS.registerBlock(name, p -> new RadarBlock(mode, p),
                BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
    }

    public static void init(IEventBus modBus) {
        TabSection.NAVY.items.add(SONAR_ITEM);
        TabSection.NAVY.items.addAll(RADAR_ITEMS);
        TabSection.NAVY.items.add(MONITOR_ITEM);
        modBus.addListener((RegisterCapabilitiesEvent e) -> {
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, RADAR_BE.get(), (radar, side) -> radar.store);
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SONAR_BE.get(), (sonar, side) -> sonar.store);
        });
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(SonarView.TYPE, SonarView.CODEC, (view, context) -> SonarScreen.show(view))
                .playToServer(SonarAsk.TYPE, SonarAsk.CODEC, SonarAsk::handle)
                .playToClient(RadarView.TYPE, RadarView.CODEC, (view, context) -> RadarScreen.show(view))
                .playToServer(RadarAsk.TYPE, RadarAsk.CODEC, RadarAsk::handle)
                .playToClient(MonitorView.TYPE, MonitorView.CODEC, (view, context) -> Monitors.show(view))
                .playToServer(MonitorAsk.TYPE, MonitorAsk.CODEC, MonitorAsk::handle));
    }

    private Navy() {}
}
