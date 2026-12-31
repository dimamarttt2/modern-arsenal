package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.navy.RadarView;
import dev.modernarsenal.weapons.navy.SonarBlockEntity;
import dev.modernarsenal.weapons.navy.SonarView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL30C;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What monitors show: one picture for each station watched, drawn to a texture ahead of the world. */
public final class Monitors {

    /** The picture's side in its own units and in pixels. */
    private static final int SIZE = 168, PIXELS = 4 * SIZE;
    private static final long REDRAW = 40, UNSEEN = 500, SILENT = 3000;
    /** The station of the monitor in Ponder, which hears no real one. */
    private static final BlockPos SAMPLE = new BlockPos(0, -4096, 0);

    private static final Map<BlockPos, Shown> SHOWN = new HashMap<>();

    private static final class Shown {

        private Picture picture;
        private final Screen screen = new Screen();
        private final ResourceLocation id;
        private long said, seen, drawn;

        private Shown(BlockPos station) {
            id = ModernArsenal.id("monitor/" + Long.toHexString(station.asLong()));
        }
    }

    /** The drawn picture as a texture, with smaller copies for looking from afar. */
    private static final class Screen extends AbstractTexture {

        private final TextureTarget target = new TextureTarget(PIXELS, PIXELS, false, Minecraft.ON_OSX);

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

    public static void show(SonarView view) {
        sonar(view.pos(), view);
        SonarScreen.show(view);
    }

    public static void show(RadarView view) {
        Shown shown = SHOWN.computeIfAbsent(view.pos(), Shown::new);
        if (!(shown.picture instanceof RadarPicture)) shown.picture = new RadarPicture();
        RadarPicture picture = (RadarPicture) shown.picture;
        picture.view(view);
        picture.fit();
        shown.said = System.currentTimeMillis();
        RadarScreen.show(view);
    }

    private static void sonar(BlockPos pos, SonarView view) {
        Shown shown = SHOWN.computeIfAbsent(pos, Shown::new);
        if (!(shown.picture instanceof SonarPicture)) shown.picture = new SonarPicture();
        ((SonarPicture) shown.picture).view(view);
        shown.said = System.currentTimeMillis();
    }

    /** The picture of a station, null while nothing comes from it. */
    static ResourceLocation texture(BlockPos station) {
        Shown shown = station == null ? null : SHOWN.get(station);
        if (shown == null) return null;
        shown.seen = System.currentTimeMillis();
        return shown.drawn == 0 ? null : shown.id;
    }

    /** For Ponder: a ship heard to the right and a submarine a ping has found. */
    static ResourceLocation sample() {
        sonar(SAMPLE, new SonarView(SAMPLE, false, true, 0, 40, List.of(
                new SonarView.Mark(1, SonarBlockEntity.Kind.SHIP, 62, 0.8f, 0, -1, -1, -1),
                new SonarView.Mark(2, SonarBlockEntity.Kind.SUBMARINE, -35, 0.6f, -35, 190, 14, 20))));
        return texture(SAMPLE);
    }

    private static void onFrame(RenderFrameEvent.Pre event) {
        if (SHOWN.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        SHOWN.values().removeIf(shown -> {
            if (mc.level != null && now - shown.said <= SILENT) return false;
            if (shown.drawn != 0) mc.getTextureManager().release(shown.id);
            shown.screen.close();
            return true;
        });
        for (Shown shown : SHOWN.values()) {
            if (now - shown.seen > UNSEEN || now - shown.drawn < REDRAW) continue;
            if (shown.drawn == 0) mc.getTextureManager().register(shown.id, shown.screen);
            shown.drawn = now;
            draw(mc, shown);
        }
    }

    private static void draw(Minecraft mc, Shown shown) {
        TextureTarget target = shown.screen.target;
        target.setClearColor(0, 0, 0, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, SIZE, SIZE, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.identity().translate(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        FogRenderer.setupNoFog();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        g.drawManaged(() -> page(g, mc.font, shown.picture));
        g.flush();
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.bindTexture(target.getColorTextureId());
        GL30C.glGenerateMipmap(GL30C.GL_TEXTURE_2D);
    }

    /** The name on top, the scope, and the first two contacts in words. */
    private static void page(GuiGraphics g, Font font, Picture picture) {
        g.fill(0, 0, SIZE, SIZE, picture.back() | 0xFF000000);
        g.drawCenteredString(font, picture.title(), SIZE / 2, 3, picture.text());
        picture.draw(g, SIZE / 2, 85, 60);
        int y = 148;
        for (Picture.Line line : picture.lines().stream().limit(2).toList()) {
            g.drawString(font, font.split(line.text(), SIZE - 8).getFirst(), 4, y, line.colour(), false);
            y += 10;
        }
    }

    private Monitors() {}
}
