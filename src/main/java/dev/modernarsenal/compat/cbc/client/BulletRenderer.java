package dev.modernarsenal.compat.cbc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * A plain (not tracer) machine gun bullet as a small copper slug along its flight, instead of CBC's grey
 * camera-facing sprite. Tracers stay CBC's.
 */
public final class BulletRenderer {

    private static final RenderType COPPER =
            RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/block/copper_block.png"));
    private static final float HALF_WIDTH = 0.03F;
    private static final float LENGTH = 0.2F;

    public static void render(AbstractAutocannonProjectile bullet, float partialTick, PoseStack poses,
                              MultiBufferSource buffers, int light) {
        Vec3 motion = bullet.getDeltaMovement();
        if (motion.lengthSqr() < 1.0e-6) motion = new Vec3(0, 0, -1);
        Vector3f dir = new Vector3f((float) motion.x, (float) motion.y, (float) motion.z).normalize();
        poses.pushPose();
        poses.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), dir));
        box(buffers.getBuffer(COPPER), poses.last().pose(), poses.last().normal(), light);
        poses.popPose();
    }

    private static void box(VertexConsumer vc, Matrix4f m, Matrix3f n, int light) {
        float w = HALF_WIDTH;
        float z0 = -LENGTH / 2;
        float z1 = LENGTH / 2;
        // nose and base
        quad(vc, m, n, light, 0, 0, 1, -w, -w, z1, w, -w, z1, w, w, z1, -w, w, z1);
        quad(vc, m, n, light, 0, 0, -1, -w, w, z0, w, w, z0, w, -w, z0, -w, -w, z0);
        // sides
        quad(vc, m, n, light, 1, 0, 0, w, -w, z0, w, w, z0, w, w, z1, w, -w, z1);
        quad(vc, m, n, light, -1, 0, 0, -w, -w, z1, -w, w, z1, -w, w, z0, -w, -w, z0);
        quad(vc, m, n, light, 0, 1, 0, -w, w, z1, w, w, z1, w, w, z0, -w, w, z0);
        quad(vc, m, n, light, 0, -1, 0, -w, -w, z0, w, -w, z0, w, -w, z1, -w, -w, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, float nx, float ny, float nz,
                             float... xyz) {
        Vector3f normal = n.transform(new Vector3f(nx, ny, nz));
        float[][] uv = {{0, 0}, {0.25F, 0}, {0.25F, 0.25F}, {0, 0.25F}};
        for (int i = 0; i < 4; i++) {
            vc.addVertex(m, xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2])
                    .setColor(255, 255, 255, 255)
                    .setUv(uv[i][0], uv[i][1])
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(normal.x, normal.y, normal.z);
        }
    }

    private BulletRenderer() {}
}
