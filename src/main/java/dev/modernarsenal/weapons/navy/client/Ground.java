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
    /** Dimmed, for the marks to stand out. */
    private static final int TINT = 0xFF8C9C94;
    /** Ironbow from cold to hot. */
    private static final int[] IRON = {0x08051E, 0x2E0F6E, 0x861E8C, 0xD2385A, 0xF57D1E, 0xFFD23C, 0xFFF8DC};

    private final LinkedHashMap<Long, MonitorTerrain.Tile> tiles = new LinkedHashMap<>();
    private DynamicTexture texture;
    private boolean fresh;
    private long drawn;
    /** What the map covers: its middle and half its side, blocks. */
    private double midX, midZ, half;
    private ThermalPalette palette = ThermalPalette.WHITE_HOT;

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

    /** The colour of this much warmth, 0 to 1, as ARGB. */
    static int heat(ThermalPalette palette, float heat) {
        int level = Math.round(Mth.clamp(heat, 0, 1) * 255);
        if (palette == ThermalPalette.WHITE_HOT) return 0xFF000000 | level << 16 | level << 8 | level;
        if (palette == ThermalPalette.GREEN) return 0xFF000000 | level / 5 << 16 | level << 8 | level / 4;
        float at = Mth.clamp(heat, 0, 1) * (IRON.length - 1);
        int low = Math.min((int) at, IRON.length - 2);
        return 0xFF000000 | mix(IRON[low], IRON[low + 1], at - low);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF)), g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
        return r << 16 | g << 8 | Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
    }

    /** {@code heading} is what the top of the scope looks at, {@code range} the blocks to its edge. */
    void draw(GuiGraphics g, int cx, int cy, int r, double x, double z, float heading, float range, ThermalPalette thermal) {
        if (tiles.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean off = Math.max(Math.abs(x - midX), Math.abs(z - midZ)) + range > half;
        fresh |= thermal != palette;
        palette = thermal;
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
                image.setPixelRGBA(i, j, tile == null ? 0 : pixel(tile, (z & MASK) << MonitorTerrain.SIDE | x & MASK));
            }
        }
        texture.upload();
    }

    /** As the image wants it: ABGR. */
    private int pixel(MonitorTerrain.Tile tile, int cell) {
        if (tile.colours()[cell] == 0) return 0;
        int day = MapColor.getColorFromPackedId(tile.colours()[cell]), flags = tile.flags()[cell];
        boolean hot = (flags & MonitorTerrain.HOT) != 0, thermal = (flags & MonitorTerrain.THERMAL) != 0;
        if (!thermal || (flags & MonitorTerrain.DAY) != 0 && !hot) return day;
        // without heat of its own the land shows how it took up the sun's: by how light it is
        float warmth = hot ? 0.95f : 0.1f + 0.5f * ((day & 0xFF) * 3 + (day >> 8 & 0xFF) * 6 + (day >> 16 & 0xFF)) / 2550;
        int argb = heat(palette, warmth);
        return argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16;
    }
}
