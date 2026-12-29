package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.block.GunHost;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Heat of the vehicles on Sable bodies, for the thermal imager: hot spots in a body's block space, each warming the
 * surface of the body around it. Found on the client from what it already has: running engines (Create generators),
 * turning Synaxis motors (wheels, drives), machine guns by their heat, and cannon shots fired (see {@link #pulse}).
 * Spots warm up and cool down slowly; the thermal view draws them onto the bodies themselves.
 */
public final class BodyHeat {

    private record Source(float heat, float radius) {}

    /** A body's own warmth over all its outer faces, and those faces, found now and then. */
    private static final class Body {
        float warmth = -1;
        float target;
        boolean seen;
    }

    private static final class Spot {
        float heat;
        float target;
        float radius;
        boolean seen;
    }

    private static final int SCAN_TICKS = 5;
    private static final float WARM_RATE = 0.02F;
    private static final float COOL_RATE = 0.004F;
    private static final float ENGINE_RADIUS = 3;
    private static final float MOTOR_RADIUS = 1.5F;
    private static final float GUN_RADIUS = 1.2F;
    /** A Synaxis motor turning this fast, rad/s, is fully warm. */
    private static final double MOTOR_HOT_SPEED = 6;
    private static final float GLOW = 0.85F;
    /**
     * Every body with machinery is a bit warmer than the ground: engines, crew, metal holding the heat of the day.
     * Bodies without any (pieces knocked off by shells) stay cold.
     */
    private static final float BODY_WARMTH = 0.2F;
    /** A running source soaks its whole body this much more, at full heat. */
    private static final float SOAK = 0.35F;
    private static final float SOAK_RATE = 0.002F;
    /** The hot spots a body's shader takes. */
    private static final int SPOTS_PER_BODY = 4;
    private static final List<RenderType> LAYERS = List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout());

    private static final Map<BlockPos, Spot> SPOTS = new HashMap<>();
    private static final Map<ClientSubLevel, Body> BODIES = new IdentityHashMap<>();
    private static ShaderInstance shader;
    private static boolean broken;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(BodyHeat::onTick);
    }

    /** A sudden heat at a point (a shot leaving the muzzle): the spot of the body there jumps to it and cools. */
    public static void pulse(ClientLevel level, Vec3 at, float heat, float radius) {
        Vec3 local = localOnBody(level, at);
        if (local == null) return;
        Spot spot = SPOTS.computeIfAbsent(BlockPos.containing(local), p -> new Spot());
        spot.heat = Math.max(spot.heat, heat);
        spot.radius = Math.max(spot.radius, radius);
    }

    /** The point in the block space of the body it lies on, or null when it is on none. */
    private static Vec3 localOnBody(ClientLevel level, Vec3 at) {
        if (Sable.HELPER.getContaining(level, at) != null) return at;
        for (ClientSubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            Vec3 local = body.logicalPose().transformPositionInverse(at);
            if (body.getPlot().contains(local)) return local;
        }
        return null;
    }

    private static void onTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            SPOTS.clear();
            BODIES.clear();
            return;
        }
        if (level.getGameTime() % SCAN_TICKS == 0) scan(level);
        SPOTS.values().removeIf(spot -> {
            float step = spot.target > spot.heat ? WARM_RATE : -COOL_RATE;
            spot.heat = Mth.clamp(spot.heat + step, Math.min(spot.heat, spot.target), Math.max(spot.heat, spot.target));
            return spot.heat <= 0.005F && spot.target <= 0;
        });
        BODIES.values().forEach(body -> body.warmth = body.warmth < 0 ? body.target
                : Mth.approach(body.warmth, body.target, SOAK_RATE));
    }

    private static void scan(ClientLevel level) {
        SPOTS.values().forEach(spot -> spot.seen = false);
        BODIES.values().forEach(body -> body.seen = false);
        for (ClientSubLevel sub : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            Body body = BODIES.computeIfAbsent(sub, s -> new Body());
            body.seen = true;
            float hottest = 0;
            boolean machine = false;
            for (PlotChunkHolder holder : sub.getPlot().getLoadedChunks()) {
                if (holder.getChunk() == null) continue;
                for (BlockEntity be : holder.getChunk().getBlockEntities().values()) {
                    machine |= machinery(be);
                    Source source = source(be);
                    if (source == null) continue;
                    Spot spot = SPOTS.computeIfAbsent(be.getBlockPos(), p -> new Spot());
                    spot.target = source.heat;
                    spot.radius = source.radius;
                    spot.seen = true;
                    hottest = Math.max(hottest, source.heat);
                }
            }
            body.target = machine ? BODY_WARMTH + SOAK * hottest : 0;
        }
        BODIES.values().removeIf(body -> !body.seen);
        // a source gone quiet or gone cools down
        SPOTS.values().forEach(spot -> {
            if (!spot.seen) spot.target = 0;
        });
    }

    /** Create kinetics (bearings, cannon mounts, gearboxes), Synaxis motors, our guns and sights. */
    private static boolean machinery(BlockEntity be) {
        return be instanceof KineticBlockEntity || be instanceof AbstractDynamicMotorBlockEntity
                || be instanceof GunHost || be instanceof OpticsModuleBlockEntity || be instanceof SightBlockEntity;
    }

    private static Source source(BlockEntity be) {
        if (be instanceof GeneratingKineticBlockEntity engine && engine.getSpeed() != 0) {
            return new Source(Math.min(1, 0.5F + Math.abs(engine.getSpeed()) / 256F), ENGINE_RADIUS);
        }
        if (be instanceof AbstractDynamicMotorBlockEntity motor && Math.abs(motor.currentSpeed()) > 0.05) {
            return new Source((float) Math.min(1, 0.3 + Math.abs(motor.currentSpeed()) / MOTOR_HOT_SPEED * 0.7), MOTOR_RADIUS);
        }
        if (be instanceof GunHost host && host.gun().heat() > 0) {
            return new Source(host.gun().heat() / MachineGunProfile.HEAT_LIMIT, GUN_RADIUS);
        }
        return null;
    }

    static void registerShader(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ModernArsenal.id("thermal_body"),
                    DefaultVertexFormat.BLOCK), shader -> BodyHeat.shader = shader);
        } catch (IOException e) {
            ModernArsenal.LOGGER.error("Thermal body shader failed to load", e);
        }
    }

    /**
     * Warms the bodies on their real geometry, Q-modelling and all: each warm body's sections are drawn once more by
     * Sable's own renderer with the thermal body shader, white by the body's warmth and its hottest spots fading
     * smoothly around them, added on top.
     */
    static void draw(ClientLevel level, Matrix4f modelView, Matrix4f projection, Camera camera, float partialTick) {
        if (shader == null || BODIES.isEmpty() || broken) return;
        Vec3 cam = camera.getPosition();
        Uniform heat = shader.getUniform("Heat");
        Uniform spots = shader.getUniform("Spots");
        Uniform spotHeat = shader.getUniform("SpotHeat");
        if (heat == null || spots == null || spotHeat == null) return;
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1F, -10F);
        shader.apply();
        try {
            for (Map.Entry<ClientSubLevel, Body> entry : BODIES.entrySet()) {
                ClientSubLevel sub = entry.getKey();
                float warmth = Math.max(entry.getValue().warmth, 0) * GLOW;
                Matrix4f centres = new Matrix4f().zero();
                float[] heats = new float[SPOTS_PER_BODY];
                spotsOf(level, sub, modelView, cam, partialTick, centres, heats);
                if (warmth <= 0.01F && heats[0] <= 0.01F) continue;
                heat.set(warmth);
                heat.upload();
                spots.set(centres);
                spots.upload();
                spotHeat.set(heats[0], heats[1], heats[2], heats[3]);
                spotHeat.upload();
                for (RenderType layer : LAYERS) {
                    SubLevelRenderDispatcher.get().renderSectionLayer(List.of(sub), layer, shader, cam.x, cam.y, cam.z,
                            modelView, projection, partialTick);
                }
            }
        } catch (RuntimeException e) {
            // another renderer in Sable's place: the bodies stay cold rather than the frame breaking every time
            broken = true;
            ModernArsenal.LOGGER.error("Thermal body pass failed, turned off", e);
        }
        shader.clear();
        RenderSystem.polygonOffset(0F, 0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** How warm the body holding {@code pos} shows, as added over its faces; 0 off a body. */
    public static float warmth(ClientLevel level, BlockPos pos) {
        Body body = BODIES.get(Sable.HELPER.getContaining(level, pos));
        return body == null ? 0 : Math.max(body.warmth, 0) * GLOW;
    }

    /** The hottest spots on the body, centres in view space with their radius, and their heat; the rest zero. */
    private static void spotsOf(ClientLevel level, ClientSubLevel sub, Matrix4f modelView, Vec3 cam, float partialTick,
                                Matrix4f centres, float[] heats) {
        List<Map.Entry<BlockPos, Spot>> on = new ArrayList<>();
        for (Map.Entry<BlockPos, Spot> entry : SPOTS.entrySet()) {
            if (entry.getValue().heat > 0.01F && Sable.HELPER.getContaining(level, entry.getKey()) == sub) on.add(entry);
        }
        on.sort((a, b) -> Float.compare(b.getValue().heat, a.getValue().heat));
        Pose3dc pose = sub.renderPose(partialTick);
        for (int i = 0; i < Math.min(on.size(), SPOTS_PER_BODY); i++) {
            Spot spot = on.get(i).getValue();
            Vec3 world = pose.transformPosition(Vec3.atCenterOf(on.get(i).getKey())).subtract(cam);
            Vector3f view = modelView.transformPosition(new Vector3f((float) world.x, (float) world.y, (float) world.z));
            centres.setColumn(i, new Vector4f(view, spot.radius));
            heats[i] = spot.heat * GLOW;
        }
    }

    private BodyHeat() {}
}
