package dev.modernarsenal.compat.distanthorizons;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Shells past the loaded terrain drawn as their own models inside Distant Horizons' pass, over its terrain's depth
 * and under its fog: drawn by the world renderer they do not show there. Drawn before DH sets up its generic objects,
 * with the GL state DH holds saved around them and the world renderer's state caches reset both ways.
 */
final class DhShells {

    /** DH draws its generic objects twice a frame (with and without SSAO): the shells go into the first. */
    private static long drawnFrame = -1;

    static void init() {
        FarShellsClient.setFarPass(true);
        DhApi.events.bind(DhApiBeforeGenericRenderSetupEvent.class, new DhApiBeforeGenericRenderSetupEvent() {
            @Override
            public void beforeSetup(DhApiEventParam<DhApiRenderParam> event) {
                draw(event.value);
            }
        });
    }

    private static void draw(DhApiRenderParam param) {
        long frame = Minecraft.getInstance().getFrameTimeNs();
        if (frame == drawnFrame) return;
        drawnFrame = frame;
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        resetCaches();
        // a perspective's -1 sits in its bottom row: there in DH's array order means row-major
        boolean rowMajor = Math.abs(param.dhProjectionMatrix.m32 + 1) < 1e-3;
        FarShellsClient.drawBeyond(matrix(param.dhProjectionMatrix, rowMajor), matrix(param.dhModelViewMatrix, rowMajor));
        resetCaches();
        GL20.glUseProgram(program);
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
        GL13.glActiveTexture(activeTexture);
        set(GL11.GL_DEPTH_TEST, depthTest);
        set(GL11.GL_CULL_FACE, cull);
        set(GL11.GL_BLEND, blend);
        GL11.glDepthFunc(depthFunc);
        GL11.glDepthMask(depthMask);
    }

    /** The world renderer caches what it bound; DH binds behind its back. */
    private static void resetCaches() {
        GameRenderer.getPositionShader().clear();
        BufferUploader.invalidate();
        for (int unit = 2; unit >= 0; unit--) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
            GlStateManager._bindTexture(0);
        }
    }

    private static void set(int cap, boolean on) {
        if (on) GL11.glEnable(cap);
        else GL11.glDisable(cap);
    }

    private static Matrix4f matrix(DhApiMat4f m, boolean rowMajor) {
        Matrix4f matrix = new Matrix4f().set(m.getValuesAsArray());
        return rowMajor ? matrix.transpose() : matrix;
    }

    private DhShells() {}
}
