package dev.modernarsenal.compat.distanthorizons;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeApplyShaderRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * While the thermal view is on, the far terrain of DH, lit by DH itself, is dimmed to the cold of the near world. The
 * finished picture is dimmed, before it goes onto the screen: DH's own brightness setting is baked into the terrain,
 * so changing it makes DH build all of it anew.
 */
final class DhThermal {

    /** Near the brightness the thermal lightmap gives a cold surface in daylight. */
    private static final float FAR_BRIGHTNESS = 0.2F;

    private static int framebuffer;

    static void init() {
        DhApi.events.bind(DhApiBeforeApplyShaderRenderEvent.class, new DhApiBeforeApplyShaderRenderEvent() {
            @Override
            public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
                if (!ThermalView.active() || DhApi.Delayed.renderProxy == null) return;
                DhApiResult<Integer> picture = DhApi.Delayed.renderProxy.getDhColorTextureGlId();
                if (picture.success && picture.payload != null && picture.payload > 0) DhPass.draw(() -> dim(picture.payload));
            }
        });
    }

    private static void dim(int picture) {
        if (framebuffer == 0) framebuffer = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, picture, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return;
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        float[] tint = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        quad.addVertex(-1, -1, 0).setColor(FAR_BRIGHTNESS, FAR_BRIGHTNESS, FAR_BRIGHTNESS, 1);
        quad.addVertex(1, -1, 0).setColor(FAR_BRIGHTNESS, FAR_BRIGHTNESS, FAR_BRIGHTNESS, 1);
        quad.addVertex(1, 1, 0).setColor(FAR_BRIGHTNESS, FAR_BRIGHTNESS, FAR_BRIGHTNESS, 1);
        quad.addVertex(-1, 1, 0).setColor(FAR_BRIGHTNESS, FAR_BRIGHTNESS, FAR_BRIGHTNESS, 1);
        GL11.glEnable(GL11.GL_BLEND);
        // the picture times the quad's colour, its alpha as it was
        GL14.glBlendFuncSeparate(GL11.GL_ZERO, GL11.GL_SRC_COLOR, GL11.GL_ZERO, GL11.GL_ONE);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection, sorting);
        RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
    }

    private DhThermal() {}
}
