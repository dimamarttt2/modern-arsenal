package dev.modernarsenal.fx.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shapes of added light, drawn into {@code RenderType.lightning()}: flames, flashes, jets and sparks. */
public final class Additive {

    private static final int GLOW_SIDES = 10;

    /** A disc facing the camera, fading out to its rim. */
    public static void glow(VertexConsumer out, PoseStack.Pose pose, Vec3 at, Quaternionf camera, float radius, int color,
                            int alpha) {
        Vector3f right = camera.transform(new Vector3f(1, 0, 0));
        Vector3f up = camera.transform(new Vector3f(0, 1, 0));
        for (int i = 0; i < GLOW_SIDES; i++) {
            quad(out, pose, color, at, alpha, rim(at, right, up, radius, i), 0, rim(at, right, up, radius, i + 1), 0, at, alpha);
        }
    }

    /** A streak from {@code a} to {@code b} turned to the camera, which is at {@code eye}. */
    public static void streak(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 eye, double widthA, double widthB,
                              int color, int alphaA, int alphaB) {
        Vec3 side = b.subtract(a).cross(a.subtract(eye));
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize();
        Vec3 sa = side.scale(widthA / 2), sb = side.scale(widthB / 2);
        quad(out, pose, color, a.add(sa), alphaA, b.add(sb), alphaB, b.subtract(sb), alphaB, a.subtract(sa), alphaA);
    }

    /** Both windings, so it shows from either side. */
    public static void quad(VertexConsumer out, PoseStack.Pose pose, int color, Vec3 a, int aa, Vec3 b, int ba, Vec3 c,
                            int ca, Vec3 d, int da) {
        Vec3[] points = {a, b, c, d};
        int[] alphas = {aa, ba, ca, da};
        for (int i = 0; i < 8; i++) {
            int k = i < 4 ? i : 7 - i;
            out.addVertex(pose, (float) points[k].x, (float) points[k].y, (float) points[k].z)
                    .setColor(alphas[k] << 24 | color);
        }
    }

    private static Vec3 rim(Vec3 at, Vector3f right, Vector3f up, float radius, int i) {
        double angle = 2 * Math.PI * i / GLOW_SIDES;
        double x = Math.cos(angle) * radius, y = Math.sin(angle) * radius;
        return at.add(right.x * x + up.x * y, right.y * x + up.y * y, right.z * x + up.z * y);
    }

    private Additive() {}
}
