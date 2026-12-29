package dev.modernarsenal.compat.qmodeling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.Materials;
import dev.modernarsenal.offset.client.Cover;
import dev.modernarsenal.offset.client.CoverMesh;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Drawn once into memory, then shown in any pose. What is on the block atlas goes to Flywheel, the rest is drawn every frame. */
final class Picture implements MultiBufferSource {

    /** Layers on the block atlas. Apart, because {@link Sheets} must not load before every mod has its wood types. */
    private static final class Sheet {
        static final Set<RenderType> SOLID = new HashSet<>(List.of(RenderType.solid(), RenderType.cutout(), RenderType.cutoutMipped(),
                Sheets.solidBlockSheet(), Sheets.cutoutBlockSheet()));
        static final Set<RenderType> GLASS = new HashSet<>(List.of(RenderType.translucent(), Sheets.translucentCullBlockSheet()));
    }

    private final List<Cover.Vertex> solid = new ArrayList<>(), glass = new ArrayList<>();
    private final Map<RenderType, List<Cover.Vertex>> other = new HashMap<>();
    private final Map<RenderType, Recorder> open = new HashMap<>();
    private List<Model> models;

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return open.computeIfAbsent(type, t -> new Recorder(Sheet.SOLID.contains(t) ? solid : Sheet.GLASS.contains(t) ? glass
                : other.computeIfAbsent(t, o -> new ArrayList<>())));
    }

    void close() {
        open.values().forEach(Recorder::flush);
        open.clear();
        other.values().removeIf(List::isEmpty);
    }

    boolean empty() {
        return solid.isEmpty() && glass.isEmpty() && other.isEmpty();
    }

    synchronized List<Model> models() {
        if (models == null) {
            models = new ArrayList<>();
            if (!solid.isEmpty()) models.add(CoverMesh.model(solid, Materials.CUTOUT_BLOCK));
            if (!glass.isEmpty()) models.add(CoverMesh.model(glass, Materials.TRANSLUCENT_BLOCK));
        }
        return models;
    }

    /** {@code flywheel}: the models are shown by it already. */
    void draw(PoseStack.Pose pose, MultiBufferSource buffers, int light, Level level, boolean flywheel) {
        if (!flywheel) {
            draw(solid, pose, buffers, RenderType.cutout(), light, level);
            draw(glass, pose, buffers, RenderType.translucent(), light, level);
        }
        other.forEach((type, vertices) -> draw(vertices, pose, buffers, type, light, null));
    }

    /** {@code shaded} darkens the sides as that level does, for layers whose shader does not. */
    private static void draw(List<Cover.Vertex> vertices, PoseStack.Pose pose, MultiBufferSource buffers, RenderType type, int light,
                             @Nullable Level shaded) {
        if (vertices.isEmpty()) return;
        VertexConsumer buffer = buffers.getBuffer(type);
        Vector3f n = new Vector3f();
        for (Cover.Vertex v : vertices) {
            pose.transformNormal(v.normal(), n);
            int color = shaded == null ? v.color() : Cover.lit(v.color(), shaded.getShade(n.x, n.y, n.z, true));
            buffer.addVertex(pose, v.x(), v.y(), v.z()).setColor(color).setUv(v.u(), v.v()).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose, v.normal().x, v.normal().y, v.normal().z);
        }
    }

    private static final class Recorder implements VertexConsumer {
        private static final float[] PLAIN = {1, 1, 1, 1};

        private final List<Cover.Vertex> out;
        private boolean open;
        private float x, y, z, u, v;
        private int color = -1;
        private Vector3f normal = new Vector3f(0, 1, 0);

        Recorder(List<Cover.Vertex> out) {
            this.out = out;
        }

        void flush() {
            if (open) out.add(new Cover.Vertex(x, y, z, color, u, v, normal));
            open = false;
        }

        /** Faces come without the light of their side: it is added where they end up. */
        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha,
                                int[] lightmap, int overlay, boolean readColor) {
            VertexConsumer.super.putBulkData(pose, quad, PLAIN, red, green, blue, alpha, lightmap, overlay, readColor);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            flush();
            open = true;
            this.x = x;
            this.y = y;
            this.z = z;
            color = -1;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            color = alpha << 24 | red << 16 | green << 8 | blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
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
            normal = new Vector3f(x, y, z);
            return this;
        }
    }
}
