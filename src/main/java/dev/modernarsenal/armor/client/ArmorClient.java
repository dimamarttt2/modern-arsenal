package dev.modernarsenal.armor.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.armor.era.EraCellItem;
import dev.modernarsenal.armor.era.EraHits;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraPartItem;
import dev.modernarsenal.armor.era.EraPlacement;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.armor.era.EraStock;
import dev.modernarsenal.armor.era.EraWorkspace;
import dev.modernarsenal.armor.net.EraTouchPacket;
import dev.modernarsenal.offset.client.Lines;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the modules, opens a node's workspace (right-click on the node, or sneak + right-click with a module anywhere
 * but on a module) and lets the player see to set modules by right-clicks from outside: an element fills them (blue), a
 * block covers them (green), a wrench takes the cover off, an empty hand while sneaking takes the elements out (red). The pick-block key
 * takes the module's element in hand. What a click is about to do is outlined, and the elements it takes or gives are written under the crosshair.
 */
public final class ArmorClient {

    private static final int REMOVE = 0xFF4040;
    private static final int REFILL = 0x60C0FF;
    private static final int PAINT = 0x70E070;
    private static final float THICK = 0.012F;
    private static final ResourceLocation HUD = ModernArsenal.id("era_touch");

    /** What a right-click does now: {@code single} goes for one tile, else for all that is joined with it. */
    private record Touch(EraHits.Pick aim, EraWorkspace.Act act, boolean single, List<EraPart> parts) {}

    @Nullable
    private static Touch shown;

    public static void init(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(ArmorRegistries.ERA_NODE_BE.get(), EraNodeRenderer::new));
        modBus.addListener(EraStockBar::register);
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAbove(VanillaGuiLayers.CROSSHAIR, HUD, (graphics, delta) -> renderHud(graphics)));
        NeoForge.EVENT_BUS.addListener(EraStockBar::tooltip);
        NeoForge.EVENT_BUS.addListener(EraStockBar::onClick);
        NeoForge.EVENT_BUS.addListener(ArmorClient::onRender);
        NeoForge.EVENT_BUS.addListener(EraWorkspaceView::render);
        NeoForge.EVENT_BUS.addListener(ArmorClient::onTouch);
        NeoForge.EVENT_BUS.addListener(ArmorClient::onPick);
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> onUse(e));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> onUse(e));
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            if (EraWorkspaceView.active()) e.setFOV(EraWorkspaceView.FOV);
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> e.setCanceled(EraWorkspaceView.active()));
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && EraWorkspaceView.active()) e.setCanceled(true);
        });
    }

    private static void onUse(PlayerInteractEvent event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        if (!level.isClientSide || event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack held = player.getMainHandItem();
        EraNodeBlockEntity node = null;
        if (event instanceof PlayerInteractEvent.RightClickBlock click
                && level.getBlockEntity(click.getPos()) instanceof EraNodeBlockEntity at
                && (held.isEmpty() || held.getItem() instanceof EraPartItem)) {
            node = at;
        } else if (player.isShiftKeyDown() && held.getItem() instanceof EraPartItem) {
            node = EraPlacement.nodeFor(level, player);
            if (node == null) {
                player.displayClientMessage(Component.translatable("item.modernarsenal.era.no_node")
                        .withStyle(ChatFormatting.RED), true);
            }
        }
        if (node == null || !EraWorkspace.inReach(player, node)) return;
        Minecraft.getInstance().setScreen(new EraWorkspaceScreen(node, player.getYRot()));
        if (event instanceof PlayerInteractEvent.RightClickBlock click) {
            click.setCanceled(true);
            click.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.RightClickItem use) {
            use.setCanceled(true);
            use.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static @Nullable Touch touch() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || player.isSpectator()
                || mc.hitResult instanceof EntityHitResult) return null;
        ItemStack held = player.getMainHandItem();
        boolean shift = player.isShiftKeyDown(), ctrl = Screen.hasControlDown();
        EraWorkspace.Act act = EraWorkspace.act(held, mc.level, shift);
        if (act == null || act == EraWorkspace.Act.TAKE && !shift || act == EraWorkspace.Act.PAINT && shift) return null;
        boolean single = switch (act) {
            case FILL -> shift;
            case TAKE -> !ctrl;
            default -> ctrl;
        };
        EraHits.Pick aim = EraPlacement.aim(mc.level, player);
        if (aim == null) return null;
        List<EraPart> parts = EraWorkspace.touched(aim.node(), aim.part(), EraWorkspaceView.pieceAt(aim), single, act, held);
        boolean wrench = act == EraWorkspace.Act.STRIP || act == EraWorkspace.Act.FRAME;
        return wrench && parts.isEmpty() ? null : new Touch(aim, act, single, parts);
    }

    /** Taken before the game's own use, so that a block in hand is not set behind the module. */
    private static void onTouch(InputEvent.InteractionKeyMappingTriggered event) {
        Touch touch = event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND ? touch() : null;
        if (touch == null) return;
        event.setCanceled(true);
        if (!touch.parts.isEmpty()) {
            PacketDistributor.sendToServer(new EraTouchPacket(touch.aim.node().getBlockPos(), touch.aim.part().id,
                    EraWorkspaceView.pieceAt(touch.aim), touch.single, touch.act == EraWorkspace.Act.FRAME, face(touch.aim)));
        } else {
            event.setSwingHand(false);
        }
    }

    /** The pick-block key takes the element of the module aimed at; before the game's own, which needs a block behind it. */
    private static void onPick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || mc.gameMode == null || player.isSpectator()
                || mc.hitResult instanceof EntityHitResult || !EraNodeBlockEntity.any(mc.level)) return;
        EraHits.Pick aim = EraPlacement.aim(mc.level, player);
        if (aim == null || aim.spec() == null) return;
        while (mc.options.keyPickItem.consumeClick()) {
            for (EraCellItem item : EraWorkspace.units(mc.level, List.of(aim.part()), true).keySet()) pick(mc.gameMode, player, new ItemStack(item));
        }
    }

    private static void pick(MultiPlayerGameMode mode, LocalPlayer player, ItemStack stack) {
        Inventory inventory = player.getInventory();
        if (player.getAbilities().instabuild) {
            EraStockBar.copied(player, stack);
            inventory.setPickedItem(stack);
            mode.handleCreativeModeItemAdd(player.getMainHandItem(), 36 + inventory.selected);
            return;
        }
        int slot = inventory.findSlotMatchingItem(stack);
        if (slot < 0) player.displayClientMessage(Component.translatable("item.modernarsenal.era.none", stack.getHoverName()), true);
        else if (Inventory.isHotbarSlot(slot)) inventory.selected = slot;
        else mode.handlePickItem(slot);
    }

    /** The side of the part the player looks at, as the part itself is turned. */
    private static Direction face(EraHits.Pick aim) {
        Vec3 n = aim.localNormal();
        Vector3f own = aim.part().rotation.transformInverse(new Vector3f((float) n.x, (float) n.y, (float) n.z));
        return Direction.getNearest(own.x, own.y, own.z);
    }

    private static void renderHud(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (shown == null || mc.player == null || mc.level == null || mc.screen != null) return;
        boolean take = shown.act == EraWorkspace.Act.TAKE;
        List<Component> lines = switch (shown.act) {
            case FILL, TAKE -> shown.parts.isEmpty()
                    ? List.of(Component.translatable("item.modernarsenal.era.nothing." + (take ? "take" : "fill")).withStyle(ChatFormatting.GRAY))
                    : amounts(mc.player, shown.parts, take);
            case PAINT -> List.of();
            case STRIP -> List.of(Component.translatable("item.modernarsenal.era.strip"));
            case FRAME -> List.of(Component.translatable("item.modernarsenal.era.frame." + (shown.parts.getFirst().apart ? "join" : "apart")));
        };
        int y = graphics.guiHeight() / 2 + 14;
        for (Component line : lines) {
            graphics.drawCenteredString(mc.font, line, graphics.guiWidth() / 2, y, 0xFFFFFF);
            y += mc.font.lineHeight + 1;
        }
    }

    /** The elements that filling the parts takes or, with {@code take}, that emptying them gives, a line for each kind. */
    static List<Component> amounts(Player player, List<EraPart> parts, boolean take) {
        List<Component> lines = new ArrayList<>();
        EraWorkspace.units(player.level(), parts, take).forEach((item, units) -> {
            Component name = item.getDescription();
            if (take) {
                lines.add(Component.translatable("item.modernarsenal.era.gives", EraStock.text(units), name).withStyle(ChatFormatting.GREEN));
            } else if (player.getAbilities().instabuild) {
                lines.add(Component.translatable("item.modernarsenal.era.free", EraStock.text(units), name).withStyle(ChatFormatting.GREEN));
            } else {
                int have = EraStock.have(player, s -> s.is(item), item.preset());
                lines.add(Component.translatable("item.modernarsenal.era.takes", EraStock.text(units), name, EraStock.text(have))
                        .withStyle(units > have ? ChatFormatting.RED : ChatFormatting.GREEN));
            }
        });
        return lines;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        shown = touch();
        if (shown == null || shown.parts.isEmpty()) return;
        int colour = switch (shown.act) {
            case TAKE, STRIP -> REMOVE;
            case FILL -> REFILL;
            case PAINT, FRAME -> PAINT;
        };
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        BufferBuilder quads = Lines.begin();
        for (EraPart part : shown.parts) outline(ps.last().pose(), quads, shown.aim.node(), part, THICK, colour);
        ps.popPose();
        Lines.draw(quads);
    }

    /** The twelve edges of a part, in the world. */
    static void outline(Matrix4f m, BufferBuilder quads, EraNodeBlockEntity node, EraPart part, float thick, int colour) {
        @Nullable Level level = node.getLevel();
        if (level == null) return;
        Vector3f[] local = part.shape(EraPreset.spec(level.registryAccess(), part)).corners();
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) c[i] = node.toWorld(new Vec3(local[i].x, local[i].y, local[i].z));
        for (int i = 0; i < 4; i++) {
            Lines.segment(m, quads, c[i], c[(i + 1) % 4], thick, colour);
            Lines.segment(m, quads, c[i + 4], c[(i + 1) % 4 + 4], thick, colour);
            Lines.segment(m, quads, c[i], c[i + 4], thick, colour);
        }
    }

    private ArmorClient() {}
}
