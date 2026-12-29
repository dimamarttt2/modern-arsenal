package dev.modernarsenal.armor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraPartItem;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.core.era.EraPanels.Run;
import dev.modernarsenal.core.era.EraShape;
import dev.modernarsenal.core.era.EraSpec;
import dev.modernarsenal.offset.client.Cover;
import dev.modernarsenal.offset.client.GridCut;
import dev.modernarsenal.optics.client.BodyHeat;
import dev.modernarsenal.optics.client.ThermalView;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Draws every module and stand of a node in flat colours, or in the texture of the block it is covered with (one
 * texture a block of face, never stretched). A module shows its cells by their lids' bevelled edges; a cell that went
 * off leaves the bare back plate of a heavy module and nothing of a light container. The cover darkens as it is worn.
 * Through a thermal imager the parts are as warm as the vehicle they ride, as its own faces are.
 */
public class EraNodeRenderer implements BlockEntityRenderer<EraNodeBlockEntity> {

    private static final RenderType FLAT = surface("white");
    /** Greys the colours tint, 16 texels a block (scripts/era_textures.py). */
    private static final RenderType PAINT = surface("era_paint"), METAL = surface("era_steel"), SCORCH = surface("era_burnt");
    private static final RenderType BLOCKS = RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS);
    private static final RenderType GLASS = RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);
    private static final int STAND = 0x2B2D2F;
    /** How light a plain block face is on average, for the thermal grey. */
    private static final float ALBEDO = 0.5F;
    private static final int BURNT = 0x26241F;
    private static final float STRAP = 0.008F;
    private static final int BOLT = 0x8E9496;
    private static final float BOLT_SIZE = 0.028F;
    /** Back plate left of a heavy module's spent cell, as a share of its depth. */
    private static final float PLATE = 0.12F;
    /** How wide the bevel of a lid is, and how deep it goes: 4 mm. */
    private static final float SEAM = 4 / EraPartItem.MM_PER_BLOCK;
    /** How much darker the shaded and the lit side of a groove are than the part. */
    private static final float GROOVE = 0.32F, LIP = 0.16F;
    /** Thickness of a bolting strip: 5 mm. */
    private static final float TAB = 5 / EraPartItem.MM_PER_BLOCK;
    /** How far a mount's strips reach past its plate: 19 mm. */
    private static final float LUG = 19 / EraPartItem.MM_PER_BLOCK;

    public EraNodeRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(EraNodeBlockEntity node, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = node.getLevel();
        if (level == null) return;
        boolean thermal = ThermalView.active() && level instanceof ClientLevel;
        node.panels();
        for (EraPart part : node.parts()) {
            EraSpec spec = EraPreset.spec(level.registryAccess(), part);
            if (part.gone(spec)) continue;
            BlockPos at = node.getBlockPos().offset((int) Math.floor(part.centre.x), (int) Math.floor(part.centre.y),
                    (int) Math.floor(part.centre.z));
            int lit = LevelRenderer.getLightColor(level, at);
            int heat = thermal ? heat((ClientLevel) level, node, lit) : 0;
            if (thermal) lit = LightTexture.FULL_BRIGHT;
            Cover cover = part.material == null || thermal ? null : Cover.of(part.material, level, at);
            // the thermal picture is the heat alone, without grain
            RenderType flat = thermal ? FLAT : PAINT, metal = thermal ? FLAT : METAL, scorch = thermal ? FLAT : SCORCH;
            RenderType type = cover == null ? flat : glassy(part.material) ? GLASS : BLOCKS;
            poseStack.pushPose();
            poseStack.translate(part.centre.x, part.centre.y, part.centre.z);
            poseStack.mulPose(part.rotation);
            PoseStack.Pose pose = poseStack.last();
            EraShape shape = part.shape(spec);
            float hx = part.size.x / 2, hy = part.size.y / 2, hz = part.size.z / 2;
            Run[] runs = part.runs;
            int stand = cover == null ? 0xFF000000 | STAND : 0xFFFFFFFF;
            if (part.kind == EraPart.Kind.MOUNT) {
                Paint paint = new Paint(buffers, type, thermal ? heat : stand, cover, runs);
                float lug = Math.min(LUG, hx / 3), middle = hx - lug;
                prism(pose, paint, -middle, middle, -hy, hy, -hz, hz, hz, lit, overlay);
                tabs(pose, paint, new Paint(buffers, metal, thermal ? heat : FastColor.ARGB32.lerp(0.5F, 0xFF000000 | STAND, 0xFF000000), null, null),
                        middle, hy, hz, lug, lit, overlay);
            } else if (spec == null) {
                prism(pose, new Paint(buffers, type, thermal ? heat : stand, cover, runs), -hx, hx, -hy, hy, -hz, (float) shape.front(-hx, 0),
                        (float) shape.front(hx, 0), lit, overlay);
            } else {
                EraPreset preset = EraPreset.get(level.registryAccess(), part.preset).orElseThrow();
                int colour = FastColor.ARGB32.lerp(Math.min(1, part.damage / spec.coverStrength()) * 0.5F,
                        cover == null ? 0xFF000000 | preset.colour() : 0xFFFFFFFF, 0xFF000000 | BURNT);
                Paint paint = new Paint(buffers, type, thermal ? heat : colour, cover, runs);
                Paint burnt = new Paint(buffers, scorch, thermal ? heat : 0xFF000000 | BURNT, null, null);
                if (preset.flange() > 0) tabs(pose, paint, new Paint(buffers, metal, thermal ? heat : 0xFF000000 | STAND, null, null), hx, hy, hz,
                        preset.flange() / EraPartItem.MM_PER_BLOCK, lit, overlay);
                Paint seam = new Paint(buffers, type, thermal ? heat : FastColor.ARGB32.lerp(GROOVE, colour, 0xFF000000), cover, runs);
                Paint lip = new Paint(buffers, type, thermal ? heat : FastColor.ARGB32.lerp(LIP, colour, 0xFF000000), cover, runs);
                for (int row = 0; row < shape.rows(); row++) {
                    for (int column = 0; column < shape.columns(); column++) {
                        float x0 = -hx + 2 * hx * column / shape.columns();
                        float x1 = -hx + 2 * hx * (column + 1) / shape.columns();
                        float y0 = -hy + 2 * hy * row / shape.rows();
                        float y1 = -hy + 2 * hy * (row + 1) / shape.rows();
                        int left = part.layersLeft(row * shape.columns() + column, spec);
                        if (part.apart) {
                            Run[] own = {new Run(x0, x1), new Run(y0, y1), new Run(-hz, hz)};
                            paint = paint.on(own);
                            seam = seam.on(own);
                            lip = lip.on(own);
                        }
                        if (left == 0) {
                            if (spec.fragile() && !part.emptied) continue;
                            float plate = -hz + 2 * hz * PLATE;
                            prism(pose, part.emptied ? paint : burnt, x0, x1, y0, y1, -hz, plate, plate, lit, overlay);
                        } else {
                            if (preset.straps()) packet(pose, paint, new Paint(buffers, metal, thermal ? heat : 0xFF000000 | STAND, null, null),
                                    x0, x1, y0, y1, hz, lit, overlay);
                            else if (preset.cell().isEmpty()) prism(pose, paint, x0, x1, y0, y1, -hz, (float) shape.front(x0, 0),
                                    (float) shape.front(x1, 0), lit, overlay);
                            else {
                                if (spec.tiers() > 1) containers(pose, lip, shape, x0, x1, y0, y1, spec.jets(), hx, hy, hz,
                                        (float) left / part.layers, lit, overlay);
                                for (int j = 1; j < spec.jets(); j++) {
                                    float low = Mth.lerp((float) j / spec.jets(), y0, y1), high = Mth.lerp((j + 1F) / spec.jets(), y0, y1);
                                    line(pose, seam, lip, shape, x0, x1, low, Math.min(SEAM, (high - low) * 0.3F), hz, (float) left / part.layers, lit, overlay);
                                }
                                for (int l = 0; l < left; l++) element(pose, paint, lip, seam, shape, x0, x1, y0, y1, hz, l, part.layers, lit, overlay);
                                if (!spec.fragile() && spec.tiers() <= 1 && spec.jets() <= 1) {
                                    bolts(pose, new Paint(buffers, metal, thermal ? heat : 0xFF000000 | BOLT, null, null), shape,
                                            x0, x1, y0, y1, hz, (float) left / part.layers, lit, overlay);
                                }
                            }
                        }
                    }
                }
            }
            poseStack.popPose();
        }
    }

    private static RenderType surface(String name) {
        return RenderType.entitySolid(ModernArsenal.id("textures/misc/" + name + ".png"));
    }

    /** A bolt head in from each corner of a cell's lid, {@code share} of the depth up. */
    private static void bolts(PoseStack.Pose pose, Paint steel, EraShape shape, float x0, float x1, float y0, float y1,
                              float hz, float share, int light, int overlay) {
        float size = Math.min(BOLT_SIZE, Math.min(x1 - x0, y1 - y0) * 0.14F);
        float inset = size * 1.8F;
        for (float x : new float[] {x0 + inset, x1 - inset}) {
            for (float y : new float[] {y0 + inset, y1 - inset}) {
                float lid = -hz + ((float) shape.front(x, y) + hz) * share;
                float top = lid + size * 0.5F;
                prism(pose, steel, x - size / 2, x + size / 2, y - size / 2, y + size / 2, lid - size, top, top, light, overlay);
            }
        }
    }

    /**
     * The grey the thermal picture reads as the parts' heat: a surface in the thermal lightmap at their light, warmed
     * as much as the body under them. Drawn full bright, so the grey is the heat.
     */
    private static int heat(ClientLevel level, EraNodeBlockEntity node, int light) {
        float cold = ThermalView.lightmap(LightTexture.block(light), LightTexture.sky(light), false) * ALBEDO;
        int v = Math.round(Mth.clamp(cold + BodyHeat.warmth(level, node.getBlockPos()), 0, 0.95F) * 255);
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /**
     * How faces are filled: a flat colour, or a {@code cover} tinted by the colour and laid over the panel the part is
     * in. The buffer is asked for at each face: asking for another render type ends the one before.
     */
    private record Paint(MultiBufferSource buffers, RenderType type, int colour, @Nullable Cover cover, Run @Nullable [] runs) {

        VertexConsumer out() {
            return buffers.getBuffer(type);
        }

        Paint on(Run[] runs) {
            return new Paint(buffers, type, colour, cover, runs);
        }
    }

    private static boolean glassy(BlockState material) {
        return ItemBlockRenderTypes.getChunkRenderType(material) == RenderType.translucent();
    }

    /**
     * The bolting strip past each short end, as on a Kontakt-1 brick: a bolt head at each corner, a hole in the middle,
     * an open slot on either side of it, and the step of the case above.
     */
    private static void tabs(PoseStack.Pose pose, Paint paint, Paint dark, float hx, float hy, float hz, float flange,
                             int light, int overlay) {
        float zf = -hz + Math.min(TAB, hz);
        float step = -hz + 2 * hz * 0.4F;
        float bolt = Math.min(flange * 0.55F, hy * 0.26F);
        for (int side = -1; side <= 1; side += 2) {
            strip(pose, paint, side, hx, flange * 0.3F, -hy, hy, -hz, step, light, overlay);
            // the outer edge bows out: the middle reaches farthest, the slots are cut back
            strip(pose, paint, side, hx, flange, -hy * 0.3F, hy * 0.3F, -hz, zf, light, overlay);
            for (int end = -1; end <= 1; end += 2) {
                strip(pose, paint, side, hx, flange * 0.45F, end * hy * 0.3F, end * hy * 0.5F, -hz, zf, light, overlay);
                strip(pose, paint, side, hx, flange * 0.9F, end * hy * 0.5F, end * hy * 0.96F, -hz, zf, light, overlay);
                // two crossed boxes make the head many-sided
                float bx = side * (hx + flange * 0.62F), by = end * hy * 0.72F;
                float top = zf + bolt * 0.45F;
                prism(pose, dark, bx - bolt / 2, bx + bolt / 2, by - bolt * 0.3F, by + bolt * 0.3F, zf, top, top, light, overlay);
                prism(pose, dark, bx - bolt * 0.3F, bx + bolt * 0.3F, by - bolt / 2, by + bolt / 2, zf, top, top, light, overlay);
            }
            float cx = side * (hx + flange * 0.65F), hole = bolt * 0.35F, over = zf + 1e-3F;
            quad(pose, dark, Direction.SOUTH, light, overlay, 0, 0, 1, cx - hole, -hole, over, cx + hole, -hole, over,
                    cx + hole, hole, over, cx - hole, hole, over);
        }
    }

    /** A piece of the strip from the case's end at {@code side} out by {@code out}, between {@code ya} and {@code yb}. */
    private static void strip(PoseStack.Pose pose, Paint paint, int side, float hx, float out, float ya, float yb,
                              float zb, float zf, int light, int overlay) {
        float inner = side * hx, outer = side * (hx + out);
        prism(pose, paint, Math.min(inner, outer), Math.max(inner, outer), Math.min(ya, yb), Math.max(ya, yb), zb, zf, zf,
                light, overlay);
    }

    /**
     * Layer {@code l} of {@code layers} of one cell of a stretched module: its body with the lid on top, the lid's
     * edges bevelled, so that the light more than their shade tells the cells apart; the layers stand apart by a groove.
     */
    private static void element(PoseStack.Pose pose, Paint lid, Paint lip, Paint groove, EraShape shape, float x0, float x1, float y0,
                                float y1, float hz, int l, int layers, int light, int overlay) {
        float[] back = surface(shape, x0, x1, y0, y1, hz, (float) l / layers);
        float[] front = surface(shape, x0, x1, y0, y1, hz, (l + 1F) / layers);
        float thin = Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) thin = Math.min(thin, front[i] - back[i]);
        float recess = Math.min(SEAM, thin / 3);
        float ix = Math.min(SEAM, (x1 - x0) / 4), iy = Math.min(SEAM, (y1 - y0) / 4);
        float a0 = x0 + ix, a1 = x1 - ix, b0 = y0 + iy, b1 = y1 - iy;
        float[] low = back;
        if (l > 0) {
            low = raised(back, recess);
            prism(pose, groove, a0, a1, b0, b1, back, low, light, overlay);
        }
        float[] rim = raised(front, -recess), top = surface(shape, a0, a1, b0, b1, hz, (l + 1F) / layers);
        sides(pose, lid, x0, x1, y0, y1, low, rim, light, overlay);
        float kx = (top[0] - top[1]) / (a1 - a0), ky = (top[0] - top[3]) / (b1 - b0);
        float len = (float) Math.sqrt(kx * kx + ky * ky + 1);
        Vector3f flat = new Vector3f(kx / len, ky / len, 1 / len);
        quad(pose, lid, Direction.SOUTH, light, overlay, flat, flat, a0, b0, top[0], a1, b0, top[1], a1, b1, top[2], a0, b1, top[3]);
        Vector3f[] outer = {new Vector3f(x0, y0, rim[0]), new Vector3f(x1, y0, rim[1]), new Vector3f(x1, y1, rim[2]), new Vector3f(x0, y1, rim[3])};
        Vector3f[] inner = {new Vector3f(a0, b0, top[0]), new Vector3f(a1, b0, top[1]), new Vector3f(a1, b1, top[2]), new Vector3f(a0, b1, top[3])};
        for (int k = 0; k < 4; k++) {
            Vector3f a = outer[k], b = outer[(k + 1) % 4], c = inner[(k + 1) % 4], d = inner[k];
            Vector3f normal = b.sub(a, new Vector3f()).cross(d.sub(a, new Vector3f())).normalize();
            quad(pose, lip, Direction.SOUTH, light, overlay, normal, flat, a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z);
        }
    }

    /** The groove between two charges on a cell's lid, {@code wide} about {@code y}: its upper side in shade, its lower one in light. */
    private static void line(PoseStack.Pose pose, Paint upper, Paint lower, EraShape shape, float x0, float x1, float y, float wide,
                             float hz, float share, int light, int overlay) {
        float a0 = Mth.lerp(0.03F, x0, x1), a1 = Mth.lerp(0.97F, x0, x1);
        for (int half = 0; half < 2; half++) {
            float b0 = y + (half - 1) * wide / 2, b1 = b0 + wide / 2;
            float[] z = raised(surface(shape, a0, a1, b0, b1, hz, share), 1e-3F);
            quad(pose, half == 0 ? lower : upper, Direction.SOUTH, light, overlay, 0, 0, 1,
                    a0, b0, z[0], a1, b0, z[1], a1, b1, z[2], a0, b1, z[3]);
        }
    }

    /** The slanting edges of a cell's leaning containers on the module's sides, those that start below the cell too. */
    private static void containers(PoseStack.Pose pose, Paint paint, EraShape shape, float x0, float x1, float y0, float y1, int jets,
                                   float hx, float hy, float hz, float share, int light, int overlay) {
        float pitch = (y1 - y0) / jets, wide = Math.min(SEAM, pitch * 0.3F);
        for (int side = -1; side <= 1; side += 2) {
            float x = side < 0 ? x0 : x1;
            if (Math.abs(x) < hx - 1e-3F) continue;
            for (int j = jets - 1; ; j--) {
                float low = y0 + j * pitch;
                float face = (float) shape.front(x, Math.max(low, -hy));
                if (low + (face + hz) * EraSpec.LEAN <= y0) break;
                float back = Math.max(-hz, face - (y1 - wide - low) / EraSpec.LEAN);
                float front = Math.min(Mth.lerp(share, -hz, face), face - (y0 - low) / EraSpec.LEAN);
                if (front <= back) continue;
                float top = low + (face - back) * EraSpec.LEAN, bottom = low + (face - front) * EraSpec.LEAN;
                float out = x + side * 1e-3F;
                if (side > 0) quad(pose, paint, Direction.EAST, light, overlay, 1, 0, 0, out, top, back, out, top + wide, back,
                        out, bottom + wide, front, out, bottom, front);
                else quad(pose, paint, Direction.WEST, light, overlay, -1, 0, 0, out, bottom, front, out, bottom + wide, front,
                        out, top + wide, back, out, top, back);
            }
        }
    }

    /** The front's z over the corners (x0 y0, x1 y0, x1 y1, x0 y1) at {@code share} of the depth. */
    private static float[] surface(EraShape shape, float x0, float x1, float y0, float y1, float hz, float share) {
        return new float[] {-hz + ((float) shape.front(x0, y0) + hz) * share, -hz + ((float) shape.front(x1, y0) + hz) * share,
                -hz + ((float) shape.front(x1, y1) + hz) * share, -hz + ((float) shape.front(x0, y1) + hz) * share};
    }

    private static float[] raised(float[] z, float by) {
        return new float[] {z[0] + by, z[1] + by, z[2] + by, z[3] + by};
    }

    /** A soft packet: a cushion bulging from its back, a flap over the top and two straps that hang below it. */
    private static void packet(PoseStack.Pose pose, Paint canvas, Paint strap, float x0, float x1, float y0, float y1,
                               float hz, int light, int overlay) {
        float w = x1 - x0, h = y1 - y0;
        float belly = hz * 0.4F;
        float flap = y1 - h * 0.14F;
        prism(pose, canvas, x0, x1, y0, y1, -hz, belly, belly, light, overlay);
        prism(pose, canvas, x0 + w * 0.09F, x1 - w * 0.09F, y0 + h * 0.05F, flap, belly, hz, hz, light, overlay);
        prism(pose, canvas, x0, x1, flap, y1, belly, hz + STRAP, hz + STRAP, light, overlay);
        for (float at : new float[] {0.25F, 0.69F}) {
            float x = x0 + w * at;
            prism(pose, strap, x, x + w * 0.06F, y0 - h * 0.07F, flap + h * 0.04F, hz, hz + STRAP * 2, hz + STRAP * 2,
                    light, overlay);
        }
    }

    /** A box from back {@code zb} to a front that may slope from {@code f0} at {@code x0} to {@code f1} at {@code x1}. */
    private static void prism(PoseStack.Pose pose, Paint paint, float x0, float x1, float y0, float y1, float zb,
                              float f0, float f1, int light, int overlay) {
        prism(pose, paint, x0, x1, y0, y1, new float[] {zb, zb, zb, zb}, new float[] {f0, f1, f1, f0}, light, overlay);
    }

    /** The same between two sloped faces, {@code b} and {@code f} over the corners x0 y0, x1 y0, x1 y1, x0 y1. */
    private static void prism(PoseStack.Pose pose, Paint paint, float x0, float x1, float y0, float y1,
                              float[] b, float[] f, int light, int overlay) {
        float kx = (f[0] - f[1]) / (x1 - x0);
        float ky = (f[0] - f[3]) / (y1 - y0);
        float len = (float) Math.sqrt(kx * kx + ky * ky + 1);
        sides(pose, paint, x0, x1, y0, y1, b, f, light, overlay);
        quad(pose, paint, Direction.SOUTH, light, overlay, kx / len, ky / len, 1 / len, x0, y0, f[0], x1, y0, f[1], x1, y1, f[2], x0, y1, f[3]);
    }

    /** All of it but the front. */
    private static void sides(PoseStack.Pose pose, Paint paint, float x0, float x1, float y0, float y1, float[] b, float[] f,
                              int light, int overlay) {
        quad(pose, paint, Direction.NORTH, light, overlay, 0, 0, -1, x0, y1, b[3], x1, y1, b[2], x1, y0, b[1], x0, y0, b[0]);
        quad(pose, paint, Direction.EAST, light, overlay, 1, 0, 0, x1, y0, b[1], x1, y1, b[2], x1, y1, f[2], x1, y0, f[1]);
        quad(pose, paint, Direction.WEST, light, overlay, -1, 0, 0, x0, y0, f[0], x0, y1, f[3], x0, y1, b[3], x0, y0, b[0]);
        quad(pose, paint, Direction.UP, light, overlay, 0, 1, 0, x0, y1, f[3], x1, y1, f[2], x1, y1, b[2], x0, y1, b[3]);
        quad(pose, paint, Direction.DOWN, light, overlay, 0, -1, 0, x0, y0, b[0], x1, y0, b[1], x1, y0, f[1], x0, y0, f[0]);
    }

    private static void quad(PoseStack.Pose pose, Paint paint, Direction side, int light, int overlay,
                             float nx, float ny, float nz, float... v) {
        Vector3f normal = new Vector3f(nx, ny, nz);
        quad(pose, paint, side, light, overlay, normal, normal, v);
    }

    /**
     * One face from corners {@code v} (4 points, x y z each). A block's texture lies on it at its own scale and upright,
     * from the edges of the panel ({@link GridCut}), joined to the textures next to it if the block's model does so.
     * It is laid as on a face of normal {@code lie}, when this one leans off it.
     */
    private static void quad(PoseStack.Pose pose, Paint paint, Direction side, int light, int overlay,
                             Vector3f normal, Vector3f lie, float... v) {
        float nx = normal.x, ny = normal.y, nz = normal.z;
        VertexConsumer out = paint.out();
        if (paint.cover == null) {
            float a = (float) Mth.length(v[3] - v[0], v[4] - v[1], v[5] - v[2]);
            float b = (float) Mth.length(v[9] - v[0], v[10] - v[1], v[11] - v[2]);
            for (int i = 0; i < 12; i += 3) {
                out.addVertex(pose, v[i], v[i + 1], v[i + 2]).setColor(paint.colour).setUv(i == 3 || i == 6 ? a : 0, i >= 6 ? b : 0)
                        .setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
            }
            return;
        }
        Run[] runs = paint.runs;
        boolean front = side.getAxis() == Direction.Axis.Z;
        // a sloped front is longer than it looks from ahead
        float kx = front ? (float) Mth.length(1, lie.x / lie.z) : 1, ky = front ? (float) Mth.length(1, lie.y / lie.z) : 1;
        float[] corners = new float[4 * GridCut.STRIDE];
        for (int i = 0; i < 4; i++) {
            int at = i * GridCut.STRIDE;
            System.arraycopy(v, i * 3, corners, at, 3);
            corners[at + 3] = side.getAxis() == Direction.Axis.X ? v[i * 3 + 2] : v[i * 3] * kx;
            corners[at + 4] = side.getAxis() == Direction.Axis.Y ? v[i * 3 + 2] : -v[i * 3 + 1] * ky;
        }
        Run across = side.getAxis() == Direction.Axis.X ? runs[2] : scaled(runs[0], kx);
        Run down = side.getAxis() == Direction.Axis.Y ? runs[2] : scaled(runs[1], -ky);
        paint.cover.lay(side, corners, across, down, (piece, skin) -> {
            int colour = FastColor.ARGB32.multiply(paint.colour, paint.cover.colour(skin.tint()));
            GridCut.quads(piece, i -> out.addVertex(pose, piece[i], piece[i + 1], piece[i + 2]).setColor(colour)
                    .setUv(skin.u(piece[i + 3], piece[i + 4]), skin.v(piece[i + 3], piece[i + 4])).setOverlay(overlay).setLight(light)
                    .setNormal(pose, nx, ny, nz));
        });
    }

    /** The run as long as the sloped face shows it, turned over by a {@code by} below 0. */
    private static Run scaled(Run run, float by) {
        return by > 0 ? new Run(run.low() * by, run.high() * by) : new Run(run.high() * by, run.low() * by);
    }

    @Override
    public AABB getRenderBoundingBox(EraNodeBlockEntity node) {
        return node.bounds();
    }

    @Override
    public boolean shouldRenderOffScreen(EraNodeBlockEntity node) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
