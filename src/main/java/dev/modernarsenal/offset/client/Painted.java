package dev.modernarsenal.offset.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.modernarsenal.offset.OffsetBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A block's model covered with a material, as a copycat is: each face is drawn twice, first in the {@link Cover}, then in
 * the face texture's {@code _overlay} (the paint cut out), so only the details stay. And how a material's own model shows
 * on each side, for every cover.
 */
public final class Painted {

    private static final RandomSource RANDOM = RandomSource.create();

    private Painted() {}

    /**
     * Where a cell of a painted face takes the material's texture: atlas u and v at {@code a, b} (0..1 across the cell
     * along the face's u and v), and the tint index of its colour, -1 for none.
     */
    public record Skin(float u0, float ua, float ub, float v0, float va, float vb, int tint) {

        public float u(float a, float b) {
            return u0 + ua * a + ub * b;
        }

        public float v(float a, float b) {
            return v0 + va * a + vb * b;
        }
    }

    /**
     * How deep the far ends of a texture along u and v differ from its middle, blocks; {@code repeats} when the rest can
     * go on from block to block, else the near ends are framed as deep and only what is between goes on.
     */
    public record Frame(float u, float v, boolean repeats) {}

    /**
     * The material's skins for every side ({@link Direction#get3DDataValue()}) and every set of joined cells round a
     * cell (the bits of {@link GridCut.Piece#joins}).
     */
    public record Skins(Skin[][] skins, Frame[] frames, int[] tints) {

        public Frame frame(Direction side) {
            return frames[side.get3DDataValue()];
        }

        /** Every layer of the side, the lowest first. */
        public Skin[] layers(Direction side, int joins) {
            return skins[side.get3DDataValue() * 16 + joins];
        }
    }

    private record Cached(BakedModel model, Skins skins) {}

    private static final Map<BlockState, Cached> SKINS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The material's skins: its model asked for each side with the cells round it standing as blocks of the same
     * material, as copyfoxies asks a connected texture for a shape that is not a block.
     */
    public static Skins skins(BlockState material) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(material);
        Cached cached = SKINS.get(material);
        if (cached == null || cached.model != model) {
            Skin[][] skins = new Skin[6 * 16][];
            Frame[] frames = new Frame[6];
            for (Direction side : Direction.values()) {
                for (int joins = 0; joins < 16; joins++) {
                    skins[side.get3DDataValue() * 16 + joins] = skin(model, material, side, joins);
                }
                int first = side.get3DDataValue() * 16;
                frames[side.get3DDataValue()] = frame(Arrays.copyOfRange(skins, first, first + 16));
            }
            cached = new Cached(model, new Skins(skins, frames,
                    Arrays.stream(skins).flatMap(Arrays::stream).mapToInt(Skin::tint).distinct().toArray()));
            SKINS.put(material, cached);
        }
        return cached.skins;
    }

    /** Texels a texture is looked at with along each side. */
    private static final int TEXELS = 16;

    /** A connected texture is framed as deep as its pixels change much when it goes on there; any other by its looks. */
    private static Frame frame(Skin[][] joined) {
        float[][] tones = new float[16][];
        for (int joins = 0; joins < 16; joins++) tones[joins] = tones(joined[joins]);
        float[] out = new float[2];
        for (int axis = 0; axis < 2; axis++) {
            float[] change = new float[TEXELS];
            float most = 0;
            for (int joins = 0; joins < 16; joins++) {
                int bit = axis == 0 ? 2 : 8;
                if ((joins & bit) != 0) continue;
                for (int at = 0; at < TEXELS; at++) {
                    float sum = 0;
                    for (int k = 0; k < TEXELS; k++) {
                        int i = axis == 0 ? k * TEXELS + at : at * TEXELS + k;
                        sum += Math.abs(tones[joins][i] - tones[joins | bit][i]);
                    }
                    change[at] = Math.max(change[at], sum / TEXELS);
                    most = Math.max(most, change[at]);
                }
            }
            int deep = 0;
            while (most > 4 && deep < TEXELS && change[TEXELS - 1 - deep] > most * 0.1F) deep++;
            out[axis] = (float) deep / TEXELS;
        }
        float own = out[0] == 0 && out[1] == 0 ? framed(tones[0]) : 0;
        return own > 0 ? new Frame(own, own, false) : new Frame(out[0], out[1], true);
    }

    /** The depth of a frame drawn all round a plain middle, blocks: even lines that stand out from it; 0 if there is none. */
    private static float framed(float[] tones) {
        float middle = 0, squares = 0;
        int inset = 3, wide = TEXELS - 2 * inset;
        for (int y = inset; y < TEXELS - inset; y++) {
            for (int x = inset; x < TEXELS - inset; x++) {
                float tone = tones[y * TEXELS + x];
                middle += tone;
                squares += tone * tone;
            }
        }
        middle /= wide * wide;
        if (squares / (wide * wide) - middle * middle > 16 * 16) return 0;
        int last = TEXELS - 1, deepest = 0;
        // the first texel of each edge, the step along it and the step in from it
        int[][] edges = {{0, 1, TEXELS}, {last * TEXELS, 1, -TEXELS}, {0, TEXELS, 1}, {last, TEXELS, -1}};
        for (int[] edge : edges) {
            int deep = 0;
            while (deep <= inset && line(tones, edge[0] + deep * edge[2], edge[1], middle)) deep++;
            if (deep == 0 || deep > inset) return 0;
            deepest = Math.max(deepest, deep);
        }
        return (float) deepest / TEXELS;
    }

    private static boolean line(float[] tones, int from, int step, float middle) {
        float sum = 0, squares = 0;
        for (int k = 0; k < TEXELS; k++) {
            float tone = tones[from + k * step];
            sum += tone;
            squares += tone * tone;
        }
        float mean = sum / TEXELS;
        return Math.abs(mean - middle) >= 15 && squares / TEXELS - mean * mean <= 18 * 18;
    }

    /** How light the layers are together, 0..255, over the side; v runs down the rows. */
    private static float[] tones(Skin[] layers) {
        float[] out = new float[TEXELS * TEXELS];
        for (Skin skin : layers) {
            TextureAtlasSprite sprite = sprite(skin.u(0.5F, 0.5F), skin.v(0.5F, 0.5F));
            if (sprite == null) continue;
            int width = sprite.contents().width(), height = sprite.contents().height();
            for (int i = 0; i < out.length; i++) {
                float a = (i % TEXELS + 0.5F) / TEXELS, b = (i / TEXELS + 0.5F) / TEXELS;
                int x = (int) ((skin.u(a, b) - sprite.getU0()) / (sprite.getU1() - sprite.getU0()) * width);
                int y = (int) ((skin.v(a, b) - sprite.getV0()) / (sprite.getV1() - sprite.getV0()) * height);
                int rgba = sprite.getPixelRGBA(0, Math.clamp(x, 0, width - 1), Math.clamp(y, 0, height - 1));
                if (rgba >>> 24 > 16) out[i] = ((rgba & 255) + (rgba >> 8 & 255) + (rgba >> 16 & 255)) / 3F;
            }
        }
        return out;
    }

    /** The sprite at a place on the block atlas: a connected texture's quads keep the sprite they had before. */
    private static @Nullable TextureAtlasSprite sprite(float u, float v) {
        for (TextureAtlasSprite sprite : Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS).getTextures().values()) {
            if (u >= sprite.getU0() && u <= sprite.getU1() && v >= sprite.getV0() && v <= sprite.getV1()) return sprite;
        }
        return null;
    }

    private static final BlockPos AT = new BlockPos(0, 64, 0);

    private static Skin[] skin(BakedModel model, BlockState material, Direction side, int joins) {
        Direction.Axis axis = side.getAxis();
        Direction du = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        Direction dv = axis == Direction.Axis.Y ? Direction.SOUTH : Direction.DOWN;
        int[] us = {(joins & 1) != 0 ? -1 : 0, (joins & 2) != 0 ? 1 : 0};
        int[] vs = {(joins & 4) != 0 ? -1 : 0, (joins & 8) != 0 ? 1 : 0};
        Set<BlockPos> joined = new HashSet<>();
        for (int u : new int[]{us[0], 0, us[1]}) {
            for (int v : new int[]{vs[0], 0, vs[1]}) joined.add(AT.relative(du, u).relative(dv, v));
        }
        Joined level = new Joined(material, joined);
        List<BakedQuad> quads = model.getQuads(material, side, RANDOM,
                model.getModelData(level, AT, material, ModelData.EMPTY), null);
        List<Skin> layers = new ArrayList<>();
        for (BakedQuad quad : quads) {
            Skin skin = skin(quad, axis);
            if (skin != null) layers.add(skin);
        }
        if (!layers.isEmpty()) return layers.toArray(Skin[]::new);
        TextureAtlasSprite sprite = model.getParticleIcon(ModelData.EMPTY);
        return new Skin[] {new Skin(sprite.getU0(), sprite.getU1() - sprite.getU0(), 0, sprite.getV0(), 0, sprite.getV1() - sprite.getV0(), -1)};
    }

    /** How a quad lays its texture on the whole side; null when it covers only a part of it. */
    private static @Nullable Skin skin(BakedQuad quad, Direction.Axis axis) {
        int[] v = quad.getVertices();
        float[][] p = new float[4][4];
        float[] low = {1, 1}, high = {0, 0};
        for (int i = 0; i < 4; i++) {
            int at = i * IQuadTransformer.STRIDE;
            float x = Float.intBitsToFloat(v[at]), y = Float.intBitsToFloat(v[at + 1]), z = Float.intBitsToFloat(v[at + 2]);
            p[i][0] = axis == Direction.Axis.X ? z : x;
            p[i][1] = axis == Direction.Axis.Y ? z : 1 - y;
            p[i][2] = Float.intBitsToFloat(v[at + IQuadTransformer.UV0]);
            p[i][3] = Float.intBitsToFloat(v[at + IQuadTransformer.UV0 + 1]);
            for (int c = 0; c < 2; c++) {
                low[c] = Math.min(low[c], p[i][c]);
                high[c] = Math.max(high[c], p[i][c]);
            }
        }
        if (Math.min(high[0] - low[0], high[1] - low[1]) < 0.99F) return null;
        float a1 = p[1][0] - p[0][0], b1 = p[1][1] - p[0][1], a2 = p[2][0] - p[0][0], b2 = p[2][1] - p[0][1];
        float det = a1 * b2 - a2 * b1;
        if (Math.abs(det) < 1e-6F) return null;
        float[] uv = new float[6];
        for (int c = 0; c < 2; c++) {
            float d1 = p[1][2 + c] - p[0][2 + c], d2 = p[2][2 + c] - p[0][2 + c];
            float da = (d1 * b2 - d2 * b1) / det, db = (a1 * d2 - a2 * d1) / det;
            uv[c * 3] = p[0][2 + c] - da * p[0][0] - db * p[0][1];
            uv[c * 3 + 1] = da;
            uv[c * 3 + 2] = db;
        }
        return new Skin(uv[0], uv[1], uv[2], uv[3], uv[4], uv[5], quad.getTintIndex());
    }

    /** A world of nothing but the material, standing at {@code joined}. */
    private record Joined(BlockState material, Set<BlockPos> joined) implements BlockAndTintGetter {

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return joined.contains(pos) ? material : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return Fluids.EMPTY.defaultFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public float getShade(Direction side, boolean shade) {
            return 1;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return Minecraft.getInstance().level.getLightEngine();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return -1;
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }

    private static final Map<BakedModel, Map<Object, List<Cover.Vertex>>> MODELS = new WeakHashMap<>();
    /** How far the details stand off the cover, blocks: enough not to flicker with it. */
    private static final float RAISED = 5e-4F;

    /** Draws {@code model} over {@code host}'s material; false (nothing drawn) when it has none. */
    public static boolean render(OffsetBlockEntity host, BlockState state, BakedModel model, PoseStack.Pose pose,
                                 VertexConsumer buffer, int light, int overlay) {
        Cover cover = Cover.of(host);
        if (cover == null) return false;
        for (Cover.Vertex v : MODELS.computeIfAbsent(model, m -> new HashMap<>()).computeIfAbsent(cover.key(), k -> covered(state, model, cover))) {
            buffer.addVertex(pose, v.x(), v.y(), v.z()).setColor(v.color()).setUv(v.u(), v.v()).setOverlay(overlay).setLight(light)
                    .setNormal(pose, v.normal().x, v.normal().y, v.normal().z);
        }
        return true;
    }

    private static List<Cover.Vertex> covered(BlockState state, BakedModel model, Cover cover) {
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(state, null, RANDOM, ModelData.EMPTY, null));
        for (Direction side : Direction.values()) quads.addAll(model.getQuads(state, side, RANDOM, ModelData.EMPTY, null));
        List<Vector3f[]> faces = new ArrayList<>();
        List<Vector3f> normals = new ArrayList<>();
        for (BakedQuad quad : quads) {
            Vector3f[] corners = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                int at = i * IQuadTransformer.STRIDE;
                corners[i] = new Vector3f(Float.intBitsToFloat(quad.getVertices()[at]), Float.intBitsToFloat(quad.getVertices()[at + 1]),
                        Float.intBitsToFloat(quad.getVertices()[at + 2]));
            }
            faces.add(corners);
            normals.add(quad.getDirection().step());
        }
        float[][] extents = Cover.extents(faces, normals, Collections.nCopies(faces.size(), 0));
        List<Cover.Vertex> out = new ArrayList<>();
        for (int i = 0; i < extents.length; i++) {
            Vector3f normal = normals.get(i);
            cover.face(faces.get(i), normal, extents[i], 1, out);
            TextureAtlasSprite from = quads.get(i).getSprite(), to = overlay(from);
            if (to == null) continue;
            for (int k = 0; k < 4; k++) {
                int at = k * IQuadTransformer.STRIDE + IQuadTransformer.UV0;
                float u = (Float.intBitsToFloat(quads.get(i).getVertices()[at]) - from.getU0()) / (from.getU1() - from.getU0());
                float v = (Float.intBitsToFloat(quads.get(i).getVertices()[at + 1]) - from.getV0()) / (from.getV1() - from.getV0());
                Vector3f c = new Vector3f(normal).mul(RAISED).add(faces.get(i)[k]);
                out.add(new Cover.Vertex(c.x, c.y, c.z, -1, to.getU(u), to.getV(v), normal));
            }
        }
        return out;
    }

    /** The sprite's {@code _overlay} twin, or null when it has none: then the face is all paint. */
    private static TextureAtlasSprite overlay(TextureAtlasSprite sprite) {
        TextureAtlasSprite out = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(sprite.contents().name().withSuffix("_overlay"));
        return out.contents().name().equals(MissingTextureAtlasSprite.getLocation()) ? null : out;
    }
}
