package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.OpticsRegistries;
import com.simibubi.create.foundation.utility.ControlsUtil;
import dev.modernarsenal.optics.binoculars.Binoculars;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.KeyMapping;
import dev.modernarsenal.optics.item.BinocularsLinks;
import dev.modernarsenal.optics.binoculars.BinocularsEditPacket;
import dev.modernarsenal.optics.binoculars.BinocularsWeaponsPacket;
import dev.modernarsenal.optics.loader.WeaponsView;
import dev.modernarsenal.optics.net.DesignatePacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Looking through binoculars (held, or toggled by the use button): the wheel zooms 2x to 128x, the mouse slows with it, the attack button lases, held it clears. */
public final class BinocularsClient {

    private static final ResourceLocation LAYER = ModernArsenal.id("binoculars");
    private static final ResourceLocation SCOPE = ModernArsenal.id("textures/misc/binoculars_scope.png");
    private static final float MIN_ZOOM = 2;
    private static final float MAX_ZOOM = 128;
    /** One wheel notch multiplies or divides the magnification by this. */
    private static final float ZOOM_STEP = 1.25F;
    private static final int CLEAR_TICKS = 10;

    /** The weapons of the ticked channels by their index, as the server last sent them. */
    private static Map<Integer, WeaponsView> views = Map.of();
    private static int held;
    /** The magnification the wheel asks for, and the one shown (last tick and this one), easing to it from 1 on raising the binoculars. */
    private static float zoom = 8;
    private static float shownZoom = 1;
    private static float lastZoom = 1;
    /** The vertical field of view of the frame being drawn, in degrees: the reticle's scales follow it. */
    private static double viewFov = 70;
    private static boolean toggled;
    /** Hold mode beside a controller: the view while the use button is down, read from the button itself. */
    private static boolean heldRaw;
    private static boolean attackWas;

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerBelow(VanillaGuiLayers.CROSSHAIR, LAYER, BinocularsClient::render));
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onTick);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onUse);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onKey);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onFov);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onScroll);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onTurn);
        NeoForge.EVENT_BUS.addListener(BinocularsClient::onRenderHand);
    }

    /** A few times a second, while linked binoculars are looked through: linked monitors map what is seen. */
    private static void tellLook() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!scoping() || player.tickCount % 5 != 0 || Binoculars.held(player).map(s -> Binoculars.links(s).ticked().isEmpty()).orElse(true)) return;
        Vec3 look = player.getViewVector(1);
        PacketDistributor.sendToServer(new BinocularsEditPacket(BinocularsEditPacket.Op.LOOK, 0, 0, List.of(look.x, look.y, look.z)));
    }

    private static boolean scoping() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) return false;
        if (Binoculars.held(player).isEmpty()) toggled = heldRaw = false;
        return toggled || heldRaw || player.isUsingItem() && player.getUseItem().is(OpticsRegistries.BINOCULARS.get());
    }

    public static void accept(BinocularsWeaponsPacket packet, HolderLookup.Provider registries) {
        Map<Integer, WeaponsView> next = new HashMap<>();
        packet.channels().forEach((i, tag) -> next.put(i, WeaponsView.load(tag, registries)));
        views = next;
    }

    /** The weapons of the channel linked as number {@code index}, null when it is something else or out of the server's reach. */
    static WeaponsView view(int index) {
        LocalPlayer player = Minecraft.getInstance().player;
        BinocularsLinks links = player == null ? null : Binoculars.held(player).map(Binoculars::links).orElse(null);
        return links != null && index >= 0 && index < links.links().size() && links.links().get(index).on() ? views.get(index) : null;
    }

    /** The channel the digits load while the binoculars are in a hand: the first ticked one with a loading arm, -1 for none. */
    private static int loading() {
        if (SightSession.active()) return -1;
        for (int i = 0; i < BinocularsLinks.MAX_LINKS; i++) {
            WeaponsView view = view(i);
            if (view != null && view.loaders()) return i;
        }
        return -1;
    }

    /** Digits load rounds, they do not turn the hotbar or work the chair. */
    static boolean digitsTaken() {
        WeaponsView view = view(loading());
        return view != null && (!view.loader().boxes().isEmpty() || view.loader().pending() > 0);
    }

    /** Binoculars and a controller together: the binoculars read their buttons themselves. */
    private static boolean controlled(LocalPlayer player) {
        return Binoculars.held(player).isPresent() && BinocularsControllers.engaged(player);
    }

    /**
     * Toggle mode: the use button switches the view; on a block binoculars can link, it links instead. Beside a
     * controller the press never reaches the hands, so the controller item is not switched off by it.
     */
    private static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!event.isUseItem() || player == null) return;
        ItemStack stack = Binoculars.held(player).orElse(ItemStack.EMPTY);
        boolean controlled = controlled(player);
        if (player.isShiftKeyDown() || ControlsUtil.isActuallyPressed(mc.options.keyShift)) {
            // beside a controller shift + use would reach the controller item: the binoculars' menu is asked for instead
            if (!controlled) return;
            PacketDistributor.sendToServer(new BinocularsEditPacket(BinocularsEditPacket.Op.REFRESH, 0, 0));
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        boolean toggle = !stack.isEmpty() && Binoculars.links(stack).toggle();
        if (!controlled && (!toggle || !player.getItemInHand(event.getHand()).is(OpticsRegistries.BINOCULARS.get()))) return;
        if (!controlled && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && Binoculars.kind(mc.level, hit.getBlockPos()) != Binoculars.Kind.MISSING) return;
        if (toggle) toggled = !toggled;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    /**
     * Keys bound in the binoculars' menu, while they are in a hand: a channel's next weapon, or the chosen one. The key
     * then belongs to the binoculars: what the game has bound to it is not pressed.
     */
    private static void onKey(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getAction() != GLFW.GLFW_PRESS || mc.screen != null || mc.player == null) return;
        BinocularsLinks links = Binoculars.held(mc.player).map(Binoculars::links).orElse(null);
        if (links == null) return;
        boolean used = false;
        for (int i = 0; i < links.links().size(); i++) {
            BinocularsLinks.Link link = links.links().get(i);
            if (link.cycleKey() == event.getKey()) {
                PacketDistributor.sendToServer(new BinocularsEditPacket(BinocularsEditPacket.Op.CYCLE, i, 0));
                used = true;
            }
            for (int j = 0; j < link.weaponKeys().size(); j++) {
                if (link.weaponKeys().get(j) != event.getKey()) continue;
                PacketDistributor.sendToServer(new BinocularsEditPacket(BinocularsEditPacket.Op.SELECT, i, j));
                used = true;
            }
        }
        if (!used && event.getKey() >= GLFW.GLFW_KEY_0 && event.getKey() <= GLFW.GLFW_KEY_9 && digitsTaken()) {
            PacketDistributor.sendToServer(new BinocularsEditPacket(BinocularsEditPacket.Op.LOAD, loading(), event.getKey() - GLFW.GLFW_KEY_0));
            used = true;
        }
        if (!used) return;
        for (KeyMapping mapping : mc.options.keyMappings) {
            if (mapping.matches(event.getKey(), event.getScanCode())) while (mapping.consumeClick()) ;
        }
    }

    /** Before the game drops attack presses made while an item is used. */
    private static void onTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        boolean controlled = mc.player != null && mc.screen == null && controlled(mc.player);
        boolean toggle = controlled && Binoculars.links(Binoculars.held(mc.player).get()).toggle();
        heldRaw = controlled && !toggle && ControlsUtil.isActuallyPressed(mc.options.keyUse);
        boolean attack = controlled && ControlsUtil.isActuallyPressed(mc.options.keyAttack);
        boolean attackPressed = attack && !attackWas;
        attackWas = attack;
        if (!scoping()) {
            held = 0;
            shownZoom = lastZoom = 1;
            return;
        }
        tellLook();
        lastZoom = shownZoom;
        shownZoom = (float) Math.exp(Mth.lerp(0.5, Math.log(shownZoom), Math.log(zoom)));
        boolean pressed = attackPressed;
        while (mc.options.keyAttack.consumeClick()) pressed = true;
        if (pressed && held == 0) send(false);
        held = attack || mc.options.keyAttack.isDown() ? held + 1 : 0;
        if (held == CLEAR_TICKS) send(true);
    }

    private static void send(boolean clear) {
        Vec3 look = Minecraft.getInstance().player.getViewVector(1);
        PacketDistributor.sendToServer(new DesignatePacket((float) look.x, (float) look.y, (float) look.z, clear));
    }

    /**
     * The zoom sets the frame's field of view itself: the game's own FOV modifier stops at a tenth, so it could not
     * go past about 10x.
     */
    private static void onFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov() || !scoping()) return;
        viewFov = event.getFOV() / frameZoom((float) event.getPartialTick());
        event.setFOV(viewFov);
    }

    private static float frameZoom(float partialTick) {
        return (float) Math.exp(Mth.lerp(partialTick, Math.log(lastZoom), Math.log(shownZoom)));
    }

    /** The wheel zooms while looking through the binoculars, instead of turning the hotbar. */
    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (Minecraft.getInstance().screen != null || !scoping() || event.getScrollDeltaY() == 0) return;
        zoom = Mth.clamp(zoom * (float) Math.pow(ZOOM_STEP, Math.signum(event.getScrollDeltaY())), MIN_ZOOM, MAX_ZOOM);
        event.setCanceled(true);
    }

    /** The turn goes as d^3 with d = 0.6 s + 0.2: d divided by the cube root of the magnification slows it as much. */
    private static void onTurn(CalculatePlayerTurnEvent event) {
        if (scoping()) event.setMouseSensitivity((event.getMouseSensitivity() * 0.6 + 0.2) / Math.cbrt(shownZoom) / 0.6 - 0.2 / 0.6);
    }

    private static void onRenderHand(RenderHandEvent event) {
        if (scoping()) event.setCanceled(true);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        if (scoping()) scope(graphics, delta, w, h);
        weapons(graphics, w, h);
    }

    /** The channel's weapons and rounds, as in its sight. */
    private static void weapons(GuiGraphics graphics, int w, int h) {
        int loading = loading();
        WeaponsView view = view(loading);
        if (view == null) return;
        int key = Binoculars.links(Binoculars.held(Minecraft.getInstance().player).orElseThrow()).links().get(loading).cycleKey();
        SightOverlay.weaponList(graphics, w, h, view, key == BinocularsLinks.NO_KEY ? null
                : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString());
    }

    /** Two round fields side by side, black around them. */
    private static void scope(GuiGraphics graphics, DeltaTracker delta, int w, int h) {
        int sw = h * 2;
        int x = (w - sw) / 2;
        BinocularsReticle.draw(graphics, w, h, viewFov);
        RenderSystem.enableBlend();
        graphics.blit(SCOPE, x, 0, sw, h, 0, 0, 512, 256, 512, 256);
        RenderSystem.disableBlend();
        if (x > 0) {
            graphics.fill(0, 0, x, h, 0xFF000000);
            graphics.fill(x + sw, 0, w, h, 0xFF000000);
        }
        Minecraft mc = Minecraft.getInstance();
        graphics.drawCenteredString(mc.font, String.format(Locale.ROOT, "×%.1f", frameZoom(delta.getGameTimeDeltaPartialTick(true))), w / 2, 6, 0xC0FFFFFF);
    }

    private BinocularsClient() {}
}
