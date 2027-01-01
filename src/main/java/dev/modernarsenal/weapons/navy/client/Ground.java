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
import dev.modernarsenal.optics.SightKeys;
import dev.modernarsenal.optics.client.SightLooks;
import dev.modernarsenal.optics.sight.Look;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;

import java.util.List;
import java.util.LinkedHashMap;

/**
 * The land under a monitor's picture: a square map with the north up, of which the scope shows a round piece, turned.
 * What only a day channel saw has the colours of a map, what only a thermal one saw those of its palette, and what
 * both saw is the day picture with the warm things lit, as a fused sight shows it.
 */
final class Ground {

    private static final int MOST = 16384, PIXELS = 512, EDGES = 72, MASK = (1 << MonitorTerrain.SIDE) - 1;
    private static final long REDRAW = 250, WAIT = 2000;
    /** Pixels of the picture to a cell of the map, and the least side of it. */
    private static final int SHARPNESS = 3, LEAST_PIXELS = 64;
    /** The grain of a thermal picture, in levels of a channel. */
    private static final float HEAT_GRAIN = 10;
    /** The map reaches this much past the scope, to last while the vehicle moves; a scale this much smaller calls for a finer one. */
    private static final double MARGIN = 1.2, LOOSE = 1.7;
    /** A little dimmed, for the marks to stand out; no cast of its own, the colours are the channel's. */
    private static final int TINT = 0xFFD8D8D8;

    private final LinkedHashMap<Long, MonitorTerrain.Tile> tiles = new LinkedHashMap<>();
    /** Goes up with every news of the land, for the pictures to tell they are behind. */
    private int news;
    private List<String> looks = List.of();
    /** Of the looks as this painting finds them; one is still being read, so paint again. */
    private Shade[] day = new Shade[0], heat = new Shade[0];
    /** The grain of the cell coloured last, in levels of a channel. */
    private float rough;

    /** One viewer's painting of the land: each keeps its own, or two that look at different places repaint each other's all the time. */
    static final class Picture {

        private DynamicTexture texture;
        private int seen;
        private long drawn;
        /** What it covers: its middle and half its side, blocks. */
        private double midX, midZ, half;
        private boolean waiting;

        void close() {
            if (texture != null) texture.close();
            texture = null;
        }
    }

    /** One look ready for use: a day tone, null for true colours; a sight's own thermal colours, or the palette. */
    private record Shade(Look.Day tone, Look own, ThermalPalette palette) {

        static Shade of(String key, boolean thermal, boolean[] waiting) {
            Look look = SightLooks.of(key, thermal);
            if (look == null) {
                waiting[0] = true;
                look = Look.NONE;
            }
            return new Shade(look.day(), look.thermal() == null ? null : look, SightKeys.palette(key));
        }

        int warmth(float t) {
            return own != null ? own.heat(t) : Ground.heat(palette, t);
        }
    }

    /** The colour a thermal channel of this look gives so much warmth. */
    static int warm(String look, float warmth) {
        return Shade.of(look, true, new boolean[1]).warmth(warmth);
    }

    void take(MonitorTerrain sent) {
        looks = sent.looks();
        for (MonitorTerrain.Tile tile : sent.tiles()) {
            tiles.remove(tile.at());
            tiles.put(tile.at(), tile);
            if (tiles.size() > MOST) tiles.pollFirstEntry();
            news++;
        }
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
    void draw(Picture p, GuiGraphics g, int cx, int cy, int r, double x, double z, float heading, float range) {
        if (tiles.isEmpty()) return;
        long now = System.currentTimeMillis(), age = now - p.drawn;
        boolean off = Math.max(Math.abs(x - p.midX), Math.abs(z - p.midZ)) + range > p.half;
        if (p.texture == null || off || p.seen != news && age > REDRAW || p.half > range * MARGIN * LOOSE && age > REDRAW || p.waiting && age > WAIT) {
            p.midX = x;
            p.midZ = z;
            p.half = range * MARGIN;
            p.drawn = now;
            p.seen = news;
            paint(p);
        }
        g.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, p.texture.getId());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder fan = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX_COLOR);
        vertex(p, fan, pose, cx, cy, x, z);
        for (int i = EDGES; i >= 0; i--) {
            double a = Math.TAU * i / EDGES, bearing = a + Math.toRadians(heading);
            vertex(p, fan, pose, (float) (cx + Math.sin(a) * r), (float) (cy - Math.cos(a) * r), x + Math.sin(bearing) * range, z - Math.cos(bearing) * range);
        }
        BufferUploader.drawWithShader(fan.buildOrThrow());
    }

    private static void vertex(Picture p, BufferBuilder fan, Matrix4f pose, float px, float py, double x, double z) {
        fan.addVertex(pose, px, py, 0).setUv((float) ((x - p.midX) / p.half / 2 + 0.5), (float) ((z - p.midZ) / p.half / 2 + 0.5)).setColor(TINT);
    }

    private void paint(Picture p) {
        // no finer than the map itself: close up a few hundred cells are all there is to paint
        int cells = Mth.ceil(2 * p.half / (1 << MonitorTerrain.CELL));
        int size = Mth.clamp(Mth.smallestEncompassingPowerOfTwo(cells * SHARPNESS), LEAST_PIXELS, PIXELS);
        if (p.texture != null && p.texture.getPixels().getWidth() != size) p.close();
        if (p.texture == null) p.texture = new DynamicTexture(size, size, false);
        NativeImage image = p.texture.getPixels();
        boolean[] unread = new boolean[1];
        day = looks.stream().map(key -> Shade.of(key, false, unread)).toArray(Shade[]::new);
        heat = looks.stream().map(key -> Shade.of(key, true, unread)).toArray(Shade[]::new);
        p.waiting = unread[0];
        double step = 2 * p.half / size;
        for (int j = 0; j < size; j++) {
            int z = Mth.floor(p.midZ - p.half + (j + 0.5) * step) >> MonitorTerrain.CELL;
            long at = ChunkPos.INVALID_CHUNK_POS;
            MonitorTerrain.Tile tile = null;
            // pixels of one cell lie side by side: its colour is worked out once, only the grain for each
            int last = Integer.MIN_VALUE, colour = 0;
            for (int i = 0; i < size; i++) {
                int x = Mth.floor(p.midX - p.half + (i + 0.5) * step) >> MonitorTerrain.CELL;
                if (x != last) {
                    last = x;
                    long key = ChunkPos.asLong(x >> MonitorTerrain.SIDE, z >> MonitorTerrain.SIDE);
                    if (key != at) {
                        at = key;
                        tile = tiles.get(key);
                    }
                    rough = 0;
                    colour = tile == null ? 0 : pixel(tile, (z & MASK) << MonitorTerrain.SIDE | x & MASK);
                }
                image.setPixelRGBA(i, j, rough == 0 ? colour : grained(colour, grain(i, j) * rough));
            }
        }
        p.texture.upload();
    }

    /** The sensor's grain, -0.5 to 0.5, still from one painting to the next. */
    private static float grain(int i, int j) {
        int n = (i * 374761393 + j * 668265263) ^ 0x5bf03635;
        n = (n ^ n >>> 13) * 1274126177;
        return (n >>> 24) / 255f - 0.5f;
    }

    /** As the image wants it: ABGR. */
    private int pixel(MonitorTerrain.Tile tile, int cell) {
        if (tile.colours()[cell] == 0) return 0;
        int colour = MapColor.getColorFromPackedId(tile.colours()[cell]), flags = tile.flags()[cell];
        boolean hot = (flags & MonitorTerrain.HOT) != 0, thermal = (flags & MonitorTerrain.THERMAL) != 0;
        if (!thermal || (flags & MonitorTerrain.DAY) != 0 && !hot) {
            Shade shade = shade(day, tile.day()[cell]);
            if (shade == null || shade.tone() == null) return colour;
            rough = shade.tone().grain() * 255;
            return swap(shade.tone().apply(swap(colour)));
        }
        // without heat of its own the land shows how it took up the sun's: by how light it is
        float warmth = hot ? 0.95f : 0.1f + 0.5f * ((colour & 0xFF) * 3 + (colour >> 8 & 0xFF) * 6 + (colour >> 16 & 0xFF)) / 2550;
        if (!hot) rough = HEAT_GRAIN;
        Shade shade = shade(heat, tile.heat()[cell]);
        return swap(shade == null ? heat(ThermalPalette.WHITE_HOT, warmth) : shade.warmth(warmth));
    }

    private static Shade shade(Shade[] of, byte look) {
        int at = look & 0xFF;
        return at < of.length ? of[at] : null;
    }

    private static int grained(int argb, float by) {
        int out = argb & 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) out |= Mth.clamp((argb >> shift & 0xFF) + Math.round(by), 0, 255) << shift;
        return out;
    }

    /** ARGB to ABGR and back. */
    private static int swap(int c) {
        return c & 0xFF00FF00 | c >> 16 & 0xFF | (c & 0xFF) << 16;
    }
}
