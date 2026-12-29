package dev.modernarsenal.optics;

import dev.modernarsenal.optics.block.OpticsModuleBlock;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlock;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.item.BinocularsItem;
import dev.modernarsenal.optics.item.BinocularsLinks;
import dev.modernarsenal.optics.item.OpticsConnectorItem;
import dev.modernarsenal.optics.laser.LaserReceiverBlock;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
import dev.modernarsenal.registry.MARegistries;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

public final class OpticsRegistries {

    private static final BlockBehaviour.Properties METAL = BlockBehaviour.Properties.of()
            .strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion();

    public static final DeferredBlock<SightBlock> SIGHT =
            MARegistries.BLOCKS.registerBlock("sight", SightBlock::new, METAL);
    public static final DeferredBlock<OpticsModuleBlock> OPTICS_MODULE =
            MARegistries.BLOCKS.registerBlock("optics_module", OpticsModuleBlock::new, METAL);
    /** The thermal imager: an optics module that only sees heat. */
    public static final DeferredBlock<OpticsModuleBlock> THERMAL_MODULE =
            MARegistries.BLOCKS.registerBlock("thermal_module", OpticsModuleBlock::new, METAL);
    /** An optics module with both channels, day and thermal, switched in the sight. */
    public static final DeferredBlock<OpticsModuleBlock> DUAL_MODULE =
            MARegistries.BLOCKS.registerBlock("dual_module", OpticsModuleBlock::new, METAL);
    /** The optics module with its own head, turning all round and up and down without bearings. */
    public static final DeferredBlock<OpticsModuleBlock> COMMANDER_OPTICS =
            MARegistries.BLOCKS.registerBlock("commander_optics", OpticsModuleBlock::new, METAL);
    /** The commander's optics with only a thermal channel. */
    public static final DeferredBlock<OpticsModuleBlock> COMMANDER_THERMAL =
            MARegistries.BLOCKS.registerBlock("commander_thermal", OpticsModuleBlock::new, METAL);
    /** The commander's optics with both channels, day and thermal. */
    public static final DeferredBlock<OpticsModuleBlock> COMMANDER_DUAL =
            MARegistries.BLOCKS.registerBlock("commander_dual", OpticsModuleBlock::new, METAL);

    /** Notices lasers falling on the vehicle and tells the channel it is linked to. */
    public static final DeferredBlock<LaserReceiverBlock> LASER_RECEIVER =
            MARegistries.BLOCKS.registerBlock("laser_receiver", LaserReceiverBlock::new, METAL);

    public static final DeferredItem<BlockItem> LASER_RECEIVER_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("laser_receiver", LASER_RECEIVER);
    public static final DeferredItem<BlockItem> SIGHT_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("sight", SIGHT);
    public static final DeferredItem<BlockItem> OPTICS_MODULE_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("optics_module", OPTICS_MODULE);
    public static final DeferredItem<BlockItem> THERMAL_MODULE_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("thermal_module", THERMAL_MODULE);
    public static final DeferredItem<BlockItem> DUAL_MODULE_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("dual_module", DUAL_MODULE);
    public static final DeferredItem<BlockItem> COMMANDER_THERMAL_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("commander_thermal", COMMANDER_THERMAL);
    public static final DeferredItem<BlockItem> COMMANDER_DUAL_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("commander_dual", COMMANDER_DUAL);
    public static final DeferredItem<BlockItem> COMMANDER_OPTICS_ITEM =
            MARegistries.ITEMS.registerSimpleBlockItem("commander_optics", COMMANDER_OPTICS);
    public static final DeferredItem<OpticsConnectorItem> OPTICS_CONNECTOR =
            MARegistries.ITEMS.registerItem("optics_connector", OpticsConnectorItem::new,
                    new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> OPTICAL_LENS = MARegistries.ITEMS.registerSimpleItem("optical_lens");
    public static final DeferredItem<Item> THERMAL_MATRIX = MARegistries.ITEMS.registerSimpleItem("thermal_matrix");
    public static final DeferredItem<Item> INCOMPLETE_THERMAL_MATRIX = MARegistries.ITEMS.registerSimpleItem("incomplete_thermal_matrix");
    public static final DeferredItem<BinocularsItem> BINOCULARS =
            MARegistries.ITEMS.registerItem("binoculars", BinocularsItem::new, new Item.Properties().stacksTo(1));
    /** Everything binoculars are linked to. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BinocularsLinks>> BINOCULARS_LINKS =
            MARegistries.DATA_COMPONENTS.registerComponentType("binoculars_links",
                    b -> b.persistent(BinocularsLinks.CODEC).networkSynchronized(BinocularsLinks.STREAM_CODEC));
    /** Before several links: the one optics channel; moved into {@link #BINOCULARS_LINKS} when held. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GlobalPos>> BINOCULARS_LINK =
            MARegistries.DATA_COMPONENTS.registerComponentType("binoculars_link",
                    b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SightBlockEntity>> SIGHT_BE =
            MARegistries.BLOCK_ENTITIES.register("sight", () ->
                    BlockEntityType.Builder.of(SightBlockEntity::new, SIGHT.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OpticsModuleBlockEntity>> OPTICS_MODULE_BE =
            MARegistries.BLOCK_ENTITIES.register("optics_module", () ->
                    BlockEntityType.Builder.of(OpticsModuleBlockEntity::new, OPTICS_MODULE.get(), THERMAL_MODULE.get(),
                            DUAL_MODULE.get(), COMMANDER_OPTICS.get(), COMMANDER_THERMAL.get(), COMMANDER_DUAL.get())
                            .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LaserReceiverBlockEntity>> LASER_RECEIVER_BE =
            MARegistries.BLOCK_ENTITIES.register("laser_receiver", () ->
                    BlockEntityType.Builder.of(LaserReceiverBlockEntity::new, LASER_RECEIVER.get()).build(null));

    /** Touching this class from the module's init is what registers everything above. */
    public static void init() {}

    private OpticsRegistries() {}
}
