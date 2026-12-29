package dev.modernarsenal.compat.offroad;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.contraptions.actors.roller.RollerBlockItem;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.ryanhcode.offroad.index.OffroadBlocks;
import dev.simulated_team.simulated.service.SimInventoryService;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** Offroad: our own wheel mount, {@code offroad:wheel_mount} with a solid tire under the same path and data. */
public final class OffroadCompat implements CompatModule {

    public static final DeferredBlock<ArsenalWheelBlock> WHEEL_MOUNT = MARegistries.BLOCKS.register("wheel_mount",
            () -> new ArsenalWheelBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.ANDESITE).mapColor(MapColor.COLOR_GRAY)
                    .noOcclusion().isRedstoneConductor((state, level, pos) -> false)));
    public static final DeferredItem<RollerBlockItem> WHEEL_MOUNT_ITEM = MARegistries.ITEMS.registerItem("wheel_mount",
            p -> new RollerBlockItem(WHEEL_MOUNT.get(), p));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArsenalWheelBlockEntity>> WHEEL_MOUNT_BE =
            MARegistries.BLOCK_ENTITIES.register("wheel_mount", OffroadCompat::blockEntity);

    private static BlockEntityType<ArsenalWheelBlockEntity> blockEntity() {
        BlockEntityType<ArsenalWheelBlockEntity> type = BlockEntityType.Builder.of(
                (pos, state) -> new ArsenalWheelBlockEntity(OffroadCompat.WHEEL_MOUNT_BE.get(), pos, state),
                WHEEL_MOUNT.get()).build(null);
        SimInventoryService.INSTANCE.<ArsenalWheelBlockEntity>registerInventory((be, side) -> be.getInventory()).accept(type);
        return type;
    }

    @Override
    public void init(IEventBus modBus) {
        TabSection.VEHICLE.items.add(WHEEL_MOUNT_ITEM);
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() -> BlockStressValues.IMPACTS.register(
                WHEEL_MOUNT.get(), () -> BlockStressValues.getImpact(OffroadBlocks.WHEEL_MOUNT.get()))));
        if (FMLEnvironment.dist.isClient()) OffroadClient.init(modBus);
        ModernArsenal.LOGGER.info("Offroad integration on");
    }
}
