package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.net.SystemPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

/**
 * The wheel of the channel's systems: held open with its key, the mouse picks a sector, letting go switches it. The
 * sectors keep their places, so there are at least {@link #SECTORS} of them.
 */
final class SystemWheel {

    private static final int SECTORS = 4;
    /** Of the screen height. */
    private static final float INNER = 0.13F, OUTER = 0.27F;
    /** How far the mouse goes from the middle to pick, and at most, gui pixels. */
    private static final double PICK = 12, REACH = 40;
    private static final double GAP = Math.toRadians(1.5);
    private static final int ARC = 24;

    private static final int BACK = 0xA0101010;
    private static final int EMPTY = 0x50101010;
    private static final int PICKED = 0xD0506070;
    private static final int ON = 0xFF5CE070;
    private static final int OFF = 0xFFE06050;
    private static final int DIM = 0xFF909090;

    private static boolean open;
    private static double x, y;

    static boolean open() {
        return open;
    }

    static void close() {
        open = false;
    }

    /** Every client tick in the sight: {@code held} is the wheel's key. */
    static void tick(Level level, boolean held) {
        if (held == open) return;
        open = held;
        if (held) {
            x = y = 0;
            return;
        }
        SightSystem picked = picked();
        if (picked != null && fitted(level, picked)) {
            SightSession.modulePos(level).ifPresent(pos -> PacketDistributor.sendToServer(new SystemPacket(pos, picked.ordinal())));
        }
    }

    static void move(double dx, double dy) {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        x += dx / scale;
        y += dy / scale;
        double d = Math.hypot(x, y);
        if (d > REACH) {
            x *= REACH / d;
            y *= REACH / d;
        }
    }

    private static int count() {
        return Math.max(SECTORS, SightSystem.values().length);
    }

    /** The sector under the mouse, the first one centred on the top, then clockwise; -1 in the middle. */
    private static int sector() {
        if (Math.hypot(x, y) < PICK) return -1;
        return Math.floorMod((int) Math.round(Math.atan2(x, -y) / (2 * Math.PI) * count()), count());
    }

    private static SightSystem picked() {
        int s = sector();
        return s >= 0 && s < SightSystem.values().length ? SightSystem.values()[s] : null;
    }

    private static boolean fitted(Level level, SightSystem system) {
        return SightSession.sightEntity(level).flatMap(sight -> SightSession.station(level).map(st -> system.fitted(sight, st)))
                .orElse(false);
    }

    static void render(GuiGraphics g, int w, int h, OpticsModuleBlockEntity module) {
        if (!open || module == null) return;
        Level level = module.getLevel();
        SightSystem[] systems = SightSystem.values();
        int n = count();
        double cx = w / 2.0, cy = h / 2.0, step = 2 * Math.PI / n;
        Matrix4f pose = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < n; i++) {
            boolean real = i < systems.length;
            double from = (i - 0.5) * step + GAP, to = (i + 0.5) * step - GAP;
            ring(buf, pose, cx, cy, h * INNER, h * OUTER, from, to, !real ? EMPTY : i == sector() ? PICKED : BACK);
            if (real) {
                int mark = !fitted(level, systems[i]) ? DIM : module.system(systems[i]) ? ON : OFF;
                ring(buf, pose, cx, cy, h * OUTER, h * (OUTER + 0.008F), from, to, mark);
            }
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        float mid = h * (INNER + OUTER) / 2, line = h * 0.022F;
        for (int i = 0; i < systems.length; i++) {
            float tx = (float) (cx + Math.sin(i * step) * mid), ty = (float) (cy - Math.cos(i * step) * mid);
            boolean fitted = fitted(level, systems[i]), on = module.system(systems[i]);
            SightOverlay.text(g, systems[i].label().getString(), tx, ty - line * 0.7F, line, fitted ? 0xFFF0F0F0 : DIM);
            SightOverlay.text(g, !fitted ? systems[i].missing().getString()
                    : I18n.get(on ? "options.on" : "options.off"),
                    tx, ty + line * 0.7F, line, !fitted ? DIM : on ? ON : OFF);
        }
    }

    private static void ring(BufferBuilder buf, Matrix4f pose, double cx, double cy, double r0, double r1, double from,
                             double to, int color) {
        for (int i = 0; i < ARC; i++) {
            double a = from + (to - from) * i / ARC, b = from + (to - from) * (i + 1) / ARC;
            vertex(buf, pose, cx, cy, r0, a, color);
            vertex(buf, pose, cx, cy, r1, a, color);
            vertex(buf, pose, cx, cy, r1, b, color);
            vertex(buf, pose, cx, cy, r0, b, color);
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f pose, double cx, double cy, double r, double angle, int color) {
        buf.addVertex(pose, (float) (cx + Math.sin(angle) * r), (float) (cy - Math.cos(angle) * r), 0).setColor(color);
    }

    private SystemWheel() {}
}
