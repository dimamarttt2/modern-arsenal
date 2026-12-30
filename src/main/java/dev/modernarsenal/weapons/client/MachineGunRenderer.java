package dev.modernarsenal.weapons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.weapons.Fittings;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.offset.client.Cover;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;

/**
 * Every gun facing north and moved by the offset: the ring of a rail or a pintle on its hatch and a post up to the
 * pivot as a plain schematic, the gun itself from its {@link GunModel}, or a box and a barrel without one.
 */
public class MachineGunRenderer<T extends OffsetBlockEntity & GunHost> implements BlockEntityRenderer<T> {

    public MachineGunRenderer(BlockEntityRendererProvider.Context context) {}

    private static final float ARC_STEP = 7.5F;
    private static final double RING_HEIGHT = 1.5;
    private static final float RING_WIDTH = 1.2F;
    private static final int POST = 0x4A4D50;
    private static final int BODY = 0x2E3033;
    private static final int BARREL = 0x1C1D1F;

    @Override
    public void render(T host, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Gun gun = host.gun();
        Optional<MachineGunProfile> profile = gun.profile();
        if (profile.isEmpty()) return;
        MachineGunProfile p = profile.get();
        Cover paint = Cover.of(host);
        VertexConsumer flat = buffers.getBuffer(paint == null ? RenderType.solid() : RenderType.cutout());
        TextureAtlasSprite sprite = GunMesh.flat();
        Vec3 offset = AdjusterClient.offset(host, partialTick);
        Vec3 px = p.pivot();
        MachineGunProfile.Mount mount = p.mount();

        poseStack.pushPose();
        poseStack.translate(0.5 + offset.x, 0.5 + offset.y, 0.5 + offset.z);
        // while dragged: from the saved rotation, which the gun already aims with, to the shown one
        poseStack.mulPose(AdjusterClient.turn(host, partialTick).mul(host.turn().conjugate()));
        if (p.circles()) {
            poseStack.pushPose();
            poseStack.translate(0, -0.5, 0);
            poseStack.mulPose(gun.aim(0, 0));
            quads(poseStack, flat, paint, ring(p, gun), light);
            poseStack.popPose();
        }
        poseStack.mulPose(gun.aim(gun.mountYaw(partialTick), 0));
        poseStack.translate(-0.5, -0.5, -0.5);
        Optional<GunModel.Baked> model = baked(p, gun.fittings());
        Vec3 pivot = px.scale(1 / 16.0);
        if (model.isEmpty() || model.get().base().isEmpty()) {
            if (mount == MachineGunProfile.Mount.STATION) {
                box(poseStack, flat, sprite, px.x - 3, 0, px.z - 3, px.x + 3, 2, px.z + 3, POST, light);
                box(poseStack, flat, sprite, px.x - 1, 2, px.z - 1, px.x + 1, px.y, px.z + 1, POST, light);
            } else if (mount != MachineGunProfile.Mount.COAX) {
                box(poseStack, flat, sprite, px.x - 0.6, p.circles() ? RING_HEIGHT : 0, px.z - 0.6, px.x + 0.6, px.y,
                        px.z + 0.6, POST, light);
            }
        }
        poseStack.translate(pivot.x, pivot.y, pivot.z);
        model.ifPresent(m -> quads(poseStack, flat, paint, m.base(), light));
        model.map(m -> beltFrame(m, gun, partialTick)).ifPresent(belt -> quads(poseStack, flat, paint, belt, light));
        poseStack.mulPose(Axis.YP.rotationDegrees(-gun.swivel(partialTick)));
        model.ifPresent(m -> quads(poseStack, flat, paint, m.cradle(), light));
        poseStack.mulPose(Axis.XP.rotationDegrees(gun.pitch(partialTick)));
        if (model.isPresent()) {
            quads(poseStack, flat, paint, model.get().gun(), light);
        } else {
            poseStack.translate(-pivot.x, -pivot.y, -pivot.z);
            double body = p.caliber().equals("12_7") ? 1.6 : 1.2;
            box(poseStack, flat, sprite, px.x - body, px.y - body, px.z - 2, px.x + body, px.y + body, px.z + 7, BODY, light);
            double bore = body / 2;
            box(poseStack, flat, sprite, px.x - bore, px.y - bore, px.z - p.muzzle() * 16, px.x + bore, px.y + bore, px.z - 2,
                    BARREL, light);
        }
        poseStack.popPose();
    }

    /** The profile's model, for a mount standing on the floor of the block or on its hatch ring. */
    static Optional<GunModel.Baked> baked(MachineGunProfile p, Fittings fittings) {
        return GunModels.baked(p, (float) (p.pivot().y - (p.circles() ? RING_HEIGHT : 0)), fittings);
    }

    /** The belt as it lies this frame, null without a belt in the model or cartridges in the box. */
    static List<GunModel.Quad> beltFrame(GunModel.Baked model, Gun gun, float partialTick) {
        int frames = model.belt().size();
        if (frames == 0 || gun.rounds() <= 0 && !gun.creativeMagazine()) return null;
        return model.belt().get((int) (gun.beltTravel(partialTick) * frames) % frames);
    }

    /** The hatch ring of a profile that circles on one: the rail's arc as set on the mount, a full circle under a pintle. */
    static List<GunModel.Quad> ring(MachineGunProfile p, Gun gun) {
        boolean rail = p.mount() == MachineGunProfile.Mount.RAIL;
        float from = rail ? gun.arcCenter() + gun.arcMin() : -180;
        float to = rail ? gun.arcCenter() + gun.arcMax() : 180;
        return GunModels.ring((float) p.radius(), from, to, RING_WIDTH, (float) RING_HEIGHT, ARC_STEP);
    }

    /**
     * The variant's model at rest, its gun level and its mount, fitted into the block round its centre: an item's
     * picture. Nothing without a model.
     */
    static void renderItem(MachineGunProfile p, PoseStack poseStack, MultiBufferSource buffers, int light) {
        Optional<GunModel.Baked> model = baked(p, Fittings.DEFAULT);
        if (model.isEmpty()) return;
        GunModel.Baked m = model.get();
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        for (List<GunModel.Quad> group : List.of(m.base(), m.cradle(), m.gun())) {
            for (GunModel.Quad q : group) {
                for (Vector3f c : q.corners()) {
                    min.min(c);
                    max.max(c);
                }
            }
        }
        float size = Math.max(max.x - min.x, Math.max(max.y - min.y, max.z - min.z));
        if (size <= 0) return;
        VertexConsumer flat = buffers.getBuffer(RenderType.solid());
        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.scale(16 / size, 16 / size, 16 / size);
        Vector3f centre = new Vector3f(min).add(max).mul(-0.5F / 16);
        poseStack.translate(centre.x, centre.y, centre.z);
        for (List<GunModel.Quad> group : List.of(m.base(), m.cradle(), m.gun())) quads(poseStack, flat, null, group, light);
        poseStack.popPose();
    }

    /**
     * A model's faces in model pixels, each shaded by where it faces as a block face would be; painted ones in the
     * material when there is one.
     */
    private static void quads(PoseStack poseStack, VertexConsumer buffer, Cover paint, List<GunModel.Quad> quads,
                              int light) {
        PoseStack.Pose pose = poseStack.last();
        Vector3f n = new Vector3f();
        for (Cover.Vertex v : GunMesh.vertices(quads, paint)) {
            int color = v.color();
            pose.normal().transform(v.normal(), n);
            float shade = Math.min(1, n.x * n.x * 0.6F + n.y * n.y * (n.y > 0 ? 1 : 0.5F) + n.z * n.z * 0.8F);
            buffer.addVertex(pose, v.x(), v.y(), v.z())
                    .setColor((int) ((color >> 16 & 255) * shade), (int) ((color >> 8 & 255) * shade), (int) ((color & 255) * shade), 255)
                    .setUv(v.u(), v.v()).setLight(light).setNormal(pose, v.normal().x, v.normal().y, v.normal().z);
        }
    }

    /** A box in model pixels in one flat colour: a plain sprite, so nothing shows stretched. */
    private static void box(PoseStack poseStack, VertexConsumer buffer, TextureAtlasSprite sprite, double x0, double y0,
                            double z0, double x1, double y1, double z1, int color, int light) {
        PoseStack.Pose pose = poseStack.last();
        float[][] c = {{(float) x0 / 16, (float) y0 / 16, (float) z0 / 16}, {(float) x1 / 16, (float) y1 / 16, (float) z1 / 16}};
        // vanilla face corner order (FaceInfo): down, up, north, south, west, east, then the normal
        int[][] faces = {
                {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1, 0, -1, 0},
                {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 0},
                {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, -1},
                {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 0, 1},
                {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, -1, 0, 0},
                {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 0, 0}};
        int r = color >> 16 & 255;
        int g = color >> 8 & 255;
        int b = color & 255;
        float u = (sprite.getU0() + sprite.getU1()) / 2;
        float v = (sprite.getV0() + sprite.getV1()) / 2;
        for (int[] f : faces) {
            for (int k = 0; k < 4; k++) {
                buffer.addVertex(pose, c[f[k * 3]][0], c[f[k * 3 + 1]][1], c[f[k * 3 + 2]][2]).setColor(r, g, b, 255)
                        .setUv(u, v).setLight(light).setNormal(pose, f[12], f[13], f[14]);
            }
        }
    }

    @Override
    public AABB getRenderBoundingBox(T host) {
        return new AABB(host.getBlockPos()).move(AdjusterClient.offset(host)).inflate(1.5);
    }

    @Override
    public boolean shouldRenderOffScreen(T host) {
        return true;
    }
}
