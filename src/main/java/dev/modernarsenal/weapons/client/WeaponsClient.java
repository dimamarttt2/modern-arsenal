package dev.modernarsenal.weapons.client;

import com.verr1.synaxis.api.camera.ViewSources;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.client.ContraptionPartsClient;
import dev.modernarsenal.weapons.MagazineItem;
import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import dev.modernarsenal.weapons.net.BeltPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.neoforged.neoforge.network.PacketDistributor;
import dev.modernarsenal.weapons.block.Gun;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class WeaponsClient {

    private static final int CAMERA_PRIORITY = 100;

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(GunnerOverlay.ID, GunnerOverlay::render));
        modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener(GunModels.INSTANCE));
        modBus.addListener((RegisterClientExtensionsEvent e) -> e.registerItem(GunItemRenderer.EXTENSIONS,
                WeaponsRegistries.MACHINE_GUNS.stream().map(b -> b.get().asItem()).toArray(Item[]::new)));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(WeaponsRegistries.MACHINE_GUN_BE.get(), MachineGunRenderer::new));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(WeaponsRegistries.WEAPON_STATION_BE.get(), MachineGunRenderer::new));
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() -> {
            ViewSources.register(CAMERA_PRIORITY, GunnerSession::view);
            SimpleBlockEntityVisualizer.builder(WeaponsRegistries.MACHINE_GUN_BE.get()).factory(MachineGunVisual::new)
                    .skipVanillaRender(MachineGunVisual::handles).apply();
            SimpleBlockEntityVisualizer.builder(WeaponsRegistries.WEAPON_STATION_BE.get()).factory(MachineGunVisual::new)
                    .skipVanillaRender(MachineGunVisual::handles).apply();
            Gun.localGunner = GunnerSession::controls;
        }));

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> GunnerSession.tick());
        NeoForge.EVENT_BUS.addListener(WeaponsClient::onMovementInput);
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (GunnerSession.active() && !GunnerOverlay.ID.equals(e.getName())) e.setCanceled(true);
        });
        // the attack key is the trigger: it must not also hit blocks, and nothing else may take the clicks
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (InputEvent.InteractionKeyMappingTriggered e) -> {
            if (!GunnerSession.active()) return;
            e.setCanceled(true);
            e.setSwingHand(false);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, WeaponsClient::onBeltUse);
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseScrollingEvent e) -> {
            if (GunnerSession.active()) e.setCanceled(true);
        });
    }

    /**
     * A gun carried by a contraption gets its belt like a placed one: right-click with a belt box puts it in,
     * sneak + right-click with an empty hand takes it out. Create would take these clicks for the contraption.
     */
    private static void onBeltUse(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isUseItem() || player == null || player.isSpectator() || GunnerSession.active()) return;
        ItemStack stack = player.getItemInHand(event.getHand());
        BeltPacket.Action action;
        if (stack.getItem() instanceof MagazineItem) action = BeltPacket.Action.PUT;
        else if (player.isShiftKeyDown() && event.getHand() == InteractionHand.MAIN_HAND && stack.isEmpty()) action = BeltPacket.Action.TAKE;
        else return;
        ContraptionPartsClient.Hit hit = ContraptionPartsClient.aimedPart(player);
        if (hit == null) return;
        StructureBlockInfo info = hit.entity().getContraption().getBlocks().get(hit.pos());
        if (info == null || !(info.state().getBlock() instanceof MachineGunBlock)) return;
        PacketDistributor.sendToServer(new BeltPacket(hit.entity().getId(), hit.pos(), event.getHand(), action));
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    /** Every gun model part under models/block: profiles are data, so any of them may name a model. */
    private static void onMovementInput(MovementInputUpdateEvent event) {
        if (!GunnerSession.active()) return;
        var input = event.getInput();
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
    }

    private WeaponsClient() {}
}
