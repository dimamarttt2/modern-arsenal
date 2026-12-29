package dev.modernarsenal.compat.qmodeling;

import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import qwxon.qmodeling.item.WorkspaceBlockItem;

import java.util.List;

public final class QModelingMounts {

    public static final DeferredBlock<MountBlock> FULL = MARegistries.BLOCKS.register("full_mount", () -> new MountBlock(true));
    public static final DeferredBlock<MountBlock> VERTICAL = MARegistries.BLOCKS.register("vertical_mount", () -> new MountBlock(false));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MountBlockEntity>> MOUNT_BE = MARegistries.BLOCK_ENTITIES.register("mount",
            () -> BlockEntityType.Builder.of(MountBlockEntity::new, FULL.get(), VERTICAL.get()).build(null));

    static void init() {
        for (DeferredBlock<MountBlock> block : List.of(FULL, VERTICAL)) {
            // a workspace's own item: it keeps the model when the block is broken
            DeferredItem<Item> item = MARegistries.ITEMS.register(block.getId().getPath(), () -> new WorkspaceBlockItem(block.get(), new Item.Properties()));
            TabSection.VEHICLE.items.add(item);
        }
    }

    private QModelingMounts() {}
}
