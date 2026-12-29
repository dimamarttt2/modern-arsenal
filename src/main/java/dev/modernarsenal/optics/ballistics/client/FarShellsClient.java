package dev.modernarsenal.optics.ballistics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.lwjgl.opengl.GL11;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.optics.ballistics.FarShellPacket;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Shells farther than the client sees them, drawn as themselves: the ones it has no entity of (beyond its view
 * distance) by a copy of the shell entity that never joins the level, moved along by the server's reports, and the
 * ones it has but vanilla culls for being small and far. Each mod tells which of its entities are shells and how a
 * shell turns along its flight ({@link #register}); the copy is also turned the way an arrow is.
 */
public final class FarShellsClient {

    private static final class Far {
        int type;
        Vec3 pos;
        Vec3 velocity;
        long tick;
        Entity ghost;
        /** Whether no loaded block stands between the camera and the shell, checked once a tick. */
        boolean seen;
        long seenTick = -1;
    }

    private record Kind(Predicate<Entity> is, BiConsumer<Entity, Vec3> pose) {}

    /** A shell not heard of for this many ticks has landed or gone out of range. */
    private static final int STALE_TICKS = 3;
    /** Fewest pixels a shell's model is drawn across, whatever the field of view (a zoomed sight too). */
    private static final double MIN_PIXELS = 4;
    /** Far plane for the shells past the loaded terrain, blocks: the world's own projection ends about there. */
    private static final float FAR_PLANE = 8192;

    private static final Map<Integer, Far> FAR = new HashMap<>();
    /** The shells past the loaded terrain, last frame, for a far renderer to draw. */
    private static final List<Far> BEYOND = new ArrayList<>();
    /** Set while a far renderer (Distant Horizons) draws the shells past the loaded terrain with its far terrain. */
    private static boolean farPass;
    private static double beyondMinAngle;
    /** The tick count each of the client's own shell entities had at the last report: unchanged means it is held. */
    private static final Map<Integer, Integer> SEEN_TICK = new HashMap<>();
    private static final List<Kind> KINDS = new ArrayList<>();
    /** How long each kind of shell's model is, blocks: measured once from its vertices. */
    private static final Map<EntityType<?>, Double> LENGTHS = new HashMap<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(FarShellsClient::onRender);
    }

    /** Entities of a mod that are shells, and how one is turned to fly along a velocity. */
    public static void register(Predicate<Entity> is, BiConsumer<Entity, Vec3> pose) {
        KINDS.add(new Kind(is, pose));
    }

    /** Where every shell the client knows of is now: its own shell entities and the far ones the server reports. */
    public static List<Vec3> positions(float partialTick) {
        List<Vec3> out = new ArrayList<>();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return out;
        long now = level.getGameTime();
        for (Far f : FAR.values()) {
            if (now - f.tick <= STALE_TICKS) out.add(f.pos.add(f.velocity.scale(now - f.tick + partialTick)));
        }
        if (!KINDS.isEmpty()) {
            for (Entity e : level.entitiesForRendering()) {
                if (!e.isRemoved() && kind(e) != null) out.add(e.getPosition(partialTick));
            }
        }
        return out;
    }

    /** Where the server says a shell the client has no entity of is now, empty when it is not heard of. */
    public static Optional<Vec3> far(int id, float partialTick) {
        ClientLevel level = Minecraft.getInstance().level;
        Far f = FAR.get(id);
        if (level == null || f == null || level.getGameTime() - f.tick > STALE_TICKS) return Optional.empty();
        return Optional.of(f.pos.add(f.velocity.scale(level.getGameTime() - f.tick + partialTick)));
    }

    public static void setFarPass(boolean on) {
        farPass = on;
    }

    /**
     * Draws the shells past the loaded terrain with the given camera matrices into whatever target is bound: a far
     * renderer calls it inside its own pass, where its terrain's depth is.
     */
    public static void drawBeyond(Matrix4f projection, Matrix4f modelView) {
        Minecraft mc = Minecraft.getInstance();
        if (BEYOND.isEmpty() || mc.level == null) return;
        Matrix4f savedProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(modelView);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        float fogStart = RenderSystem.getShaderFogStart();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack ps = new PoseStack();
        for (Far f : BEYOND) draw(mc.getEntityRenderDispatcher(), f.ghost, f.ghost.position(), cam, pt, ps, buffers,
                beyondMinAngle);
        buffers.endBatch();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setProjectionMatrix(savedProjection, sorting);
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    public static void accept(FarShellPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        for (FarShellPacket.Shell s : packet.shells()) {
            Entity own = level.getEntity(s.id());
            if (own != null) {
                FAR.remove(s.id());
                // the client stops ticking entities at the edge of its chunks: a shell held there follows the server
                Integer last = SEEN_TICK.put(s.id(), own.tickCount);
                if (last != null && last == own.tickCount) follow(own, s.pos(), s.velocity());
                continue;
            }
            Far far = FAR.computeIfAbsent(s.id(), id -> new Far());
            if (far.ghost == null || far.type != s.type()) {
                far.type = s.type();
                far.ghost = BuiltInRegistries.ENTITY_TYPE.byId(s.type()).create(level);
                if (far.ghost instanceof AtgmMissile missile) missile.round(new ItemStack(Item.byId(s.item())));
            }
            far.pos = s.pos();
            far.velocity = s.velocity();
            far.tick = now;
        }
    }

    private static void follow(Entity shell, Vec3 pos, Vec3 velocity) {
        shell.xo = shell.getX();
        shell.yo = shell.getY();
        shell.zo = shell.getZ();
        shell.setPos(pos);
        shell.setDeltaMovement(velocity);
        pose(shell, velocity);
    }

    private static void onRender(RenderLevelStageEvent event) {
        // after weather: Distant Horizons blends its LODs over the scene after the entities and would cover them
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            FAR.clear();
            SEEN_TICK.clear();
            return;
        }
        long now = level.getGameTime();
        FAR.values().removeIf(f -> now - f.tick > STALE_TICKS || f.ghost == null || f.ghost.level() != level);
        SEEN_TICK.keySet().removeIf(id -> level.getEntity(id) == null);
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack ps = event.getPoseStack();

        Matrix4f projection = event.getProjectionMatrix();
        double minAngle = MIN_PIXELS * 2 / (projection.m11() * mc.getWindow().getHeight());
        // the world's projection cuts everything past its far plane, which can stand near the loaded edge
        double farPlane = 0.95 * projection.m32() / (projection.m22() + 1);
        List<Far> beyond = new ArrayList<>();
        for (Far f : FAR.values()) {
            Vec3 at = f.pos.add(f.velocity.scale(now - f.tick + pt));
            Entity ghost = f.ghost;
            ghost.setPos(at);
            ghost.xo = at.x;
            ghost.yo = at.y;
            ghost.zo = at.z;
            pose(ghost, f.velocity);
            double d = at.distanceTo(cam);
            // the client answers an absent chunk with an empty one: only a real chunk counts
            if (d < farPlane && level.getChunkSource().getChunk(SectionPos.blockToSectionCoord(at.x),
                    SectionPos.blockToSectionCoord(at.z), ChunkStatus.FULL, false) != null) {
                draw(dispatcher, ghost, at, cam, pt, ps, buffers, minAngle);
            } else if (seen(level, f, cam, at, now)) beyond.add(f);
        }
        if (!KINDS.isEmpty()) {
            for (Entity e : level.entitiesForRendering()) {
                if (e.isRemoved() || kind(e) == null) continue;
                Vec3 at = e.getPosition(pt);
                // vanilla draws it unless it is too small for its distance
                if (e.shouldRenderAtSqrDistance(at.distanceToSqr(cam))) continue;
                draw(dispatcher, e, at, cam, pt, ps, buffers, minAngle);
            }
        }
        buffers.endBatch();
        BEYOND.clear();
        if (farPass) {
            BEYOND.addAll(beyond);
            beyondMinAngle = minAngle;
        } else if (!beyond.isEmpty()) {
            // past the loaded terrain: drawn where they are, under a projection that reaches them, over the far
            // terrain (the depth buffer holds another projection's depths); the loaded blocks in front were ray-checked
            Matrix4f saved = new Matrix4f(RenderSystem.getProjectionMatrix());
            VertexSorting sorting = RenderSystem.getVertexSorting();
            // nor fogged: the world's fog ends at the loaded edge and would paint them away
            float fogStart = RenderSystem.getShaderFogStart();
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setProjectionMatrix(reaching(saved), sorting);
            for (Far f : beyond) draw(dispatcher, f.ghost, f.ghost.position(), cam, pt, ps, buffers, minAngle);
            GL11.glDepthRange(0, 0);
            buffers.endBatch();
            GL11.glDepthRange(0, 1);
            RenderSystem.setProjectionMatrix(saved, sorting);
            RenderSystem.setShaderFogStart(fogStart);
        }
    }

    /** The shell's own model, kept a few pixels across however far it is. */
    private static void draw(EntityRenderDispatcher dispatcher, Entity e, Vec3 at, Vec3 cam, float pt, PoseStack ps,
                             MultiBufferSource.BufferSource buffers, double minAngle) {
        Vec3 rel = at.subtract(cam);
        double d = rel.length();
        if (d < 1e-3) return;
        double scale = Math.max(1, minAngle * d / length(dispatcher, e));
        ps.pushPose();
        ps.translate(rel.x, rel.y, rel.z);
        ps.scale((float) scale, (float) scale, (float) scale);
        dispatcher.render(e, 0, 0, 0, Mth.lerp(pt, e.yRotO, e.getYRot()), pt, ps, buffers, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    /** The same perspective with its far plane at {@link #FAR_PLANE}. */
    private static Matrix4f reaching(Matrix4f projection) {
        float near = projection.m32() / (projection.m22() - 1);
        return new Matrix4f(projection).m22((FAR_PLANE + near) / (near - FAR_PLANE))
                .m32(2 * FAR_PLANE * near / (near - FAR_PLANE));
    }

    private static boolean seen(ClientLevel level, Far f, Vec3 cam, Vec3 at, long now) {
        if (f.seenTick != now) {
            f.seenTick = now;
            f.seen = level.clip(new ClipContext(cam, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                    CollisionContext.empty())).getType() == HitResult.Type.MISS;
        }
        return f.seen;
    }

    /** The longest side of the box around a shell's model as its renderer draws it. */
    private static double length(EntityRenderDispatcher dispatcher, Entity e) {
        return LENGTHS.computeIfAbsent(e.getType(), type -> {
            float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            VertexConsumer bounds = new VertexConsumer() {
                @Override
                public VertexConsumer addVertex(float x, float y, float z) {
                    box[0] = Math.min(box[0], x);
                    box[1] = Math.min(box[1], y);
                    box[2] = Math.min(box[2], z);
                    box[3] = Math.max(box[3], x);
                    box[4] = Math.max(box[4], y);
                    box[5] = Math.max(box[5], z);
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
            };
            dispatcher.render(e, 0, 0, 0, 0, 0, new PoseStack(), renderType -> bounds, LightTexture.FULL_BRIGHT);
            double length = Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2]));
            return length > 0.05 && length < 64 ? length : Math.max(0.25, Math.max(e.getBbWidth(), e.getBbHeight()));
        });
    }

    private static void pose(Entity ghost, Vec3 velocity) {
        if (velocity.lengthSqr() < 1e-8) return;
        float yaw = (float) (Mth.atan2(velocity.x, velocity.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (Mth.atan2(velocity.y, velocity.horizontalDistance()) * Mth.RAD_TO_DEG);
        ghost.setYRot(yaw);
        ghost.setXRot(pitch);
        ghost.yRotO = yaw;
        ghost.xRotO = pitch;
        Kind kind = kind(ghost);
        if (kind != null) kind.pose.accept(ghost, velocity);
    }

    private static Kind kind(Entity e) {
        for (Kind kind : KINDS) {
            if (kind.is.test(e)) return kind;
        }
        return null;
    }

    private FarShellsClient() {}
}
