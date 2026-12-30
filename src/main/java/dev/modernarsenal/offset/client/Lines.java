package dev.modernarsenal.offset.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.function.UnaryOperator;

/** Thick lines drawn over everything, for the adjuster's gizmo and the outlines of parts. */
public final class Lines {

    public static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    public static void draw(BufferBuilder quads) {
        MeshData mesh = quads.build();
        if (mesh == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    private static final int ALPHA = 230;

    public static void box(Matrix4f m, BufferBuilder quads, AABB box, UnaryOperator<Vec3> toWorld, float thick, int color) {
        box(m, quads, box, toWorld, thick, color, ALPHA);
    }

    /** The twelve edges of a box, each corner placed by {@code toWorld}. */
    public static void box(Matrix4f m, BufferBuilder quads, AABB box, UnaryOperator<Vec3> toWorld, float thick, int color, int alpha) {
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            c[i] = toWorld.apply(new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY,
                    (i & 4) == 0 ? box.minZ : box.maxZ));
        }
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0) segment(m, quads, c[i], c[i | bit], thick, color, alpha);
            }
        }
    }

    public static void segment(Matrix4f m, BufferBuilder quads, Vec3 a, Vec3 b, float thick, int color) {
        segment(m, quads, a, b, thick, color, ALPHA);
    }

    /** A thick line: a square prism, culling off so both sides show. */
    public static void segment(Matrix4f m, BufferBuilder quads, Vec3 a, Vec3 b, float thick, int color, int alpha) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1.0e-8) return;
        Vec3 dir = d.normalize();
        Vec3 ref = Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 p = dir.cross(ref).normalize().scale(thick / 2);
        Vec3 q = dir.cross(p);
        Vec3[] corners = {p.add(q), p.subtract(q), p.scale(-1).subtract(q), p.scale(-1).add(q)};
        int r = color >> 16 & 0xFF, g = color >> 8 & 0xFF, bl = color & 0xFF;
        for (int i = 0; i < 4; i++) {
            Vec3 c0 = corners[i];
            Vec3 c1 = corners[(i + 1) % 4];
            for (Vec3 v : new Vec3[]{a.add(c0), b.add(c0), b.add(c1), a.add(c1)}) {
                quads.addVertex(m, (float) v.x, (float) v.y, (float) v.z).setColor(r, g, bl, alpha);
            }
        }
    }

    private Lines() {}
}
