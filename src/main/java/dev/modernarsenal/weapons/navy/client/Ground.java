package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.weapons.navy.MonitorTerrain;
import dev.modernarsenal.optics.client.TvView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;

/**
 * The land under a monitor's picture: a square map with the north up, of which the scope shows a round piece, turned.
 * What only a day channel saw has the colours of a map, what only a thermal one saw those of its palette, and what
 * both saw is the day picture with the warm things lit, as a fused sight shows it.
 */
final class Ground {

    private static final int MOST = 16384, PIXELS = 512, EDGES = 72, MASK = (1 << MonitorTerrain.SIDE) - 1;
    private static final long REDRAW = 250;
    /** The map reaches this much past the scope, to last while the vehicle moves; a scale this much smaller calls for a finer one. */
    private static final double MARGIN = 1.2, LOOSE = 1.7;
    /** A little dimmed, for the marks to stand out; no cast of its own, the colours are the channel's. */
    private static final int TINT = 0xFFD8D8D8;

    private final LinkedHashMap<Long, MonitorTerrain.Tile> tiles = new LinkedHashMap<>();
    private DynamicTexture texture;
    private boolean fresh;
    private long drawn;
    /** What the map covers: its middle and half its side, blocks. */
    private double midX, midZ, half;
    private ThermalPalette palette = ThermalPalette.WHITE_HOT;
    /** The day channels are television cameras: black and white, washed out. */
    private boolean television;

    void take(Iterable<MonitorTerrain.Tile> news) {
        for (MonitorTerrain.Tile tile : news) {
            tiles.remove(tile.at());
            tiles.put(tile.at(), tile);
            if (tiles.size() > MOST) tiles.pollFirstEntry();
            fresh = true;
        }
    }

    void close() {
        if (texture != null) texture.close();
        texture = null;
    }

    /** Whether the land at a point of the world is on the map. */
    boolean known(int x, int z) {
        MonitorTerrain.Tile tile = tiles.get(ChunkPos.asLong(x >> MonitorTerrain.CELL >> MonitorTerrain.SIDE, z >> MonitorTerrain.CELL >> MonitorTerrain.SIDE));
        return tile != null && tile.colours()[((z >> MonitorTerrain.CELL) & MASK) << MonitorTerrain.SIDE | (x >> MonitorTerrain.CELL) & MASK] != 0;
    }

    /** The colour of this much warmth, 0 to 1, as ARGB: the palettes of the thermal shader, to the letter. */
    static int heat(ThermalPalette palette, float heat) {
        float t = Mth.clamp(heat, 0, 1);
        if (palette == ThermalPalette.WHITE_HOT) {
            float v = 0.16f + 0.84f * (float) Math.pow(t, 0.8);
            return rgb(v, v, v);
        }
        if (palette == ThermalPalette.GREEN) {
            float v = 0.06f + 0.94f * (float) Math.pow(t, 0.9);
            return rgb(0.12f * v, v, 0.3f * v);
        }
        float a = smooth(0, 0.3f, t), b = smooth(0.25f, 0.55f, t), c = smooth(0.5f, 0.8f, t), d = smooth(0.8f, 1, t);
        float r = Mth.lerp(d, Mth.lerp(c, Mth.lerp(b, 0.35f * a, 0.85f), 1), 1);
        float green = Mth.lerp(d, Mth.lerp(c, Mth.lerp(b, 0, 0.1f), 0.6f), 1);
        float blue = Mth.lerp(d, Mth.lerp(c, Mth.lerp(b, Mth.lerp(a, 0.05f, 0.55f), 0.2f), 0), 0.85f);
        return rgb(r, green, blue);
    }

    private static float smooth(float from, float to, float t) {
        float x = Mth.clamp((t - from) / (to - from), 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static int rgb(float r, float g, float b) {
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    /** {@code heading} is what the top of the scope looks at, {@code range} the blocks to its edge. */
    void draw(GuiGraphics g, int cx, int cy, int r, double x, double z, float heading, float range, ThermalPalette thermal, boolean tv) {
        if (tiles.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean off = Math.max(Math.abs(x - midX), Math.abs(z - midZ)) + range > half;
        fresh |= thermal != palette || tv != television;
        palette = thermal;
        television = tv;
        if (texture == null || off || (fresh || half > range * MARGIN * LOOSE) && now - drawn > REDRAW) {
            midX = x;
            midZ = z;
            half = range * MARGIN;
            drawn = now;
            fresh = false;
            paint();
        }
        g.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture.getId());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder fan = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX_COLOR);
        vertex(fan, pose, cx, cy, x, z);
        for (int i = EDGES; i >= 0; i--) {
            double a = Math.TAU * i / EDGES, bearing = a + Math.toRadians(heading);
            vertex(fan, pose, (float) (cx + Math.sin(a) * r), (float) (cy - Math.cos(a) * r), x + Math.sin(bearing) * range, z - Math.cos(bearing) * range);
        }
        BufferUploader.drawWithShader(fan.buildOrThrow());
    }

    private void vertex(BufferBuilder fan, Matrix4f pose, float px, float py, double x, double z) {
        fan.addVertex(pose, px, py, 0).setUv((float) ((x - midX) / half / 2 + 0.5), (float) ((z - midZ) / half / 2 + 0.5)).setColor(TINT);
    }

    private void paint() {
        if (texture == null) texture = new DynamicTexture(PIXELS, PIXELS, false);
        NativeImage image = texture.getPixels();
        double step = 2 * half / PIXELS;
        for (int j = 0; j < PIXELS; j++) {
            int z = Mth.floor(midZ - half + (j + 0.5) * step) >> MonitorTerrain.CELL;
            long at = ChunkPos.INVALID_CHUNK_POS;
            MonitorTerrain.Tile tile = null;
            for (int i = 0; i < PIXELS; i++) {
                int x = Mth.floor(midX - half + (i + 0.5) * step) >> MonitorTerrain.CELL;
                long key = ChunkPos.asLong(x >> MonitorTerrain.SIDE, z >> MonitorTerrain.SIDE);
                if (key != at) {
                    at = key;
                    tile = tiles.get(key);
                }
                image.setPixelRGBA(i, j, tile == null ? 0 : pixel(tile, (z & MASK) << MonitorTerrain.SIDE | x & MASK, grain(i, j)));
            }
        }
        texture.upload();
    }

    /** The sensor's grain, -0.5 to 0.5, still from one painting to the next. */
    private static float grain(int i, int j) {
        int n = (i * 374761393 + j * 668265263) ^ 0x5bf03635;
        n = (n ^ n >>> 13) * 1274126177;
        return (n >>> 24) / 255f - 0.5f;
    }

    /** As the image wants it: ABGR. */
    private int pixel(MonitorTerrain.Tile tile, int cell, float grain) {
        if (tile.colours()[cell] == 0) return 0;
        int day = MapColor.getColorFromPackedId(tile.colours()[cell]), flags = tile.flags()[cell];
        boolean hot = (flags & MonitorTerrain.HOT) != 0, thermal = (flags & MonitorTerrain.THERMAL) != 0;
        if (!thermal || (flags & MonitorTerrain.DAY) != 0 && !hot) {
            if (!television) return day;
            int v = TvView.tone(swap(day)) & 0xFF;
            v = Mth.clamp(v + Math.round(grain * 8), 0, 255);
            return day & 0xFF000000 | v << 16 | v << 8 | v;
        }
        // without heat of its own the land shows how it took up the sun's: by how light it is
        float warmth = hot ? 0.95f : 0.1f + 0.5f * ((day & 0xFF) * 3 + (day >> 8 & 0xFF) * 6 + (day >> 16 & 0xFF)) / 2550 + grain * 0.05f;
        return swap(heat(palette, warmth));
    }

    /** ARGB to ABGR and back. */
    private static int swap(int c) {
        return c & 0xFF00FF00 | c >> 16 & 0xFF | (c & 0xFF) << 16;
    }
}
