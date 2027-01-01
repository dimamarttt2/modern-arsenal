package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity.Kind;
import dev.modernarsenal.weapons.navy.MonitorView;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The pictures on the glass of monitors, each drawn to a texture ahead of the world while it is looked at, and the touches of them. */
public final class Monitors {

    /** The shorter side of a screen of one block, in units of the picture; a larger one has more of them, but not in proportion. */
    private static final int SIZE = 168, SHARP = 4, MOST_PIXELS = 1536;
    private static final long REDRAW = 40, ZOOMING = 15, UNSEEN = 500, SILENT = 3000;
    /** The monitor in Ponder, which hears no real station. */
    private static final BlockPos SAMPLE = new BlockPos(0, -4096, 0);

    private static final Map<BlockPos, Shown> SHOWN = new HashMap<>();

    private static final class Shown {

        private final Console console = new Console();
        private final Glass glass = new Glass();
        private final ResourceLocation id;
        private int wide = 1, high = 1;
        private long said, seen, drawn;

        private Shown(BlockPos monitor) {
            id = ModernArsenal.id("monitor/" + Long.toHexString(monitor.asLong()));
        }

        /** Units of the picture along a side of so many blocks. */
        private int units(int blocks) {
            return Math.round((blocks - 2 * MonitorRenderer.FRAME) / (1 - 2 * MonitorRenderer.FRAME) * SIZE / (float) Math.sqrt(Math.min(wide, high)));
        }

        private int width() {
            return units(wide);
        }

        private int height() {
            return units(high);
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
    }

    public static void show(MonitorView view) {
        Shown shown = SHOWN.computeIfAbsent(view.pos(), Shown::new);
        shown.console.view(view);
        shown.said = System.currentTimeMillis();
        if (Minecraft.getInstance().screen instanceof MonitorScreen screen) screen.update(view);
    }

    /** The picture of a monitor's screen, null while nothing comes from the server. */
    static ResourceLocation texture(MonitorBlockEntity monitor) {
        BlockPos main = SAMPLE;
        if (monitor.getLevel() instanceof ClientLevel) main = monitor.mainPos();
        else show(sample());
        Shown shown = SHOWN.get(main);
        if (shown == null) return null;
        shown.wide = monitor.wide();
        shown.high = monitor.high();
        shown.seen = System.currentTimeMillis();
        return shown.drawn == 0 ? null : shown.id;
    }

    /** For Ponder: an aircraft the guns are laid on, a ship, a submarine a ping has found and a strange radar. */
    private static MonitorView sample() {
        return new MonitorView(SAMPLE, 40, 1000, true, MonitorBlockEntity.Filter.ALL, false, 1, 1, 1, 1, List.of(
                new MonitorView.Source(MonitorView.Station.SEARCH, true, 0, 0, false), new MonitorView.Source(MonitorView.Station.TRACK, true, 0, 0, false),
                new MonitorView.Source(MonitorView.Station.SONAR, true, 0, 0, false)), List.of(
                new MonitorView.Mark(1, Kind.AIR, false, 28, 780, 120, 46, -1, 1, 0),
                new MonitorView.Mark(2, Kind.SHIP, false, -48, 610, 0, 9, -1, 1, 0),
                new MonitorView.Mark(3, Kind.SUBMARINE, false, 130, 260, 0, -1, 14, 1, 0),
                new MonitorView.Mark(4, Kind.SEARCH, false, -110, -1, 0, -1, -1, 0.6f, 0)));
    }

    // --- touching ---

    /** A right click on the glass: on a key or a mark it does what that says, elsewhere it opens the window. */
    public static void touch(MonitorBlockEntity monitor) {
        Shown shown = SHOWN.get(monitor.mainPos());
        if (shown == null) return;
        double[] at = pointed(monitor, shown);
        Console.Touch touch = at == null ? null : shown.console.at(at[0], at[1]);
        if (touch != null && touch.act() != null) shown.console.send(touch);
        else if (touch != null && touch.hint().equals("look")) look(shown.console.view().pos());
        else Minecraft.getInstance().setScreen(new MonitorScreen(shown.console.view()));
        click();
    }

    /** Through the monitor's channels, as through a sight's. */
    static void look(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor)) return;
        mc.setScreen(null);
        SightSession.enter(mc.level, pos, monitor);
    }

    static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.15f));
    }

    /** Where on the picture the crosshair is, null past the glass. */
    private static double[] pointed(MonitorBlockEntity monitor, Shown shown) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == null) return null;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Vec3 eye = mc.getCameraEntity().getEyePosition(pt), end = eye.add(mc.getCameraEntity().getViewVector(pt));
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
        return u < 0 || u > 1 || v < 0 || v > 1 ? null : new double[]{u * shown.width(), (1 - v) * shown.height()};
    }

    // --- drawing ---

    private static void onFrame(RenderFrameEvent.Pre event) {
        if (SHOWN.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        SHOWN.values().removeIf(shown -> {
            if (mc.level != null && now - shown.said <= SILENT) return false;
            if (shown.drawn != 0) mc.getTextureManager().release(shown.id);
            shown.glass.close();
            return true;
        });
        MonitorBlockEntity looked = mc.level != null && mc.screen == null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockEntity(hit.getBlockPos()) instanceof MonitorBlockEntity monitor ? monitor : null;
        for (Map.Entry<BlockPos, Shown> entry : SHOWN.entrySet()) {
            Shown shown = entry.getValue();
            if (now - shown.seen > UNSEEN || now - shown.drawn < (shown.console.zooms() ? ZOOMING : REDRAW)) continue;
            if (shown.drawn == 0) mc.getTextureManager().register(shown.id, shown.glass);
            shown.drawn = now;
            draw(mc, shown, looked != null && looked.mainPos().equals(entry.getKey()) ? pointed(looked, shown) : null);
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
