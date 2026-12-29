package dev.modernarsenal.compat.offroad;

import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Draws our wheel with offroad's renderer, or with the one Tracks+ replaces it by. */
public final class OffroadClient {

    private static BlockEntityRendererProvider<WheelMountBlockEntity> renderer = WheelMountRenderer::new;

    public static void renderer(BlockEntityRendererProvider<WheelMountBlockEntity> provider) {
        renderer = provider;
    }

    static void init(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(OffroadCompat.WHEEL_MOUNT_BE.get(), renderer::create));
    }

    private OffroadClient() {}
}
