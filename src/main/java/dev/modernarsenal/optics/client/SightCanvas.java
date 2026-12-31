package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30C;
import org.slf4j.Logger;

/**
 * A layer as large as the screen with several samples in a pixel: thin slanted strokes come out smooth and strips
 * thinner than a pixel do not break up. What is drawn between {@link #begin} and {@link #end} goes there.
 */
final class SightCanvas {

    private static final Logger LOG = LogUtils.getLogger();
    private static final int SAMPLES = 8;

    private static RenderTarget resolved;
    private static int buffer, colour, previous;
    private static boolean broken;

    /** False when the layer cannot be had: the sight is then drawn straight on the screen. */
    static boolean begin() {
        RenderTarget screen = Minecraft.getInstance().getMainRenderTarget();
        if (broken || screen.width <= 0 || screen.height <= 0) return false;
        previous = GL30C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        if (resolved == null || resolved.width != screen.width || resolved.height != screen.height) create(screen.width, screen.height);
        if (broken) {
            bind(previous);
            return false;
        }
        bind(buffer);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.clear(GL30C.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        return true;
    }

    /** Puts the layer on the screen; its colours are already multiplied by their alpha. */
    static void end(GuiGraphics g) {
        int w = resolved.width, h = resolved.height;
        GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, buffer);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, resolved.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL30C.GL_COLOR_BUFFER_BIT, GL30C.GL_NEAREST);
        bind(previous);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, resolved.getColorTextureId());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Matrix4f pose = g.pose().last().pose();
        float x = g.guiWidth(), y = g.guiHeight();
        BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        quad.addVertex(pose, 0, y, 0).setUv(0, 0);
        quad.addVertex(pose, x, y, 0).setUv(1, 0);
        quad.addVertex(pose, x, 0, 0).setUv(1, 1);
        quad.addVertex(pose, 0, 0, 0).setUv(0, 1);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }

    private static void create(int w, int h) {
        if (resolved != null) {
            resolved.destroyBuffers();
            GlStateManager._glDeleteFramebuffers(buffer);
            GlStateManager._glDeleteRenderbuffers(colour);
        }
        resolved = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        buffer = GlStateManager.glGenFramebuffers();
        colour = GlStateManager.glGenRenderbuffers();
        GlStateManager._glBindRenderbuffer(GL30C.GL_RENDERBUFFER, colour);
        GL30C.glRenderbufferStorageMultisample(GL30C.GL_RENDERBUFFER, Math.min(SAMPLES, GL30C.glGetInteger(GL30C.GL_MAX_SAMPLES)), GL30C.GL_RGBA8, w, h);
        GlStateManager._glBindRenderbuffer(GL30C.GL_RENDERBUFFER, 0);
        bind(buffer);
        GlStateManager._glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_RENDERBUFFER, colour);
        int status = GlStateManager.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER);
        if (status == GL30C.GL_FRAMEBUFFER_COMPLETE) return;
        broken = true;
        LOG.warn("No smooth lines in sights: the framebuffer is not complete, status {}", status);
    }

    private static void bind(int framebuffer) {
        GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
    }

    private SightCanvas() {}
}
