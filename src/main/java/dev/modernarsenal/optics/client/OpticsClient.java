package dev.modernarsenal.optics.client;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.navy.client.Monitors;
import dev.modernarsenal.offset.client.PartRenderer;
import dev.modernarsenal.optics.net.RangePacket;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.InputConstants;
import com.verr1.synaxis.api.camera.ViewSources;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.weapons.navy.client.RadarRenderer;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import dev.modernarsenal.optics.net.ChairViewPacket;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.optics.net.WeaponPacket;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

public final class OpticsClient {

    public static final KeyMapping CYCLE = new KeyMapping("key.modernarsenal.optics_cycle",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.modernarsenal");

    public static final KeyMapping THERMAL = new KeyMapping("key.modernarsenal.optics_thermal",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.modernarsenal");

    public static final KeyMapping WEAPON = new KeyMapping("key.modernarsenal.optics_weapon",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.modernarsenal");

    public static final KeyMapping PALETTE = new KeyMapping("key.modernarsenal.optics_palette",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.modernarsenal");

    /** Held, it opens the wheel of the channel's systems. */
    public static final KeyMapping SYSTEMS = new KeyMapping("key.modernarsenal.optics_systems",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.modernarsenal");

    private static final int CAMERA_PRIORITY = 100;

    private static boolean exitShift;

    /** V or C held with a digit picks the channel or the weapon of that number; tapped alone, the next one. */
    private static final Chord CHANNEL_CHORD = new Chord(CYCLE);
    private static final Chord WEAPON_CHORD = new Chord(WEAPON);

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> { e.register(CYCLE); e.register(WEAPON); e.register(THERMAL); e.register(PALETTE); e.register(SYSTEMS); });
        modBus.addListener((net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent e) ->
                e.registerItem(dev.modernarsenal.weapons.navy.client.HeldTablet.EXTENSIONS, dev.modernarsenal.weapons.navy.Navy.TABLET.get()));
        modBus.addListener((RegisterGuiLayersEvent e) -> {
            e.registerAboveAll(SightOverlay.ID, SightOverlay::render);
            e.registerAboveAll(ConnectorOverlay.HUD, ConnectorOverlay::renderHud);
            e.registerAboveAll(ModernArsenal.id("monitor_hint"), Monitors::renderHud);
        });
        modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener(SightStyles.INSTANCE));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(OpticsRegistries.OPTICS_MODULE_BE.get(), OpticsModuleRenderer::new));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(OpticsRegistries.LASER_RECEIVER_BE.get(), PartRenderer::new));
        RadarRenderer.init(modBus);
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(OpticsRegistries.SIGHT_BE.get(), PartRenderer::new));
        modBus.addListener((FMLClientSetupEvent e) ->
                e.enqueueWork(() -> ViewSources.register(CAMERA_PRIORITY, OpticsCamera::view)));

        ConnectorOverlay.init();
        BinocularsClient.init(modBus);
        BinocularsHudClient.init(modBus);
        BinocularsRangeClient.init(modBus);
        ThermalView.init();
        TvView.init();
        BodyHeat.init();
        modBus.addListener(BodyHeat::registerShader);
        OpticsModuleBlockEntity.localGaze = module -> SightSession.active() && module.getLevel() != null
                && SightSession.modulePos(module.getLevel()).filter(module.getBlockPos()::equals).isPresent()
                ? SightSession.lookInWorld() : null;
        // Before Create, which takes right-clicks for a contraption (a CBC barrel) in the way of the aimed block
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, OpticsClient::onConnectorUse);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onTickPre);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onTick);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onKey);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onMovementInput);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onScroll);
        NeoForge.EVENT_BUS.addListener(OpticsClient::onFov);
    }

    /** The connector links the block under the crosshair even through a contraption. */
    private static void onConnectorUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.player == null || mc.gameMode == null
                || !mc.player.getItemInHand(event.getHand()).is(OpticsRegistries.OPTICS_CONNECTOR.get())
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        InteractionResult result = mc.gameMode.useItemOn(mc.player, event.getHand(), hit);
        if (result == InteractionResult.PASS) return;
        if (result.shouldSwing()) mc.player.swing(event.getHand());
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /** A digit pressed with V or C held does not change the hotbar slot. */
    private static void onTickPre(ClientTickEvent.Pre event) {
        if (!SightSession.active() || !CHANNEL_CHORD.held && !WEAPON_CHORD.held && !digitsTaken()) return;
        for (KeyMapping slot : Minecraft.getInstance().options.keyHotbarSlots) while (slot.consumeClick()) ;
    }

    /** V or C held: a digit 1..9 picks that number, 0 picks 10. On its own a digit asks for a round, 0 calls them off; with Alt it moves the round up the list. */
    private static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS || !SightSession.active()) return;
        int key = event.getKey();
        if (key < GLFW.GLFW_KEY_0 || key > GLFW.GLFW_KEY_9) return;
        int number = key == GLFW.GLFW_KEY_0 ? 9 : key - GLFW.GLFW_KEY_1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (CYCLE.isDown()) {
            CHANNEL_CHORD.use();
            SightSession.selectNumber(mc.level, number);
        } else if (WEAPON.isDown()) {
            WEAPON_CHORD.use();
            SightSession.modulePos(mc.level).ifPresent(pos -> PacketDistributor.sendToServer(new WeaponPacket(pos, number)));
        } else if (loads()) {
            int round = key - GLFW.GLFW_KEY_0;
            boolean raise = Screen.hasAltDown();
            SightSession.modulePos(mc.level).ifPresent(pos -> PacketDistributor.sendToServer(new LoaderPacket(pos, round, raise)));
        }
    }

    /** V or C is down. */
    static boolean chordDown() {
        return CYCLE.isDown() || WEAPON.isDown();
    }

    /** Digits belong to the sight, not to the chair or the hotbar: V or C is down, or the channel has rounds to load. */
    static boolean digitsTaken() {
        return chordDown() || loads();
    }

    private static boolean loads() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && SightSession.module(mc.level).filter(m -> !m.loader().boxes().isEmpty() || m.loader().pending() > 0).isPresent();
    }

    private static void onTick(ClientTickEvent.Post event) {
        boolean cycle = CHANNEL_CHORD.tapped();
        boolean thermal = false;
        while (THERMAL.consumeClick()) thermal = true;
        boolean palette = false;
        while (PALETTE.consumeClick()) palette = true;
        boolean weapon = WEAPON_CHORD.tapped();
        Minecraft mc = Minecraft.getInstance();
        if (exitShift && !physicallyDown(mc.options.keyShift)) exitShift = false;
        ChairCapture.update(SightSession.active() && mc.level != null ? SightSession.module(mc.level).orElse(null) : null);
        // the gun follows the sight, or the camera in third person; plain first person looks around freely
        boolean sight = SightSession.active();
        if (mc.player != null && mc.player.isPassenger() && (sight || !mc.options.getCameraType().isFirstPerson())) {
            var camera = mc.gameRenderer.getMainCamera();
            var look = sight ? SightSession.lookInWorld() : camera.getLookVector();
            if (look != null) PacketDistributor.sendToServer(new ChairViewPacket(camera.getPosition().x, camera.getPosition().y,
                    camera.getPosition().z, look.x, look.y, look.z));
        }
        if (!SightSession.active()) return;

        if (mc.level == null || mc.player == null || !mc.player.isAlive() || !SightSession.valid(mc.level)) {
            SightSession.exit();
            return;
        }
        boolean shift = mc.options.keyShift.isDown();
        if (shift && !SightSession.shiftWasDown) {
            SightSession.exit();
            exitShift = true;
            return;
        }
        SightSession.shiftWasDown = shift;
        SightSession.sendGaze();
        SystemWheel.tick(mc.level, SYSTEMS.isDown());
        if (cycle) SightSession.cycle(mc.level);
        if (thermal && !SightSession.switchChannel(mc.level)) {
            mc.player.displayClientMessage(Component.translatable("optics.modernarsenal.thermal.no_pair"), true);
        }
        if (palette) ThermalView.cycle();
        if (weapon) SightSession.modulePos(mc.level).ifPresent(pos -> PacketDistributor.sendToServer(new WeaponPacket(pos, WeaponPacket.NEXT)));
    }

    /** Presses of the sight's keys made before entering it are dropped. */
    static void dropClicks() {
        for (KeyMapping key : new KeyMapping[]{CYCLE, WEAPON, THERMAL, PALETTE, SYSTEMS}) while (key.consumeClick()) ;
        CHANNEL_CHORD.reset();
        WEAPON_CHORD.reset();
    }

    /**
     * From leaving the sight with sneak until sneak is let go: that press stays the sight's, so it neither sneaks
     * nor gets the player off the chair.
     */
    static boolean holdingExitShift() {
        return exitShift;
    }

    /** A key that does one thing when tapped and another with a digit while it is held. */
    private static final class Chord {
        private final KeyMapping key;
        private boolean held;
        private boolean used;

        Chord(KeyMapping key) {
            this.key = key;
        }

        void reset() {
            held = false;
            used = false;
        }

        void use() {
            held = true;
            used = true;
        }

        /** True once, on letting go of a press that picked no number. */
        boolean tapped() {
            while (key.consumeClick()) held = true;
            if (!held || key.isDown()) return false;
            boolean tap = !used;
            held = false;
            used = false;
            return tap;
        }
    }

    private static boolean physicallyDown(KeyMapping key) {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key.getKey().getValue());
    }

    private static void onMovementInput(MovementInputUpdateEvent event) {
        if (exitShift) event.getInput().shiftKeyDown = false;
        if (!SightSession.active()) return;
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

    /** In the sight the wheel zooms instead of scrolling the hotbar; with Alt it sets the range by hand. */
    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!SightSession.active()) return;
        event.setCanceled(true);
        if (Screen.hasAltDown()) {
            int notches = (int) Math.signum(event.getScrollDeltaY());
            Minecraft mc = Minecraft.getInstance();
            if (notches != 0) SightSession.modulePos(mc.level).ifPresent(pos -> PacketDistributor.sendToServer(new RangePacket(pos, notches)));
            return;
        }
        SightSession.scrollZoom(event.getScrollDeltaY());
    }

    private static void onFov(ViewportEvent.ComputeFov event) {
        if (SightSession.active() && event.usedConfiguredFov()) event.setFOV(SightSession.applyZoom());
    }

    /**
     * In the sight only the sight's view is drawn, and the action bar: the control chair says there when it takes
     * or gives back the keys, and the sight itself says the gaze mode.
     */
    private static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (!SightSession.active() || SightOverlay.ID.equals(event.getName())
                || VanillaGuiLayers.OVERLAY_MESSAGE.equals(event.getName())) return;
        event.setCanceled(true);
    }

    private OpticsClient() {}
}
