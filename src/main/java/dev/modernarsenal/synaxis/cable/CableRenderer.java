package dev.modernarsenal.synaxis.cable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/** While the cable is in a hand: every cable of the level as a sagging wire between its ends, on whatever body they are. */
final class CableRenderer {

    private static final int SEGMENTS = 12;
    private static final double SAG = 0.04;
    private static final int WIRE = 0xFF2A2A2E;
    private static final int PENDING = 0xFFE0B040;

    static void init() {
        NeoForge.EVENT_BUS.addListener(CableRenderer::onRender);
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || mc.player == null || !Cables.holding(mc.player)) return;
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f matrix = pose.last().pose();

        for (LuacuitCables.Cable c : CableView.of(level)) {
            wire(lines, matrix, world(level, centre(level, c.luacuit()), pt), world(level, faceCentre(level, c.pos(), c.face()), pt), WIRE);
        }
        ItemStack held = mc.player.getMainHandItem().is(Cables.CABLE.get()) ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        CableItem.End first = held.get(Cables.END.get());
        if (Cables.sameLevel(level, first)) {
            BlockPos firstPos = first.pos().pos();
            Vec3 from = world(level, CableItem.isLuacuit(level, firstPos) ? centre(level, firstPos) : faceCentre(level, firstPos, first.face()), pt);
            HitResult hit = mc.hitResult;
            Vec3 to = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                    ? world(level, faceCentre(level, block.getBlockPos(), block.getDirection()), pt) : hit == null ? from : hit.getLocation();
            wire(lines, matrix, from, to, PENDING);
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    /** The block's outline, so a wire meets a slab or plate where it is drawn, not the middle of its cell. */
    private static AABB bounds(Level level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        return (shape.isEmpty() ? Shapes.block() : shape).bounds().move(pos);
    }

    private static Vec3 centre(Level level, BlockPos pos) {
        return bounds(level, pos).getCenter();
    }

    private static Vec3 faceCentre(Level level, BlockPos pos, Direction face) {
        AABB box = bounds(level, pos);
        Vec3 c = box.getCenter();
        double edge = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(face.getAxis()) : box.min(face.getAxis());
        return switch (face.getAxis()) {
            case X -> new Vec3(edge, c.y, c.z);
            case Y -> new Vec3(c.x, edge, c.z);
            case Z -> new Vec3(c.x, c.y, edge);
        };
    }

    /** Where a point of a block's own space is drawn this frame. */
    private static Vec3 world(Level level, Vec3 plot, float pt) {
        SubLevel body = Sable.HELPER.getContaining(level, plot);
        return body instanceof ClientSubLevel client ? client.renderPose(pt).transformPosition(plot) : plot;
    }

    private static void wire(VertexConsumer lines, Matrix4f matrix, Vec3 a, Vec3 b, int argb) {
        double sag = a.distanceTo(b) * SAG;
        Vec3 prev = a;
        for (int i = 1; i <= SEGMENTS; i++) {
            double t = i / (double) SEGMENTS;
            Vec3 next = a.lerp(b, t).subtract(0, sag * 4 * t * (1 - t), 0);
            Vec3 n = next.subtract(prev).normalize();
            lines.addVertex(matrix, (float) prev.x, (float) prev.y, (float) prev.z).setColor(argb).setNormal((float) n.x, (float) n.y, (float) n.z);
            lines.addVertex(matrix, (float) next.x, (float) next.y, (float) next.z).setColor(argb).setNormal((float) n.x, (float) n.y, (float) n.z);
            prev = next;
        }
    }

    private CableRenderer() {}
}
