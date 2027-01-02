package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.client.OffsetPick;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.optics.item.OpticsConnectorItem;
import com.verr1.synaxis.foundation.camera.client.ClientCameraManager;
import com.verr1.synaxis.foundation.input.ClientControlChairManager;
import dev.modernarsenal.optics.block.Readiness;
import dev.modernarsenal.weapons.navy.MonitorAsk;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.EventPriority;
import org.lwjgl.glfw.GLFW;
import dev.modernarsenal.weapons.navy.MonitorBlock;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity.Kind;
import dev.modernarsenal.weapons.navy.MonitorTerrain;
import dev.modernarsenal.weapons.navy.MonitorView;
import dev.modernarsenal.weapons.navy.Navy;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30C;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The pictures on the glass of monitors, each drawn to a texture ahead of the world while it is looked at, and the touches of them. */
public final class Monitors {

    /** The shorter side of a screen of one block, in units of the picture; a larger one has more of them, but not in proportion. */
    private static final int SIZE = 168, HAND_WIDE = 322, HAND_HIGH = 210, CORNER = 22, SHARP = 4, MOST_PIXELS = 1536;
    private static final long REDRAW = 40, ZOOMING = 15, UNSEEN = 500, SILENT = 3000;
    /** How far the glass is worked from, blocks; ticks between pulls of a held trigger; the width of a hint. */
    private static final int REACH = 7, AGAIN = 4, HINT = 200;
    /** Parts of blocks this near the glass do not cover it. */
    private static final double CASING = 0.15;
    /** The monitor in Ponder, which hears no real station. */
    private static final BlockPos SAMPLE = new BlockPos(0, -4096, 0);

    private static final Map<BlockPos, Shown> SHOWN = new HashMap<>();
    /** The button has not been let go since a touch. */
    private static boolean held;
    private static Shown firing;
    /** The glass whose map is held by the wheel, with where it was last pointed at. */
    private static Look grabbed;
    private static boolean dragged;
    /** The crosshair may shake this much, units of the picture, and the press is still a click. */
    private static final double SLIP = 3;
    /** The picture on the tablet in hand, of its own shape, and of which monitor. */
    private static Shown hand;
    private static BlockPos handOf;

    private static final class Shown {

        private final Console console;
        private final Glass glass = new Glass();
        private final ResourceLocation id;
        private int wide = 1, high = 1;
        /** Units of a picture that is not of a screen of blocks, 0 for one that is. */
        private int fixedWide, fixedHigh;
        private long said, seen, drawn;

        private Shown(BlockPos monitor) {
            console = new Console(GROUNDS.computeIfAbsent(monitor, at -> new Ground()));
            id = ModernArsenal.id("monitor/" + Long.toHexString(monitor.asLong()));
        }

        private Shown(Ground ground) {
            console = new Console(ground);
            console.corner = CORNER;
            id = ModernArsenal.id("monitor/tablet");
            fixedWide = HAND_WIDE;
            fixedHigh = HAND_HIGH;
        }

        /** Units of the picture along a side of so many blocks. */
        private int units(int blocks) {
            return Math.round((blocks - 2 * MonitorRenderer.FRAME) / (1 - 2 * MonitorRenderer.FRAME) * SIZE / (float) Math.sqrt(Math.min(wide, high)));
        }

        private int width() {
            return fixedWide > 0 ? fixedWide : units(wide);
        }

        private int height() {
            return fixedHigh > 0 ? fixedHigh : units(high);
        }
    }

    /** The drawn picture as a texture, with smaller copies for looking from afar. */
    private static final class Glass extends AbstractTexture {

        private final TextureTarget target = new TextureTarget(16, 16, false, Minecraft.ON_OSX);

        @Override
        public void load(ResourceManager resources) {}

        @Override
        public int getId() {
            return target.getColorTextureId();
        }

        @Override
        public void setFilter(boolean blur, boolean mipmap) {
            bind();
            GlStateManager._texParameter(GL30C.GL_TEXTURE_2D, GL30C.GL_TEXTURE_MIN_FILTER, GL30C.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._texParameter(GL30C.GL_TEXTURE_2D, GL30C.GL_TEXTURE_MAG_FILTER, GL30C.GL_LINEAR);
        }

        @Override
        public void close() {
            target.destroyBuffers();
        }
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(Monitors::onFrame);
        NeoForge.EVENT_BUS.addListener(HeldTablet::onRenderHand);
        NeoForge.EVENT_BUS.addListener(Monitors::onTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Monitors::onUse);
        // ahead of the control chair, which takes the wheel for its bindings
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Monitors::onScroll);
    }

    /**
     * The land of every monitor heard of in this world. It outlives the picture: a pause or a stall silences the
     * monitor, and the server sends a listener only what is new.
     */
    private static final Map<BlockPos, Ground> GROUNDS = new HashMap<>();
    private static Level groundsOf;

    public static void show(MonitorView view) {
        if (Minecraft.getInstance().level != groundsOf) {
            GROUNDS.clear();
            groundsOf = Minecraft.getInstance().level;
        }
        Shown shown = SHOWN.computeIfAbsent(view.pos(), Shown::new);
        shown.console.view(view);
        shown.console.ground.dress(view.ground().lenses());
        shown.console.ground.remember(view.ground(), view.range());
        shown.said = System.currentTimeMillis();
        if (Minecraft.getInstance().screen instanceof MonitorScreen screen) screen.update(view);
    }

    /** The picture for a tablet linked to the monitor at {@code link}, null while nothing comes from it. */
    static ResourceLocation held(BlockPos link) {
        Minecraft mc = Minecraft.getInstance();
        Shown glass = SHOWN.get(link);
        BlockPos of = link;
        // the screen may have grown since: the link then leads to its main block
        if (glass == null && mc.level.getBlockEntity(link) instanceof MonitorBlockEntity monitor) glass = SHOWN.get(of = monitor.mainPos());
        if (glass == null) return null;
        if (hand == null || !of.equals(handOf)) {
            drop();
            hand = new Shown(glass.console.ground);
            handOf = of.immutable();
        }
        hand.console.view(glass.console.view());
        hand.seen = System.currentTimeMillis();
        return hand.drawn == 0 ? null : hand.id;
    }

    private static void drop() {
        if (hand == null) return;
        if (hand.drawn != 0) Minecraft.getInstance().getTextureManager().release(hand.id);
        hand.glass.close();
        hand.console.picture.close();
        hand = null;
    }

    public static void map(MonitorTerrain terrain) {
        Shown shown = SHOWN.get(terrain.pos());
        if (shown != null) shown.console.ground.take(terrain);
    }

    /** The window of a tablet. */
    public static void open(BlockPos monitor) {
        Shown shown = SHOWN.get(monitor);
        if (shown != null) Minecraft.getInstance().setScreen(new MonitorScreen(shown.console));
    }

    static boolean heard(BlockPos monitor) {
        return SHOWN.containsKey(monitor);
    }

    /** The picture of a monitor's screen, null while nothing comes from the server. */
    static ResourceLocation texture(MonitorBlockEntity monitor) {
        BlockPos main = SAMPLE;
        if (monitor.getLevel() instanceof ClientLevel) main = monitor.mainPos();
        else {
            boolean first = !SHOWN.containsKey(SAMPLE);
            show(sample());
            if (first) map(sampleLand());
        }
        Shown shown = SHOWN.get(main);
        if (shown == null) return null;
        shown.wide = monitor.wide();
        shown.high = monitor.high();
        shown.seen = System.currentTimeMillis();
        return shown.drawn == 0 ? null : shown.id;
    }

    /** For Ponder: an aircraft the guns are laid on, a ship, a submarine a ping has found and a strange radar. */
    private static MonitorView sample() {
        return new MonitorView(SAMPLE, 40, 1000, true, MonitorBlockEntity.Filter.ALL, false, 0, 1, null, 1, new MonitorView.Ground(0, 0, true, true, false, 0, 0, List.of(), List.of()), List.of(new MonitorView.Arms(0, SAMPLE, "1", true, false, false, false, true, 0,
                List.of(new MonitorView.Weapon("", "block.modernarsenal.atgm_tube_spike_er", 1, true, MonitorView.Role.OTHER, Readiness.READY, 0)))), List.of(
                new MonitorView.Source(MonitorView.Station.SEARCH, true, 0, 0, false, null), new MonitorView.Source(MonitorView.Station.TRACK, true, 0, 0, false, null),
                new MonitorView.Source(MonitorView.Station.SONAR, true, 0, 0, false, null)), List.of(
                new MonitorView.Mark(1, Kind.AIR, false, 28, 780, 120, 46, -1, 1, 0),
                new MonitorView.Mark(2, Kind.SHIP, false, -48, 610, 0, 9, -1, 1, 0),
                new MonitorView.Mark(3, Kind.SUBMARINE, false, 130, 260, 0, -1, 14, 1, 0),
                new MonitorView.Mark(4, Kind.SEARCH, false, -110, -1, 0, -1, -1, 0.6f, 0)));
    }

    /** A coast with hills, a cell for eight blocks. */
    private static MonitorTerrain sampleLand() {
        int side = 1 << MonitorTerrain.SIDE, reach = 1200 >> MonitorTerrain.CELL + MonitorTerrain.SIDE;
        List<MonitorTerrain.Tile> tiles = new ArrayList<>();
        for (int x = -reach; x < reach; x++) for (int z = -reach; z < reach; z++) {
            byte[] colours = new byte[side * side];
            for (int i = 0; i < colours.length; i++) {
                double a = (x * side + (i & side - 1 & ~3)) / 90.0, b = (z * side + (i >> MonitorTerrain.SIDE & ~3)) / 90.0;
                double rise = height(a, b), slope = rise - height(a, b - 0.05);
                MapColor colour = rise < 0 ? MapColor.WATER : rise < 0.12 ? MapColor.SAND : rise < 0.9 ? MapColor.GRASS : rise < 1.5 ? MapColor.PLANT : MapColor.STONE;
                double lit = rise < 0 ? rise + 0.5 : slope * 20;
                colours[i] = colour.getPackedId(lit > 0.3 ? MapColor.Brightness.HIGH : lit < -0.3 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL);
            }
            byte[] flags = new byte[side * side];
            Arrays.fill(flags, (byte) MonitorTerrain.DAY);
            tiles.add(new MonitorTerrain.Tile(ChunkPos.asLong(x, z), colours, flags, new byte[colours.length], new byte[colours.length]));
        }
        return new MonitorTerrain(SAMPLE, 0, false, List.of(""), tiles);
    }

    private static double height(double x, double z) {
        return Math.sin(x * 0.9 + 0.6 * Math.sin(z)) + 0.7 * Math.sin(z * 1.1 - x * 0.4) + 0.25 * Math.sin(x * 3.1 + z * 2.3) + 0.3;
    }

    // --- touching ---

    /** The glass the crosshair is on, the point of its picture and how far that is. */
    private record Look(Shown shown, BlockPos main, double[] at) {

        private Console.Touch touch() {
            return shown.console.at(at[0], at[1]);
        }
    }

    /** From as far as its keys can still be told apart, further than a hand reaches: the operator sits. Null off the glass. */
    private static Look look() {
        Minecraft mc = Minecraft.getInstance();
        if (SHOWN.isEmpty() || mc.level == null || mc.player == null || mc.screen != null || SightSession.active()
                || !OpticsConnectorItem.held(mc.player).isEmpty() || mc.player.getMainHandItem().is(Navy.TABLET.get())) return null;
        // the glass itself is looked for: of a tilted screen it reaches out of the cells the game's own pick tries
        Look best = null;
        for (Map.Entry<BlockPos, Shown> entry : SHOWN.entrySet()) {
            if (entry.getValue().console.view() == null || !(mc.level.getBlockEntity(entry.getKey()) instanceof MonitorBlockEntity monitor)
                    || !monitor.mainPos().equals(entry.getKey())) continue;
            double[] at = pointed(monitor, entry.getValue());
            if (at != null && at[2] <= REACH && (best == null || at[2] < best.at[2])) best = new Look(entry.getValue(), entry.getKey(), at);
        }
        return best == null || covered(mc, best) ? null : best;
    }

    /** Whether something stands between the eye and the glass. */
    private static boolean covered(Minecraft mc, Look look) {
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Vec3 eye = mc.player.getEyePosition(pt);
        double free = look.at[2] - CASING;
        if (mc.hitResult instanceof EntityHitResult hit && hit.getLocation().distanceTo(eye) < free) return true;
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(view(mc.player, pt).scale(look.at[2])), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && OffsetPick.inWorld(mc.level, hit.getLocation(), pt).distanceTo(eye) < free
                && !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof MonitorBlockEntity own && own.mainPos().equals(look.main));
    }

    /** The wheel pressed on the glass takes hold of the map, which then follows the crosshair. */
    public static boolean grab() {
        if (grabbed != null) return true;
        grabbed = look();
        dragged = false;
        return grabbed != null;
    }

    private static void drag() {
        Minecraft mc = Minecraft.getInstance();
        boolean down = mc.options.keyPickItem.isDown() || GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
        if (!down || mc.screen != null || mc.level == null
                || !(mc.level.getBlockEntity(grabbed.main) instanceof MonitorBlockEntity monitor)) {
            // a click that moved nothing brings the own vehicle back to the middle
            if (!dragged && mc.screen == null) grabbed.shown.console.centre();
            grabbed = null;
            return;
        }
        double[] at = pointed(monitor, grabbed.shown);
        if (at == null) return;
        double dx = at[0] - grabbed.at[0], dy = at[1] - grabbed.at[1];
        if (!dragged && Math.hypot(dx, dy) < SLIP) return;
        dragged = true;
        grabbed.shown.console.pan(dx, dy);
        grabbed = new Look(grabbed.shown, grabbed.main, at);
    }

    /** A right click on the glass. It counts once however long it is held, but for the trigger, which stays pulled. */
    public static boolean touch() {
        if (held) return false;
        Look look = look();
        Console.Touch touch = look == null ? null : look.touch();
        if (touch == null) return false;
        held = true;
        if (!look.shown.console.turn(touch)) {
            if (touch.act() == null) Minecraft.getInstance().setScreen(new MonitorScreen(look.shown.console));
            else look.shown.console.send(touch);
        }
        if (touch.act() == MonitorAsk.Act.FIRE) firing = look.shown;
        click();
        return true;
    }

    /** The crosshair may leave the key of the trigger on a rocking deck: only the button lets go. */
    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        // in a control chair the mouse does not reach the key bindings
        boolean down = mc.options.keyUse.isDown() || GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (!down || mc.screen != null || mc.level == null) {
            held = false;
            firing = null;
        } else if (firing != null && mc.level.getGameTime() % AGAIN == 0) firing.console.send(new Console.Touch(MonitorAsk.Act.FIRE, 0, "fire"));
    }

    /** Where the game's own pick misses the glass: out of the hand's reach and past the cells of a tilted screen. */
    private static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.isPickBlock() && grab()) {
            event.setCanceled(true);
            return;
        }
        if (!event.isUseItem() || mc.player.isShiftKeyDown() || mc.player.getMainHandItem().is(OffsetFeature.ADJUSTER.get())
                || mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof MonitorBlock
                || look() == null) return;
        touch();
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (event.getScrollDeltaY() == 0 || Screen.hasShiftDown() || Screen.hasControlDown() || Screen.hasAltDown()) return;
        Look look = look();
        if (look == null) return;
        look.shown.console.send(new Console.Touch(MonitorAsk.Act.ZOOM, event.getScrollDeltaY() > 0 ? -1 : 1, "fit"));
        event.setCanceled(true);
    }

    /** Under the crosshair: what a click does. */
    public static void renderHud(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Look look = mc.options.hideGui ? null : look();
        Console.Touch touch = look == null ? null : look.touch();
        if (touch == null) return;
        List<FormattedCharSequence> lines = mc.font.split(look.shown.console.tell(touch), HINT);
        int wide = lines.stream().mapToInt(mc.font::width).max().orElse(0), x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 14;
        g.fill(x - wide / 2 - 3, y - 2, x + wide / 2 + 3, y + lines.size() * 10, 0xA0000000);
        for (FormattedCharSequence line : lines) {
            g.drawCenteredString(mc.font, line, x, y, 0xFFCDF5E6);
            y += 10;
        }
    }

    static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.15f));
    }

    /** Where on the picture the crosshair is and how many blocks away, null past the glass. */
    private static double[] pointed(MonitorBlockEntity monitor, Shown shown) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == null) return null;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Vec3 eye = mc.getCameraEntity().getEyePosition(pt), end = eye.add(view(mc.getCameraEntity(), pt));
        if (Sable.HELPER.getContaining(monitor.getLevel(), monitor.getBlockPos()) instanceof ClientSubLevel body) {
            Pose3dc pose = body.renderPose(pt);
            eye = pose.transformPositionInverse(eye);
            end = pose.transformPositionInverse(end);
        }
        Quaternionf back = new Quaternionf(monitor.turn(pt)).rotateY((float) Math.toRadians(180 - monitor.facing().toYRot())).conjugate();
        Vector3f from = back.transform(monitor.centerLocal(pt).vectorTo(eye).toVector3f()), to = back.transform(monitor.centerLocal(pt).vectorTo(end).toVector3f());
        float glass = MonitorRenderer.GLASS - 0.5f, step = to.z - from.z;
        if (step >= -1e-4f || from.z <= glass) return null;
        float t = (glass - from.z) / step;
        double across = monitor.cellX() + 0.5 + from.x + (to.x - from.x) * t, up = monitor.cellY() + 0.5 + from.y + (to.y - from.y) * t;
        double u = (across - MonitorRenderer.FRAME) / (monitor.wide() - 2 * MonitorRenderer.FRAME), v = (up - MonitorRenderer.FRAME) / (monitor.high() - 2 * MonitorRenderer.FRAME);
        return u < 0 || u > 1 || v < 0 || v > 1 ? null : new double[]{u * shown.width(), (1 - v) * shown.height(), t};
    }

    /** Where the crosshair points, as the game picks it: a control chair turns the view apart from the head. */
    private static Vec3 view(Entity who, float pt) {
        return ClientCameraManager.pickViewVector(pt).or(() -> ClientControlChairManager.pickViewVector(who, pt)).orElseGet(() -> who.getViewVector(pt));
    }

    // --- drawing ---

    private static void onFrame(RenderFrameEvent.Pre event) {
        if (grabbed != null) drag();
        if (SHOWN.isEmpty() && hand == null) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        SHOWN.values().removeIf(shown -> {
            if (mc.level != null && now - shown.said <= SILENT) return false;
            // its picture of the land goes, the land is kept
            if (hand != null && hand.console.ground == shown.console.ground) drop();
            shown.console.picture.close();
            if (shown.drawn != 0) mc.getTextureManager().release(shown.id);
            shown.glass.close();
            return true;
        });
        Look look = look();
        for (Map.Entry<BlockPos, Shown> entry : SHOWN.entrySet()) {
            Shown shown = entry.getValue();
            if (now - shown.seen > UNSEEN || now - shown.drawn < (shown.console.zooms() ? ZOOMING : REDRAW)) continue;
            if (shown.drawn == 0) mc.getTextureManager().register(shown.id, shown.glass);
            shown.drawn = now;
            draw(mc, shown, look != null && look.shown == shown ? look.at : null);
        }
        if (hand != null && now - hand.seen <= UNSEEN && now - hand.drawn >= (hand.console.zooms() ? ZOOMING : REDRAW)) {
            if (hand.drawn == 0) mc.getTextureManager().register(hand.id, hand.glass);
            hand.drawn = now;
            draw(mc, hand, null);
        }
    }

    private static void draw(Minecraft mc, Shown shown, double[] at) {
        TextureTarget target = shown.glass.target;
        int wide = shown.width(), high = shown.height();
        float sharp = Math.min(SHARP, MOST_PIXELS / (float) Math.max(wide, high));
        int pixelsWide = Math.round(wide * sharp), pixelsHigh = Math.round(high * sharp);
        if (target.width != pixelsWide || target.height != pixelsHigh) {
            target.resize(pixelsWide, pixelsHigh, Minecraft.ON_OSX);
        }
        target.setClearColor(0, 0, 0, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, wide, high, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.identity().translate(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        FogRenderer.setupNoFog();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        g.drawManaged(() -> shown.console.draw(g, wide, high, at == null ? -9 : at[0], at == null ? -9 : at[1], false));
        g.flush();
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.bindTexture(target.getColorTextureId());
        GL30C.glGenerateMipmap(GL30C.GL_TEXTURE_2D);
    }

    private Monitors() {}
}
