package dev.modernarsenal.weapons.atgm.client;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import dev.modernarsenal.weapons.atgm.TorpedoItem;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLaunchers;
import net.minecraft.client.renderer.item.ItemProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** The missile is drawn from its own models (see {@link AtgmMissileRenderer}). */
public final class AtgmClient {

    public static void init(IEventBus modBus) {
        AtgmWires.init();
        AtgmEffects.init();
        FarShellsClient.register(e -> e instanceof AtgmMissile, (e, velocity) -> {});
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerEntityRenderer(Atgm.MISSILE.get(), AtgmMissileRenderer::new));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerEntityRenderer(Atgm.TORPEDO.get(), AtgmMissileRenderer::new));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(AtgmLaunchers.LAUNCHER_BE.get(), AtgmMountRenderer::new));
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() -> ItemProperties.register(Atgm.MODULAR_TORPEDO.get(),
                ModernArsenal.id("acoustic"), (stack, level, entity, seed) -> TorpedoItem.build(stack).acoustic() ? 1 : 0)));
        modBus.addListener((ModelEvent.RegisterAdditional e) -> AtgmMissileRenderer.models().forEach(e::register));
    }

    private AtgmClient() {}
}
