package dev.modernarsenal.synaxis;

import com.verr1.synaxis.foundation.cimulink.game.body.PlantPort;
import com.verr1.synaxis.foundation.cimulink.game.body.PlantPortProviders;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Collects our bus adapters during mod construction and hands them to Synaxis at common setup,
 * when every block entity type exists (Synaxis registers its own Create adapters the same way).
 */
public final class PlantPorts {

    @FunctionalInterface
    public interface Factory<T extends BlockEntity> {
        PlantPort create(T blockEntity, EndpointId endpointId, String name);
    }

    private static final List<Runnable> PENDING = new ArrayList<>();

    public static <T extends BlockEntity> void register(Supplier<? extends BlockEntityType<?>> type,
                                                        Class<T> blockEntityClass, Factory<T> factory) {
        PENDING.add(() -> PlantPortProviders.register(type.get(), (be, id, name) -> {
            if (!blockEntityClass.isInstance(be)) return Optional.empty();
            PlantPort port = factory.create(blockEntityClass.cast(be), id, name);
            // a Plant Proxy makes its port anew every server tick: that is the tick our ports sync on
            if (port instanceof BlockPlantPort<?> own) own.sync();
            return Optional.ofNullable(port);
        }));
    }

    public static void init(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            PENDING.forEach(Runnable::run);
            ModernArsenal.LOGGER.info("Synaxis bus adapters registered: {}", PENDING.size());
            PENDING.clear();
        }));
    }

    private PlantPorts() {}
}
