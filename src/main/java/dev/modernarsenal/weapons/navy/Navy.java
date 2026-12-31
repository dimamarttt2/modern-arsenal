package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.navy.client.SonarScreen;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** What ships find each other with. */
public final class Navy {

    public static final DeferredBlock<SonarBlock> SONAR = MARegistries.BLOCKS.registerBlock("sonar", SonarBlock::new,
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<BlockItem> SONAR_ITEM = MARegistries.ITEMS.registerSimpleBlockItem("sonar", SONAR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SonarBlockEntity>> SONAR_BE =
            MARegistries.BLOCK_ENTITIES.register("sonar",
                    () -> BlockEntityType.Builder.of(SonarBlockEntity::new, SONAR.get()).build(null));

    public static void init(IEventBus modBus) {
        TabSection.NAVY.items.add(SONAR_ITEM);
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(SonarView.TYPE, SonarView.CODEC, (view, context) -> SonarScreen.show(view))
                .playToServer(SonarAsk.TYPE, SonarAsk.CODEC, SonarAsk::handle));
    }

    private Navy() {}
}
