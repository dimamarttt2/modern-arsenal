package dev.modernarsenal.weapons.atgm.launcher;

import dev.modernarsenal.optics.loader.Fits;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.atgm.Atgm;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** Single ATGM tubes: blocks, items, block entity; hoppers and arms load them. */
public final class AtgmLaunchers {

    public static final List<DeferredBlock<AtgmTubeBlock>> TUBES = List.of(
            tube("kornet", 0, 4, -8, 24), tube("konkurs", 1, 4, -9, 25), tube("tow2a", 2, 6, -11, 27),
            tube("ataka", 3, 4, -17, 35),
            tube("spike", 5, 6, -10, 24),
            tube("spike_er", 6, 7, -14, 32),
            tube("torpedo_tube", "torpedo", Atgm.STRAIGHT_TORPEDO, 10, -28, 44));
    public static final List<DeferredItem<BlockItem>> TUBE_ITEMS =
            TUBES.stream().map(MARegistries.ITEMS::registerSimpleBlockItem).toList();
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AtgmLauncherBlockEntity>> LAUNCHER_BE =
            MARegistries.BLOCK_ENTITIES.register("atgm_launcher",
                    () -> BlockEntityType.Builder.of(AtgmLauncherBlockEntity::new,
                            TUBES.stream().map(DeferredBlock::get).toArray(Block[]::new))
                            .build(null));

    private AtgmLaunchers() {}

    private static DeferredBlock<AtgmTubeBlock> tube(String kind, int round, int width, int z0, int z1) {
        return tube("atgm_tube_" + kind, kind, Atgm.ROUNDS.get(round), width, z0, z1);
    }

    private static DeferredBlock<AtgmTubeBlock> tube(String id, String kind, DeferredItem<?> round, int width, int z0, int z1) {
        return MARegistries.BLOCKS.registerBlock(id, p -> new AtgmTubeBlock(p, kind, round, width, z0, z1),
                BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
    }

    public static void init(IEventBus modBus) {
        Fits.register((level, pos, stack) -> level.getBlockEntity(pos) instanceof AtgmLauncherBlockEntity launcher ? launcher.accepts(stack) : null);
        TUBE_ITEMS.forEach(tube -> (tube.getId().getPath().startsWith("atgm") ? TabSection.ATGM : TabSection.NAVY).items.add(tube));
        modBus.addListener((RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, LAUNCHER_BE.get(), (be, side) -> be.items));
    }
}
