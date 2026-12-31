package dev.modernarsenal.weapons.atgm.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * The command wire of a wire-guided missile: it runs from the tube the missile left along the path it flew, kinked
 * the way it came off the spool, sinks to the ground behind it, and lies there for a while after the missile is gone.
 * TOW pays out two wires side by side, Spike one optic fibre.
 */
final class AtgmWires {

    /** Blocks of flight between two points of the wire, and how many strips a near stretch is rounded with. */
    private static final double SPACING = 1.5, NEAR = 64;
    private static final int ROUNDING = 3;
    /** How far a point strays sideways off the spool, and the drift it keeps, blocks. */
    private static final double KINK = 0.07, DRIFT = 0.012, DRAG = 0.93;
    private static final double GRAVITY = 0.005, MAX_FALL = 0.09;
    private static final int LINGER_TICKS = 160, FADE_TICKS = 40;
    /** Thickness, blocks, and the fewest pixels it is drawn across. */
    private static final double WIDTH = 0.01, MIN_PIXELS = 1;
    /** Half the gap between TOW's two wires, blocks. */
    private static final double PAIR = 0.09;
    private static final int STEEL = 0x8A7866, FIBRE = 0xB8C4C0, ALPHA = 230;

    private static final class Node {
        Vec3 pos;
        Vec3 before;
        Vec3 drift;
        double fall;
        boolean down;

        Node(Vec3 pos, RandomSource random) {
            this.pos = before = pos.add(stray(random, KINK));
            drift = stray(random, DRIFT);
        }

        private static Vec3 stray(RandomSource random, double by) {
            return new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5).scale(2 * by);
        }
    }

    private static final class Wire {
        final AtgmMissile missile;
        final List<Node> nodes = new ArrayList<>();
        Vec3 anchor;
        int loose;

        Wire(AtgmMissile missile) {
            this.missile = missile;
        }
    }

    private static final List<Wire> WIRES = new ArrayList<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide && e.getEntity() instanceof AtgmMissile missile) WIRES.add(new Wire(missile));
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener(AtgmWires::onRender);
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (WIRES.isEmpty() || mc.isPaused()) return;
        WIRES.removeIf(w -> w.missile.level() != mc.level || w.loose > LINGER_TICKS + FADE_TICKS || w.missile.isRemoved() && w.anchor == null);
        for (Wire w : WIRES) {
            if (w.anchor == null) w.anchor = w.missile.wireAnchor().orElse(null);
            if (w.anchor == null) continue;
            for (Node n : w.nodes) sink(mc.level, n);
            Vec3 tail = tail(w.missile, 1);
            if (tail == null) {
                if (w.loose++ == 0) w.nodes.add(new Node(w.missile.position(), mc.level.random));
                continue;
            }
            Vec3 last = w.nodes.isEmpty() ? world(mc.level, w.anchor, 1) : w.nodes.getLast().pos;
            // a fast missile covers several stretches a tick
            int stretches = (int) (tail.distanceTo(last) / SPACING);
            for (int i = 1; i <= stretches; i++) w.nodes.add(new Node(last.lerp(tail, (double) i / stretches), mc.level.random));
        }
    }

    private static void sink(ClientLevel level, Node n) {
        n.before = n.pos;
        if (n.down) return;
        n.fall = Math.min(MAX_FALL, n.fall + GRAVITY);
        n.drift = n.drift.scale(DRAG);
        Vec3 next = n.pos.add(n.drift.x, n.drift.y - n.fall, n.drift.z);
        BlockPos at = BlockPos.containing(next);
        n.down = !level.hasChunkAt(at) || !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
        if (!n.down) n.pos = next;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || WIRES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        double pixel = 2 / (event.getProjectionMatrix().m11() * mc.getWindow().getHeight());
        Matrix4f matrix = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        List<Vec3> points = new ArrayList<>();
        for (Wire w : WIRES) {
            if (w.anchor == null || w.missile.level() != mc.level) continue;
            int alpha = ALPHA * Math.min(FADE_TICKS, Math.max(0, LINGER_TICKS + FADE_TICKS - w.loose)) / FADE_TICKS;
            points.clear();
            points.add(world(mc.level, w.anchor, pt));
            for (Node n : w.nodes) points.add(n.before.lerp(n.pos, pt));
            Vec3 tail = w.loose > 0 ? null : tail(w.missile, pt);
            if (tail != null) points.add(tail);
            String round = BuiltInRegistries.ITEM.getKey(w.missile.getItem().getItem()).getPath();
            boolean pair = round.startsWith("atgm_bgm71");
            int color = round.startsWith("atgm_spike") ? FIBRE : STEEL;
            for (int i = 0; i + 1 < points.size(); i++) {
                Vec3 a = points.get(i), b = points.get(i + 1);
                int strips = a.distanceToSqr(cam) < NEAR * NEAR ? ROUNDING : 1;
                int lit = shade(color, mc.level, a, i);
                Vec3 prev = a.subtract(cam);
                for (int k = 1; k <= strips; k++) {
                    Vec3 next = spline(points, i, (double) k / strips).subtract(cam);
                    if (pair) {
                        Vec3 gap = b.subtract(a).cross(new Vec3(0, 1, 0)).normalize().scale(PAIR);
                        segment(quads, matrix, prev.add(gap), next.add(gap), pixel, alpha << 24 | lit);
                        segment(quads, matrix, prev.subtract(gap), next.subtract(gap), pixel, alpha << 24 | lit);
                    } else {
                        segment(quads, matrix, prev, next, pixel, alpha << 24 | lit);
                    }
                    prev = next;
                }
            }
        }
        buffers.endBatch(RenderType.debugQuads());
    }

    /** Catmull-Rom between points {@code i} and {@code i + 1}. */
    private static Vec3 spline(List<Vec3> points, int i, double t) {
        Vec3 a = points.get(Math.max(i - 1, 0)), b = points.get(i), c = points.get(i + 1);
        Vec3 d = points.get(Math.min(i + 2, points.size() - 1));
        double t2 = t * t, t3 = t2 * t;
        return b.scale(2).add(c.subtract(a).scale(t))
                .add(a.scale(2).subtract(b.scale(5)).add(c.scale(4)).subtract(d).scale(t2))
                .add(b.scale(3).subtract(a).subtract(c.scale(3)).add(d).scale(t3)).scale(0.5);
    }

    /** The wire as lit where it hangs, with a glint running along it here and there. */
    private static int shade(int color, ClientLevel level, Vec3 at, int stretch) {
        BlockPos pos = BlockPos.containing(at);
        double sky = level.getBrightness(LightLayer.SKY, pos) * level.getSkyDarken(1);
        double light = 0.25 + 0.75 * Math.max(sky, level.getBrightness(LightLayer.BLOCK, pos)) / 15;
        if ((stretch + level.getGameTime() / 2) % 17 == 0) light *= 1.7;
        int r = (int) Math.min(255, (color >> 16 & 255) * light);
        int g = (int) Math.min(255, (color >> 8 & 255) * light);
        int b = (int) Math.min(255, (color & 255) * light);
        return r << 16 | g << 8 | b;
    }

    /** A strip turned to the camera (at the origin), no thinner than {@link #MIN_PIXELS} at either end. */
    private static void segment(VertexConsumer quads, Matrix4f matrix, Vec3 a, Vec3 b, double pixel, int argb) {
        Vec3 side = b.subtract(a).cross(a.add(b));
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize();
        Vec3 sa = side.scale(Math.max(WIDTH, a.length() * pixel * MIN_PIXELS) / 2);
        Vec3 sb = side.scale(Math.max(WIDTH, b.length() * pixel * MIN_PIXELS) / 2);
        for (Vec3 v : new Vec3[]{a.add(sa), b.add(sb), b.subtract(sb), a.subtract(sa)}) {
            quads.addVertex(matrix, (float) v.x, (float) v.y, (float) v.z).setColor(argb);
        }
    }

    /** Where the wire leaves the missile, also one flying on past the client's entities; null once it is gone. */
    private static Vec3 tail(AtgmMissile missile, float pt) {
        if (missile.isRemoved()) return FarShellsClient.far(missile.getId(), pt).orElse(null);
        return missile.getPosition(pt).subtract(missile.heading(pt).scale(AtgmMissileRenderer.NOZZLE));
    }

    /** Where a point of a block's own space is this frame, on its Sable body. */
    private static Vec3 world(ClientLevel level, Vec3 local, float pt) {
        return Sable.HELPER.getContaining(level, local) instanceof ClientSubLevel body ? body.renderPose(pt).transformPosition(local) : local;
    }

    private AtgmWires() {}
}
