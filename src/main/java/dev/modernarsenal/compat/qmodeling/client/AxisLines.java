package dev.modernarsenal.compat.qmodeling.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.modernarsenal.mount.Mount;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.joml.Vector3f;

import java.util.OptionalDouble;

/** A mount's axes over its model in the editor: yaw yellow, pitch blue, and a white arrow to its front. */
final class AxisLines extends RenderStateShard {

    static final int YAW = 0xFFFFD040, PITCH = 0xFF50C8FF;
    private static final int FRONT = 0xFFFFFFFF;
    private static final float YAW_REACH = 2, PITCH_REACH = 1.5F, FRONT_REACH = 2, HEAD = 0.2F;

    private static final RenderType THROUGH = RenderType.create("modernarsenal_mount_axes", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 256, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER).setLineState(new LineStateShard(OptionalDouble.of(3)))
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING).setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL).createCompositeState(false));

    static void draw(Mount mount, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer lines = buffers.getBuffer(THROUGH);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(mount.frame());
        Vector3f turn = mount.yawAxis(), lift = mount.pitchAxis();
        if (mount.full) line(pose, lines, new Vector3f(turn).sub(0, YAW_REACH, 0), new Vector3f(turn).add(0, YAW_REACH, 0), YAW);
        pose.translate(lift.x, lift.y, lift.z);
        pose.mulPose(mount.headed());
        line(pose, lines, new Vector3f(-PITCH_REACH, 0, 0), new Vector3f(PITCH_REACH, 0, 0), PITCH);
        Vector3f tip = new Vector3f(0, 0, -FRONT_REACH);
        line(pose, lines, new Vector3f(), tip, FRONT);
        line(pose, lines, tip, new Vector3f(HEAD, 0, HEAD - FRONT_REACH), FRONT);
        line(pose, lines, tip, new Vector3f(-HEAD, 0, HEAD - FRONT_REACH), FRONT);
        pose.popPose();
        if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch(THROUGH);
    }

    private static void line(PoseStack pose, VertexConsumer lines, Vector3f from, Vector3f to, int color) {
        Vector3f way = new Vector3f(to).sub(from).normalize();
        for (Vector3f end : new Vector3f[]{from, to}) {
            lines.addVertex(pose.last(), end).setColor(color).setNormal(pose.last(), way.x, way.y, way.z);
        }
    }

    private AxisLines() {
        super(null, null, null);
    }
}
