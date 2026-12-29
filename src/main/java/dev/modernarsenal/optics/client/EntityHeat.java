package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The heat of the living and of what flies, whatever they look like: hot entities are drawn once more over the frame
 * as white silhouettes, armour, held items and all, so a dark mob or a knight in netherite is as hot as a cow. Only
 * the geometry is kept (no texture), added on top with the depth of the first draw.
 */
final class EntityHeat {

    private static final float GLOW = 0.9F;
    /** The operator and anyone this close to the lens are left out, like the own vehicle. */
    private static final double NEAR = 3;

    private static final ByteBufferBuilder BUFFER = new ByteBufferBuilder(1 << 18);

    static void draw(ClientLevel level, Matrix4f modelView, Camera camera, Frustum frustum, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        Vec3 cam = camera.getPosition();
        BufferBuilder quads = new BufferBuilder(BUFFER, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int alpha = Math.round(GLOW * 255);
        Silhouette silhouette = new Silhouette(quads, alpha);
        MultiBufferSource source = type -> keeps(type) ? silhouette : Silhouette.NONE;
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(modelView);
        for (Entity entity : level.entitiesForRendering()) {
            if (!ThermalView.hot(entity) || !dispatcher.shouldRender(entity, frustum, cam.x, cam.y, cam.z)) continue;
            Vec3 at = entity.getPosition(partialTick);
            if (at.distanceToSqr(cam) < NEAR * NEAR) continue;
            dispatcher.render(entity, at.x - cam.x, at.y - cam.y, at.z - cam.z, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()),
                    partialTick, poseStack, source, LightTexture.FULL_BRIGHT);
        }
        MeshData mesh = quads.build();
        if (mesh == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1F, -10F);
        BufferUploader.drawWithShader(mesh);
        RenderSystem.polygonOffset(0F, 0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** Model quads only: no shadows, name tags or lines. */
    private static boolean keeps(RenderType type) {
        String name = type.toString();
        return type.mode() == VertexFormat.Mode.QUADS && !name.contains("shadow") && !name.contains("text");
    }

    /** Takes the positions of the vertices and nothing else, each as white of the glow. */
    private record Silhouette(BufferBuilder quads, int alpha) implements VertexConsumer {

        static final VertexConsumer NONE = new Silhouette(null, 0);

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quads != null) quads.addVertex(x, y, z).setColor(255, 255, 255, alpha);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private EntityHeat() {}
}
