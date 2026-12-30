package dev.modernarsenal.armor;

import com.mojang.serialization.Codec;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraCellItem;
import dev.modernarsenal.armor.era.EraColliderBlock;
import dev.modernarsenal.armor.era.EraColliderBlockEntity;
import dev.modernarsenal.armor.era.EraElementItem;
import dev.modernarsenal.armor.era.EraNodeBlock;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraStandItem;
import dev.modernarsenal.armor.era.EraStock;
import dev.modernarsenal.registry.MARegistries;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ArmorRegistries {

    public static final DeferredBlock<EraNodeBlock> ERA_NODE = MARegistries.BLOCKS.registerBlock("era_node", EraNodeBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 0).sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<BlockItem> ERA_NODE_ITEM = MARegistries.ITEMS.registerSimpleBlockItem(ERA_NODE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EraNodeBlockEntity>> ERA_NODE_BE =
            MARegistries.BLOCK_ENTITIES.register("era_node",
                    () -> BlockEntityType.Builder.of(EraNodeBlockEntity::new, ERA_NODE.get()).build(null));

    public static final DeferredBlock<EraColliderBlock> ERA_COLLIDER = MARegistries.BLOCKS.registerBlock("era_collider",
            EraColliderBlock::new, BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F).sound(SoundType.METAL)
                    .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EraColliderBlockEntity>> ERA_COLLIDER_BE =
            MARegistries.BLOCK_ENTITIES.register("era_collider",
                    () -> BlockEntityType.Builder.of(EraColliderBlockEntity::new, ERA_COLLIDER.get()).build(null));

    /** The ERA preset an element item carries. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> ERA_PRESET =
            MARegistries.DATA_COMPONENTS.registerComponentType("era_preset",
                    b -> b.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));
    /** No longer written: the tilt and turn parts were once set by hand at, read so that such stacks still load. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ERA_TILT =
            MARegistries.DATA_COMPONENTS.registerComponentType("era_tilt",
                    b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ERA_TURN =
            MARegistries.DATA_COMPONENTS.registerComponentType("era_turn",
                    b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** What is left of a player's opened elements, by preset ({@link EraStock}); only the player is told. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Map<ResourceLocation, Integer>>> ERA_LEFT =
            MARegistries.ATTACHMENTS.register("era_left", () -> AttachmentType.<Map<ResourceLocation, Integer>>builder(() -> Map.of())
                    .serialize(Codec.unboundedMap(ResourceLocation.CODEC, Codec.intRange(1, EraStock.UNIT - 1)))
                    .copyOnDeath()
                    .sync((holder, to) -> holder == to,
                            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT))
                    .build());

    public static final DeferredItem<EraElementItem> ERA_ELEMENT = MARegistries.ITEMS.registerItem("era_element",
            EraElementItem::new, new Item.Properties().stacksTo(16));
    /** Under a usual tile of 250×130 mm, its ends out past it. */
    public static final DeferredItem<EraStandItem> ERA_MOUNT = MARegistries.ITEMS.registerItem("era_mount",
            p -> new EraStandItem(p, 288 / 36.875F, 130 / 36.875F, 15 / 36.875F, EraPart.Kind.MOUNT));

    /** Thin plates thrown apart (Kontakt-1), a heavy cover (Kontakt-5), two heavy plates (Relikt), cutting charges (Nozh), many small charges in a volley. */
    public static final DeferredItem<EraCellItem> ERA_CELL_PLATES = cell("plates");
    public static final DeferredItem<EraCellItem> ERA_CELL_HEAVY = cell("heavy");
    public static final DeferredItem<EraCellItem> ERA_CELL_DUAL = cell("dual");
    public static final DeferredItem<EraCellItem> ERA_CELL_CUTTER = cell("cutter");
    public static final DeferredItem<EraCellItem> ERA_CELL_VOLLEY = cell("volley");
    public static final List<DeferredItem<EraCellItem>> CELLS =
            List.of(ERA_CELL_PLATES, ERA_CELL_HEAVY, ERA_CELL_DUAL, ERA_CELL_CUTTER, ERA_CELL_VOLLEY);

    public static final DeferredItem<Item> EXPLOSIVE_MIX = MARegistries.ITEMS.registerSimpleItem("explosive_mix");
    public static final DeferredItem<Item> EXPLOSIVE_SHEET = MARegistries.ITEMS.registerSimpleItem("explosive_sheet");
    public static final DeferredItem<Item> ARMOR_PLATE = MARegistries.ITEMS.registerSimpleItem("armor_plate");
    /** What an element is on the assembly line. */
    public static final DeferredItem<Item> INCOMPLETE_ERA_CELL = MARegistries.ITEMS.registerSimpleItem("incomplete_era_cell");

    private static DeferredItem<EraCellItem> cell(String name) {
        return MARegistries.ITEMS.registerItem("era_cell_" + name, p -> new EraCellItem(p, ModernArsenal.id(name)));
    }

    public static List<EraCellItem> cells() {
        return CELLS.stream().map(DeferredItem::get).toList();
    }

    public static List<EraStandItem> stands() {
        return List.of(ERA_MOUNT.get());
    }

    /** Touching this class from the module's init is what registers everything above. */
    public static void init() {}

    private ArmorRegistries() {}
}
