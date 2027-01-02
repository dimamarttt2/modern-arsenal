package dev.modernarsenal.optics.client;

import java.util.HashMap;
import java.io.InputStream;
import java.io.IOException;
import net.minecraft.client.renderer.texture.DynamicTexture;
import com.mojang.blaze3d.platform.NativeImage;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.loader.LoadProgress;
import dev.modernarsenal.optics.loader.LoadedRound;
import dev.modernarsenal.optics.loader.LoaderView;
import dev.modernarsenal.optics.loader.RoundStats;
import dev.modernarsenal.optics.loader.WeaponsView;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.DeltaTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * Gunner's sight view, like a tank's thermal sight: the cross at the centre is where the shell from the barrel as it
 * stands now comes down, the ring with a line from the centre is where the gunner looks, and the status line at the
 * bottom shows ready, round, range, main gun. Sizes follow the screen height.
 */
public final class SightOverlay {

    public static final ResourceLocation ID = ModernArsenal.id("sight_overlay");

    private static final int DAY_LINE = 0xFF101010;
    private static final int DAY_TEXT = 0xFFF0F0F0;
    /** 1st/2nd generation thermal sights draw the reticle on the same green screen. */
    private static final int GREEN_LINE = 0xFF5CFF70;
    private static final int WHITE_HOT_LINE = 0xFFF4F4F4;
    /** A colour the palette itself does not have. */
    private static final int IRONBOW_LINE = 0xFF60F0FF;
    private static final int RED_LINE = 0xFFFF6050;
    private static final int RED_TEXT = 0xFFFF8878;
    private static final int GREEN_TEXT = 0xFF7CFF8A;
    private static int LINE;
    private static int TEXT;

    private static final float BOTTOM = 0.035F;

    private static final int LOCK = 0xFFFF3A2A;
    private static final float LOCK_HALF = 12;
    /** Shortest lead worth its own mark, blocks. */
    private static final double LEAD_SHOWN = 0.5;
    private static final float LOCK_MIN_HALF = 7;
    private static final float LOCK_MARGIN = 16;
    private static final float LOCK_OPEN_SECONDS = 0.3F;
    /** How far the frame has opened from the point to the whole body, 0..1. */
    private static float lockOpen;
    private static long lockNanos;

    // gaze ring, in gui pixels
    private static final double RING_RADIUS = 9;
    private static final int RING_SEGMENTS = 96;
    private static final double STROKE = 1.5;
    private static final double FEATHER = 0.8;
    private static final int GRAY = 0xB4;
    private static final float ALPHA = 0.85F;

    /** A War Thunder sight in a thermal channel stands out on each palette: the cold most of the picture is dark. */
    /**
     * What a sight draws black takes the line colour of the thermal picture, as War Thunder sights do; other colours
     * and the day picture stay as drawn.
     */
    static int ink(int color) {
        ThermalPalette palette = SightSession.picturePalette();
        if (palette == null || (color >> 16 & 255) > DARK || (color >> 8 & 255) > DARK || (color & 255) > DARK) return color;
        return color & 0xFF000000 | warLine(palette) & 0xFFFFFF;
    }

    /** No channel of a colour counted as black is brighter. */
    private static final int DARK = 0x30;

    private static int warLine() {
        return warLine(ThermalView.active() ? ThermalView.palette() : null);
    }

    private static int warLine(@Nullable ThermalPalette palette) {
        if (palette == null) return LINE;
        return switch (palette) {
            case WHITE_HOT -> WHITE_HOT_LINE;
            case IRONBOW -> IRONBOW_LINE;
            case GREEN -> GREEN_LINE;
            case RED -> RED_LINE;
        };
    }

    /** A monochrome screen gives the lines and the figures its own colour. */
    private static void screen(@Nullable ThermalPalette palette) {
        LINE = palette == ThermalPalette.GREEN ? GREEN_LINE : palette == ThermalPalette.RED ? RED_LINE : DAY_LINE;
        TEXT = palette == ThermalPalette.GREEN ? GREEN_TEXT : palette == ThermalPalette.RED ? RED_TEXT : DAY_TEXT;
    }

    public static void render(GuiGraphics graphics, DeltaTracker delta) {
        screen(ThermalView.active() ? ThermalView.palette() : null);
        if (!SightSession.active()) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        var module = SightSession.module(Minecraft.getInstance().level);
        SightStyle style = SightSession.style();
        SightStyle.Step step = style.step(SightSession.step());
        float[] shift = reticleShift(h);
        if (style.frameAspect() > 0) {
            float fw = h * style.frameAspect();
            rect(graphics, 0, 0, (w - fw) / 2, h, 0xFF000000);
            rect(graphics, (w + fw) / 2, 0, w, h, 0xFF000000);
        }
        if (style.vignette() != null) texture(graphics, style.vignette(), w, h, 0, 0, 1, true);
        OpticsModuleBlockEntity m = module.orElse(null);
        CustomSights.Loaded custom = SightSession.custom();
        if (custom != null) {
            CustomSightDraw.draw(graphics, custom, m, h, w / 2F, h / 2F, shift[1], custom.war() ? warLine() : LINE);
            float y = h * 0.7F;
            for (Component note : custom.shownNotes()) text(graphics, note.getString(), w / 2F, y += 9, 7, TEXT);
        }
        else if (m != null && SightSession.reticle().linked()) {
            boolean thermal = ThermalView.active();
            text(graphics, CustomSights.status(SightSession.link(m, thermal), thermal), w / 2F, h * 0.8F, 9, TEXT);
        }
        if (style.dial() != null) dial(graphics, style.dial(), w, h, m);
        brackets(graphics, step, w, h);
        float rx = w / 2F + shift[0], ry = h / 2F + shift[1];
        if (custom == null) reticle(graphics, style, step, rx, ry, w, h);
        if (m != null) {
            float rk = h / 1080F * reticleScale(style, step);
            for (SightStyle.Ladder l : style.ladders()) {
                if (!l.kind().isEmpty() && !l.kind().equals(m.round()) || SightSession.zoom() < l.minZoom() - 0.01F) continue;
                float[] drops = l.gun() ? m.gunLadder() : m.mgLadder();
                float[] sides = l.gun() ? m.gunSide() : m.mgSide();
                if (l.onReticle()) ladder(graphics, l, drops, sides, converged(sides, m), rx, ry, rk, h);
                else ladder(graphics, l, drops, sides, converged(sides, m), w / 2F, h / 2F, h / 1080F, h);
            }
            if (style.rangeLine() != null) rangeLine(graphics, style.rangeLine(), m.gunLadder(), m.shownRange(), rx, ry, rk, h);
            if (style.lead() != null) lead(graphics, style.lead(), m.gunTicks(), m.shownRange(), rx, ry, rk, h);
            if (style.stadia() != null) stadia(graphics, style.stadia(), rx, ry, rk, h);
        }
        if (custom == null || !custom.sight().draws("gaze")) drawGaze(graphics, w, h);
        labels(graphics, step, w, h, m);
        switch (style.hud()) {
            case READOUT -> readout(graphics, w, h, m, style.readout());
            case READY_BOX -> readyBox(graphics, w, h, m);
            case TIS -> tis(graphics, w, h, m, style);
            case NONE -> {}
        }
        if (style.osd()) osd(graphics, w, h);
        Font font = Minecraft.getInstance().font;
        float z = SightSession.zoom();
        String zoom = (Math.abs(z - Math.round(z)) < 0.05 ? String.valueOf(Math.round(z)) : String.format("%.1f", z)) + "x";
        if (m != null) {
            int range = m.shownRange();
            zoom = (range < 0 ? "----" : range) + " m   " + zoom;
        }
        graphics.drawString(font, zoom, w - font.width(zoom) - 6, 6, TEXT);
        moduleList(graphics, h, module.orElse(null));
        if (m != null) weaponList(graphics, w, h, m.weaponsView(), OpticsClient.WEAPON.getTranslatedKeyMessage().getString());
        if (m != null && m.lock() != null) drawLock(graphics, w, h, m.lock(), delta.getGameTimeDeltaPartialTick(false));
        if (m != null && m.alert() != null) LaserWarning.render(graphics, w, h, m.alert());
        SystemWheel.render(graphics, w, h, m);
    }

    /**
     * The lock: corners of a frame on the point while the laser is held on a body; once it is taken the frame opens
     * to the body's size and carries the range. Out of view it is pinned to the edge.
     */
    private static void drawLock(GuiGraphics g, int w, int h, FireControl.Lock lock, float partial) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        lockOpen = lock.taken() ? Math.min(1, lockOpen + (now - lockNanos) / 1e9F / LOCK_OPEN_SECONDS) : 0;
        lockNanos = now;
        if (!(Sable.HELPER.getContaining(mc.level, lock.at().block()) instanceof ClientSubLevel body)) return;
        Pose3dc pose = body.renderPose(partial);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 to = pose.transformPosition(lock.at().point()).subtract(eye);
        float[] at = onScreen(SightSession.toCamera(to.toVector3f()), w, h, LOCK_MARGIN);
        float[] small = {at[0] - LOCK_HALF, at[1] - LOCK_HALF, at[0] + LOCK_HALF, at[1] + LOCK_HALF};
        float[] full = bodyFrame(body.getPlot().getBoundingBox().toAABB(), pose, eye, w, h);
        float k = lockOpen * lockOpen * (3 - 2 * lockOpen);
        float[] f = new float[4];
        for (int i = 0; i < 4; i++) f[i] = small[i] + (full[i] - small[i]) * k;
        float arm = Math.max(4, Math.min(f[2] - f[0], f[3] - f[1]) * 0.22F);
        for (int ix = 0; ix <= 2; ix += 2) {
            for (int iy = 1; iy <= 3; iy += 2) {
                float x = f[ix], y = f[iy], dx = ix == 0 ? arm : -arm, dy = iy == 1 ? arm : -arm;
                rect(g, Math.min(x, x + dx), y - 0.5F, Math.max(x, x + dx), y + 0.5F, LOCK);
                rect(g, x - 0.5F, Math.min(y, y + dy), x + 0.5F, Math.max(y, y + dy), LOCK);
            }
        }
        if (!lock.taken()) return;
        if (lock.lead().length() > LEAD_SHOWN) {
            float[] ahead = onScreen(SightSession.toCamera(to.add(lock.lead()).toVector3f()), w, h, LOCK_MARGIN);
            for (int s = -1; s <= 1; s += 2) {
                rect(g, ahead[0] + s * 5 - 2, ahead[1] - 0.5F, ahead[0] + s * 5 + 2, ahead[1] + 0.5F, LOCK);
                rect(g, ahead[0] - 0.5F, ahead[1] + s * 5 - 2, ahead[0] + 0.5F, ahead[1] + s * 5 + 2, LOCK);
            }
        }
        Component text = Component.translatable("optics.modernarsenal.locked").append(" " + Math.round(to.length()) + " m");
        int tw = mc.font.width(text);
        int tx = Math.max(2, Math.min(w - tw - 2, Math.round((f[0] + f[2]) / 2) - tw / 2));
        g.drawString(mc.font, text, tx, Math.round(f[3] + 3), LOCK, false);
    }

    /** The body's bounds on the screen (x0, y0, x1, y1), kept on it and never smaller than a readable frame. */
    private static float[] bodyFrame(AABB bounds, Pose3dc pose, Vec3 eye, int w, int h) {
        float[] f = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3((i & 1) == 0 ? bounds.minX : bounds.maxX, (i & 2) == 0 ? bounds.minY : bounds.maxY,
                    (i & 4) == 0 ? bounds.minZ : bounds.maxZ);
            float[] p = onScreen(SightSession.toCamera(pose.transformPosition(corner).subtract(eye).toVector3f()), w, h, LOCK_MARGIN);
            f[0] = Math.min(f[0], p[0]);
            f[1] = Math.min(f[1], p[1]);
            f[2] = Math.max(f[2], p[0]);
            f[3] = Math.max(f[3], p[1]);
        }
        for (int i = 0; i < 2; i++) {
            float grow = LOCK_MIN_HALF - (f[i + 2] - f[i]) / 2;
            if (grow <= 0) continue;
            f[i] -= grow;
            f[i + 2] += grow;
        }
        return f;
    }

    /** Where a camera-space direction falls on the screen, kept {@code margin} off its edges. */
    static float[] onScreen(Vector3f dir, int w, int h, float margin) {
        dir.normalize();
        if (dir.z > -0.01F) dir.z = -0.01F; // behind the camera: keep the direction, pin it to the edge
        double pxPerTan = (h / 2.0) / Math.tan(Math.toRadians(SightSession.viewFov()) / 2);
        double halfX = w / 2.0 - margin;
        double halfY = h / 2.0 - margin;
        return new float[]{(float) (w / 2.0 + Math.max(-halfX, Math.min(halfX, dir.x / -dir.z * pxPerTan))),
                (float) (h / 2.0 + Math.max(-halfY, Math.min(halfY, -dir.y / -dir.z * pxPerTan)))};
    }

    /**
     * The rounds the channel's arms can bring, right to left from the row of the weapon to load next, each under its digit: lit
     * while asked for, filled light grey as far as the weapon is with loading it, underlined green on its way to a weapon and red on its way back.
     */
    private static void rounds(GuiGraphics g, Font font, LoaderView loader, int weapon, float right, float bottom) {
        table(g, font, loader, loader.loaded(weapon), right, loader.boxes().isEmpty() && loader.supplies().isEmpty() ? bottom : bottom - ROUND_BOX - font.lineHeight - 4);
        boolean ordering = Screen.hasAltDown() && loader.boxes().size() > 1;
        if (ordering || loader.pending() > 0) {
            String hint = (ordering ? Component.translatable("optics.modernarsenal.round.raise")
                    : Component.translatable("optics.modernarsenal.round.clear", loader.pending())).getString();
            g.drawString(font, hint, (int) right - font.width(hint), (int) bottom + 2, 0xFFF0F0F0);
        }
        float x1 = right;
        float y0 = bottom - ROUND_BOX;
        LoadedRound loaded = loader.loaded(weapon);
        int in = boxOf(loader, loaded != null ? loaded.type() : loader.loading() != null ? loader.loading().type() : null);
        float fill = loaded != null ? 1 : fill(loader);
        for (int i = 0; i < loader.boxes().size(); i++) {
            LoaderView.Box box = loader.boxes().get(i);
            float x0 = x1 - ROUND_BOX;
            boolean lit = box.queued() > 0 || box.standing();
            rect(g, x0, y0, x1, bottom, lit ? 0xFFF0F0F0 : 0x80000000);
            if (lit) rect(g, x0 + 1, y0 + 1, x1 - 1, bottom - 1, 0xFF303030);
            if (i == in) {
                float edge = lit ? 1 : 0;
                rect(g, x0 + edge, bottom - edge - (ROUND_BOX - 2 * edge) * fill, x1 - edge, bottom - edge, 0xFFB8B8B8);
            }
            g.renderItem(box.round(), (int) x0 + 3, (int) y0 + 3);
            g.renderItemDecorations(font, box.round(), (int) x0 + 3, (int) y0 + 3, String.valueOf(box.count()));
            if (box.count() == 0) rect(g, x0 + 1, y0 + 1, x1 - 1, bottom - 1, 0xA0101010);
            if (box.carried() || box.returned()) rect(g, x0 + 2, bottom - 3, x1 - 2, bottom - 1, box.carried() ? 0xFF50D060 : 0xFFE05030);
            String digit = box.queued() > 1 ? (i + 1) + " ×" + box.queued() : String.valueOf(i + 1);
            g.drawString(font, digit, (int) (x0 + (ROUND_BOX - font.width(digit)) / 2F), (int) (y0 - font.lineHeight - 1),
                    lit ? 0xFFF0F0F0 : 0xA0F0F0F0);
            x1 = x0 - 2;
        }
        // charges and cartridges, dimmed: nothing to pick; a cartridge has its charge over it
        x1 -= 4;
        for (LoaderView.Supply supply : loader.supplies()) {
            float x0 = x1 - ROUND_BOX;
            rect(g, x0, y0, x1, bottom, 0x50000000);
            g.renderItem(supply.item(), (int) x0 + 3, (int) y0 + 3);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM);
            rect(g, x0, y0, x1, bottom, 0x70202020);
            g.pose().popPose();
            g.renderItemDecorations(font, supply.item(), (int) x0 + 3, (int) y0 + 3, String.valueOf(supply.count()));
            if (supply.power() > 0) {
                String power = "⚡" + supply.power();
                g.drawString(font, power, (int) (x0 + (ROUND_BOX - font.width(power)) / 2F), (int) (y0 - font.lineHeight - 1), 0xA0F0F0F0);
            }
            x1 = x0 - 2;
        }
    }

    /** The loaded round at the right end of a weapon's row: its item and the name of its kind. */
    private static void loaded(GuiGraphics g, Font font, LoadedRound round, float x, float y, boolean on) {
        if (!round.item().isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(x, y + 1.5F, 0);
            g.pose().scale(0.75F, 0.75F, 1);
            g.renderItem(round.item(), 0, 0);
            g.renderItemDecorations(font, round.item(), 0, 0);
            g.pose().popPose();
        }
        g.drawString(font, round.stats().kind().getString(), (int) x + LOADED_ITEM, (int) y + 4, on ? 0xFF107020 : 0xFF50D060, false);
    }

    /** The loading's share, run on between the server's updates; full only once the weapon can fire. */
    private static float fill(LoaderView loader) {
        if (loader.loading() == null) return 0;
        Minecraft mc = Minecraft.getInstance();
        float now = mc.level.getGameTime() % 100000 + mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (!loader.loading().equals(timed)) {
            timed = loader.loading();
            timedAt = now;
        }
        float ticks = Math.clamp(now - timedAt, 0, MAX_AHEAD);
        return Math.min(0.97F, loader.loading().fill() + loader.loading().rate() * ticks);
    }

    /** The box of a round of this type, -1 when no arm has it. */
    private static int boxOf(LoaderView loader, ResourceLocation type) {
        if (type == null) return -1;
        for (int i = 0; i < loader.boxes().size(); i++) if (loader.boxes().get(i).type().equals(type)) return i;
        return -1;
    }

    /** Figures of the rounds, a line each above the boxes; the one in the weapon they are for is green, on a line of its own if no arm has it. */
    private static void table(GuiGraphics g, Font font, LoaderView loader, LoadedRound loaded, float right, float bottom) {
        List<String[]> lines = new ArrayList<>();
        int box = boxOf(loader, loaded == null ? null : loaded.type());
        int green = box;
        for (int i = 0; i < loader.boxes().size(); i++) {
            LoaderView.Box b = loader.boxes().get(i);
            lines.add(line(String.valueOf(i + 1), b.round().getHoverName().getString(), i == box ? loaded.stats() : b.stats()));
        }
        if (loaded != null && green < 0) {
            green = lines.size();
            lines.add(line("", loaded.name().getString(), loaded.stats()));
        }
        if (lines.isEmpty()) return;
        lines.addFirst(new String[]{"", "", "", Component.translatable("optics.modernarsenal.round.pierce").getString(),
                Component.translatable("optics.modernarsenal.round.blast").getString(),
                Component.translatable("optics.modernarsenal.round.speed").getString()});
        green++;
        int[] widths = new int[lines.getFirst().length];
        for (String[] line : lines) for (int c = 0; c < widths.length; c++) widths[c] = Math.max(widths[c], font.width(line[c]));
        int width = 6;
        for (int w : widths) width += w + 6;
        int height = lines.size() * (font.lineHeight + 1) + 4;
        g.pose().pushPose();
        g.pose().translate(right - width * TABLE_SCALE, bottom - height * TABLE_SCALE, 0);
        g.pose().scale(TABLE_SCALE, TABLE_SCALE, 1);
        rect(g, 0, 0, width, height, 0x80000000);
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? 0xFFA0A0A0 : loaded != null && i == green ? 0xFF50D060 : 0xFFF0F0F0;
            int x = 6;
            for (int c = 0; c < widths.length; c++) {
                String text = lines.get(i)[c];
                // names to the left, figures to the right
                g.drawString(font, text, c < 3 ? x : x + widths[c] - font.width(text), 3 + i * (font.lineHeight + 1), color, false);
                x += widths[c] + 6;
            }
        }
        g.pose().popPose();
    }

    private static String[] line(String digit, String name, RoundStats stats) {
        return new String[]{digit, ChatFormatting.stripFormatting(name), stats.kind().getString(), figure(stats.pierce()), figure(stats.blast()), figure(Math.round(stats.speed() * 20))};
    }

    private static String figure(float value) {
        return value <= 0 ? "—" : value == Math.round(value) || value >= 100 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    /**
     * The station's cannons, bottom right from the bottom up, the one the ballistics is worked out for bright; the
     * switch key ({@code key}, null for none) above; a missile launcher with its loaded tubes. Shown with two cannons or more, or with a launcher.
     * The one to load next, when it is another, has a bright edge towards its rounds.
     */
    static void weaponList(GuiGraphics g, int w, int h, WeaponsView m, String key) {
        int count = m.count();
        LoaderView loader = m.loader();
        if (count == 0 || count < 2 && m.weapons().getFirst().rounds() < 0 && loader.boxes().isEmpty()
                && loader.supplies().isEmpty() && loader.pending() == 0 && loader.loaded(0) == null) return;
        Font font = Minecraft.getInstance().font;
        String[] names = new String[count];
        int kinds = 0;
        for (int i = 0; i < count; i++) if (loader.loaded(i) != null) kinds = Math.max(kinds, font.width(loader.loaded(i).stats().kind().getString()));
        int room = LOADED_ITEM + kinds + 4;
        int width = 0;
        for (int i = 0; i < count; i++) {
            int rounds = m.weapons().get(i).rounds();
            names[i] = !m.weapons().get(i).name().isEmpty() ? m.weapons().get(i).name() : rounds >= 0
                    ? Component.translatable(m.weapons().get(i).tubes() == 1 ? "optics.modernarsenal.weapon_tube" : "optics.modernarsenal.weapon_tubes").getString()
                    : Component.translatable("optics.modernarsenal.weapon_default", i + 1).getString();
            if (rounds >= 0) names[i] += " · " + rounds + "/" + m.weapons().get(i).tubes();
            width = Math.max(width, font.width(names[i]) + (loader.loaded(i) == null ? 0 : room));
        }
        int loading = loader.weapon() < 0 || loader.weapon() >= count ? m.chosen() : loader.weapon();
        float row = font.lineHeight + 6;
        float x1 = w - ICON_LEFT * h;
        float x0 = x1 - width - 10;
        float y1 = h - BOTTOM * h;
        for (int i = 0; i < count; i++) {
            boolean on = i == m.chosen();
            float y0 = y1 - row;
            rect(g, x0, y0, x1, y1, on ? 0xFFF0F0F0 : 0x80000000);
            g.drawString(font, names[i], (int) x0 + 5, (int) y0 + 4, on ? 0xFF101010 : 0xA0F0F0F0, false);
            if (loader.loaded(i) != null) loaded(g, font, loader.loaded(i), x1 - room, y0, on);
            int battery = m.weapons().get(i).battery();
            if (battery > 0) rect(g, x1 - 3, y0, x1, y1, BATTERY_COLORS[battery - 1]);
            if (i != loading) {
                y1 = y0 - 2;
                continue;
            }
            if (!on) rect(g, x0, y0, x0 + 2, y1, 0xFFF0F0F0);
            rounds(g, font, loader, i, x0 - 3, y1);
            y1 = y0 - 2;
        }
        int ready = 0, members = 0;
        for (int i = 0; i < count; i++) {
            if (m.weapons().get(i).battery() > 0) members++;
            if (m.weapons().get(i).battery() == 2) ready++;
        }
        if (members > 0) {
            String tally = ready + "/" + members;
            g.drawString(font, tally, (int) x0 + 3, (int) (y1 - font.lineHeight - 1), BATTERY_COLORS[1]);
        }
        if (count < 2 || key == null) return;
        int kw = font.width(key) + 6;
        rect(g, x1 - kw, y1 - font.lineHeight - 4, x1, y1, 0xA0303030);
        g.drawString(font, key, (int) (x1 - kw) + 3, (int) (y1 - font.lineHeight - 1), 0xFFF0F0F0, false);
    }

    /** A sight that is not an optics module's (a machine gun laid by hand): its first step around the screen centre. */
    /**
     * A sight as a menu shows it, in a box of the screen: without a session, at one of its magnifications and with
     * nothing loaded. Returns its style, null while a linked one is read or cannot be.
     */
    static SightStyle preview(GuiGraphics g, SightReticle reticle, String link, @Nullable ThermalPalette palette, int index,
                              int x, int y, int w, int h) {
        boolean thermal = palette != null;
        CustomSights.Loaded custom = reticle.linked() ? CustomSights.get(link, thermal) : null;
        screen(palette);
        g.enableScissor(x, y, x + w, y + h);
        // a cold sky over warmer ground, in the colours the imager gives them
        int[] back = palette == null ? new int[]{0xFF8FB4DC, 0xFFD5E4EE, 0xFF7D9A55, 0xFF46592F} : switch (palette) {
            case WHITE_HOT -> new int[]{0xFF5A5A5A, 0xFF7A7A7A, 0xFF8A8A8A, 0xFF505050};
            case IRONBOW -> new int[]{0xFF1C0536, 0xFF4A0872, 0xFFB4194A, 0xFF5C0A78};
            case GREEN -> new int[]{0xFF0C3410, 0xFF145218, 0xFF227A28, 0xFF0E3C12};
            case RED -> new int[]{0xFF220403, 0xFF3A0504, 0xFF8C1406, 0xFF2C0403};
        };
        SightStyle style = custom != null ? custom.style() : reticle.linked() ? null : SightStyles.get(reticle);
        if (palette == null && style != null && style.look().day() != null) {
            for (int i = 0; i < back.length; i++) back[i] = style.look().day().apply(back[i]);
        }
        if (palette != null && style != null && style.look().thermal() != null) {
            float[] heat = {0.15F, 0.3F, 0.6F, 0.3F};
            for (int i = 0; i < back.length; i++) back[i] = style.look().heat(heat[i]);
        }
        g.fillGradient(x, y, x + w, y + h / 2, back[0], back[1]);
        g.fillGradient(x, y + h / 2, x + w, y + h, back[2], back[3]);
        if (style != null) {
            int at = Math.max(0, Math.min(style.steps().size() - 1, index));
            SightStyle.Step step = style.step(at);
            SightSession.preview((float) step.magnification(), at, palette);
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            if (style.frameAspect() > 0) {
                float frame = h * style.frameAspect();
                rect(g, 0, 0, (w - frame) / 2, h, 0xFF000000);
                rect(g, (w + frame) / 2, 0, w, h, 0xFF000000);
            }
            if (style.vignette() != null) texture(g, style.vignette(), w, h, 0, 0, 1, true);
            if (custom == null) {
                if (style.dial() != null) dial(g, style.dial(), w, h, null);
                brackets(g, step, w, h);
                reticle(g, style, step, w / 2F, h / 2F, w, h);
                sampleScales(g, style, step, w, h);
                labels(g, step, w, h, null);
            }
            g.pose().popPose();
            // the drawing of a linked sight goes through a layer of its own and takes screen coordinates
            if (custom != null) CustomSightDraw.draw(g, custom, null, h, x + w / 2F, y + h / 2F, 0, custom.war() ? warLine(palette) : LINE);
            SightSession.preview(0, -1, null);
        } else {
            String status = CustomSights.status(link, thermal);
            g.drawCenteredString(Minecraft.getInstance().font, status, x + w / 2, y + h / 2 - 4, 0xFFFFFFFF);
        }
        g.disableScissor();
        return style;
    }

    /** The scales drawn from a flight, from sample ones: all the kinds a sight has columns for. */
    private static void sampleScales(GuiGraphics g, SightStyle style, SightStyle.Step step, int w, int h) {
        float k = h / 1080F * reticleScale(style, step), cx = w / 2F, cy = h / 2F;
        for (SightStyle.Ladder l : style.ladders()) {
            if (step.magnification() < l.minZoom()) continue;
            float[] drops = l.gun() ? SampleFlight.gun(l.kind()) : SampleFlight.MG;
            ladder(g, l, drops, SampleFlight.SIDES, 0, cx, cy, l.onReticle() ? k : h / 1080F, h);
        }
        if (style.rangeLine() != null) rangeLine(g, style.rangeLine(), SampleFlight.AP, 0, cx, cy, k, h);
        if (style.lead() != null) lead(g, style.lead(), SampleFlight.TICKS, 0, cx, cy, k, h);
        if (style.stadia() != null) stadia(g, style.stadia(), cx, cy, k, h);
    }

    public static void drawSight(GuiGraphics g, SightStyle style, int w, int h) {
        SightStyle.Step step = style.step(0);
        if (style.vignette() != null) texture(g, style.vignette(), w, h, 0, 0, 1, false);
        reticle(g, style, step, w / 2F, h / 2F, w, h);
    }

    // the list of the sight's modules, bottom left, in screen heights
    private static final float ICON = 0.055F;
    /** Side of a round's box, GUI pixels. */
    private static final int ROUND_BOX = 22;
    /** Room for the loaded round's item in a weapon's row, before the name of its kind, GUI pixels. */
    private static final int LOADED_ITEM = 14;
    private static final float TABLE_SCALE = 0.75F;
    /** A battery gun's mark: laying, ready, out of its sector or reach, the own vehicle ahead. */
    private static final int[] BATTERY_COLORS = {0xFFE8C040, 0xFF50D060, 0xFF808080, 0xFFE05030};
    /** How long the loading runs on without news from the server, ticks. */
    private static final float MAX_AHEAD = 10;
    private static LoadProgress timed;
    private static float timedAt;
    /** Depth over a GUI item and under its count. */
    private static final int OVER_ITEM = 180;
    private static final float ICON_GAP = 0.012F;
    private static final float ICON_LEFT = 0.03F;
    private static final int DAY = 0xFF5E8C3A;
    private static final int THERMAL = 0xFFB33A2E;
    private static final int DUAL = 0xFF2F5FB3;

    /**
     * The modules the sight can switch between, one square each from the bottom up, the one looked through bright:
     * green day, red thermal, blue both; a gunner's has a cross, a commander's a ring with the black band of its
     * block, a weapon station's a box with a barrel. The switch key is above.
     */
    private static void moduleList(GuiGraphics g, int h, OpticsModuleBlockEntity current) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        List<OpticsModuleBlockEntity> modules = SightSession.moduleEntities(level);
        if (modules.size() < 2) return;
        Font font = Minecraft.getInstance().font;
        float size = ICON * h;
        float x0 = ICON_LEFT * h;
        float y1 = h - BOTTOM * h;
        for (int i = 0; i < modules.size(); i++) {
            OpticsModuleBlockEntity m = modules.get(i);
            float y0 = y1 - size;
            boolean on = m == current;
            int color = m.dual() ? DUAL : m.thermalOnly() ? THERMAL : DAY;
            int fill = on ? color : (color & 0x00FFFFFF) | 0x80000000;
            rect(g, x0, y0, x0 + size, y1, on ? 0xFFF0F0F0 : 0x80000000);
            float b = Math.max(1, size * 0.06F);
            rect(g, x0 + b, y0 + b, x0 + size - b, y1 - b, fill);
            float cx = x0 + size / 2;
            float cy = (y0 + y1) / 2;
            float t = Math.max(1, size * 0.05F) / 2;
            int mark = on ? 0xFFF0F0F0 : 0xA0F0F0F0;
            if (m.crew() == OpticsModuleBlockEntity.Crew.STATION) {
                // the station's box with the barrel out of it
                float r = size * 0.2F;
                rect(g, cx - r - size * 0.1F, cy - r, cx + r - size * 0.1F, cy + r, mark);
                rect(g, cx + r - size * 0.1F, cy - t, x0 + size - b, cy + t, mark);
            } else if (m.panoramic()) {
                // a ring of four sides and the band across, like the commander's block
                float r = size * 0.28F;
                rect(g, cx - r, cy - r, cx + r, cy - r + 2 * t, mark);
                rect(g, cx - r, cy + r - 2 * t, cx + r, cy + r, mark);
                rect(g, cx - r, cy - r, cx - r + 2 * t, cy + r, mark);
                rect(g, cx + r - 2 * t, cy - r, cx + r, cy + r, mark);
                rect(g, x0 + b, cy - size * 0.08F, x0 + size - b, cy + size * 0.08F, 0xFF000000);
            } else {
                float r = size * 0.3F;
                rect(g, cx - r, cy - t, cx + r, cy + t, mark);
                rect(g, cx - t, cy - r, cx + t, cy + r, mark);
            }
            String n = String.valueOf(i + 1);
            g.drawString(font, n, (int) (x0 + size - font.width(n) - b), (int) (y1 - font.lineHeight - b + 1), mark, false);
            if (!m.title().isEmpty()) g.drawString(font, m.title(), (int) (x0 + size + 4), (int) (cy - font.lineHeight / 2F), mark, true);
            y1 = y0 - ICON_GAP * h;
        }
        String key = OpticsClient.CYCLE.getTranslatedKeyMessage().getString();
        int kw = font.width(key) + 6;
        float kx = x0 + (size - kw) / 2;
        rect(g, kx, y1 - font.lineHeight - 4, kx + kw, y1, 0xA0303030);
        g.drawString(font, key, (int) kx + 3, (int) (y1 - font.lineHeight - 1), 0xFFF0F0F0, false);
    }

    /** The rangefinder's disc, turned so the range stands under the index. */
    private static void dial(GuiGraphics g, SightStyle.Dial d, int w, int h, OpticsModuleBlockEntity module) {
        float k = h / 1080F;
        double cx = w / 2.0 + d.x() * k, cy = h / 2.0 + d.y() * k;
        int range = module == null ? -1 : module.shownRange();
        double km = Math.max(0, range) / 1000.0;
        double clip = d.clip() * k;
        Matrix4f pose = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        for (int i = 0; i <= d.km() * d.minor(); i++) {
            boolean major = i % d.minor() == 0;
            double a = Math.toRadians((i / (double) d.minor() - km) * d.degreesPerKm());
            double r0 = (major ? d.tick()[2] : d.tick()[0]) * k, r1 = (major ? d.tick()[3] : d.tick()[1]) * k;
            double x0 = cx + Math.sin(a) * r0, y0 = cy + Math.cos(a) * r0, x1 = cx + Math.sin(a) * r1, y1 = cy + Math.cos(a) * r1;
            if (Math.hypot(x1 - w / 2.0, y1 - h / 2.0) > clip) continue;
            quadLine(buf, pose, x0, y0, x1, y1, Math.max(1, d.width() * (major ? 1.5 : 1) * k), ink(d.color()));
            any = true;
        }
        if (any) BufferUploader.drawWithShader(buf.buildOrThrow());
        else buf.build();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        for (int n = 0; n <= d.km(); n++) {
            double a = Math.toRadians((n - km) * d.degreesPerKm() + d.label()[1]);
            double x = cx + Math.sin(a) * d.label()[0] * k, y = cy + Math.cos(a) * d.label()[0] * k;
            if (Math.hypot(x - w / 2.0, y - h / 2.0) <= clip) text(g, String.valueOf(n), (float) x, (float) y, d.label()[2] * k, ink(d.color()));
        }
    }

    /** Screen pixels a fall of {@code drop} radians below the line of sight takes at this magnification. */
    private static float fall(float drop, int h) {
        return (float) (Math.tan(drop) * (h / 2.0) / Math.tan(Math.toRadians(SightSession.viewFov()) / 2));
    }

    /** The fall at {@code r} hundred blocks: none at the muzzle, the scale's value at each hundred. */
    private static float dropAt(float[] drops, int r) {
        return r <= 0 ? 0 : drops[r - 1];
    }

    /**
     * The barrel is brought onto the crosshair point at the range set, by the laying computer or by the boresight, so
     * its flight is off to the side by its side angle less this one at each range: on the gun's side nearer, across
     * the line further. Unranged the barrel is parallel and nothing is taken off.
     */
    private static float converged(float[] sides, OpticsModuleBlockEntity m) {
        float side = m.shownRange() > 0 ? along(sides, m.shownRange()) : 0;
        return Float.isNaN(side) ? 0 : side;
    }

    /** Where the mark at {@code r} hundred stands to the right, screen pixels. */
    private static float sideAt(float[] sides, int r, float converged, int h) {
        if (r <= 0 || r > sides.length || Float.isNaN(sides[r - 1])) return 0;
        return fall(sides[r - 1] - converged, h);
    }

    /**
     * Marks where the flight falls at each range from a point, moved aside as it passes the line of sight, chevrons or
     * bars, and their numbers in hundreds.
     */
    private static void ladder(GuiGraphics g, SightStyle.Ladder l, float[] drops, float[] sides, float converged, float ox,
                               float oy, float k, int h) {
        if (drops.length == 0) return;
        float x0 = ox + l.x() * k, y0 = oy + l.y() * k;
        int last = Math.min(l.to(), drops.length);
        float t = Math.max(1, l.tickWidth() * 1.5F * k);
        strokes(g, (buf, pose) -> {
            for (int r = l.from(); r <= last; r += l.every()) {
                float drop = dropAt(drops, r);
                if (Float.isNaN(drop)) break;
                float x = x0 + (r - l.from()) * l.dx() * k + sideAt(sides, r, converged, h);
                float y = y0 + (l.up() ? -fall(drop, h) : fall(drop, h));
                if (y > h || y < 0) break;
                float[] bar = l.minorTick() != null && r % l.majorEvery() != 0 ? l.minorTick() : l.tick();
                if (bar == null) {
                    quadLine(buf, pose, x - 4 * k, y + 6 * k, x, y, t, ink(l.color()));
                    quadLine(buf, pose, x, y, x + 4 * k, y + 6 * k, t, ink(l.color()));
                } else {
                    quadLine(buf, pose, x + bar[0] * k, y, x + bar[1] * k, y, Math.max(1, l.tickWidth() * k), ink(l.color()));
                }
            }
        });
        for (int r = l.from(); r <= last; r += l.every()) {
            if (r < l.labelFrom() || (r - l.labelFrom()) % l.labelEvery() != 0) continue;
            float drop = dropAt(drops, r);
            if (Float.isNaN(drop)) break;
            float x = x0 + (r - l.from()) * l.dx() * k + sideAt(sides, r, converged, h);
            float y = y0 + (l.up() ? -fall(drop, h) : fall(drop, h));
            if (y > h || y < 0) break;
            text(g, String.valueOf(r), x + l.labelX() * k, y + l.labelDy() * k, l.size() * k, ink(l.color()));
        }
    }

    /** The range line, lifted by the angle the loaded round falls at the range shown, between the hundreds. */
    private static void rangeLine(GuiGraphics g, SightStyle.RangeLine line, float[] drops, int range, float ox, float oy,
                                  float k, int h) {
        float drop = along(drops, Math.max(0, range));
        float y = oy + line.y() * k - fall(Float.isNaN(drop) ? 0 : drop, h);
        float t = Math.max(1, line.width() * k);
        rect(g, ox + line.x0() * k, y - t / 2, ox + line.x1() * k, y + t / 2, ink(line.color()));
    }

    /** A scale given every hundred blocks, between the hundreds at a range; none at the muzzle, NaN past its end. */
    private static float along(float[] values, double range) {
        if (values.length == 0) return Float.NaN;
        double r = range / FireControl.LADDER_STEP;
        int i = (int) Math.min(Math.floor(r), values.length - 1);
        float a = dropAt(values, i), b = dropAt(values, Math.min(i + 1, values.length));
        return (float) (a + (b - a) * Math.min(1, r - i));
    }

    /**
     * The side marks: each where to lay on a target crossing at its speed, from the loaded round's time of flight to
     * the range set, so they close up near and spread far, and change with the round.
     */
    private static void lead(GuiGraphics g, SightStyle.Lead l, float[] flight, int set, float ox, float oy, float k, int h) {
        double range = set > 0 ? set : FireControl.DEFAULT_RANGE;
        float ticks = along(flight, range);
        if (Float.isNaN(ticks) || ticks <= 0) return;
        float[] off = new float[l.count() + 1];
        for (int i = 1; i <= l.count(); i++) {
            double perSecond = i * l.step() / 3.6;
            off[i] = fall((float) Math.atan(perSecond * ticks / 20 / range), h);
        }
        float y = oy + l.y() * k;
        float t = Math.max(1, l.width() * k);
        float cw = l.chevron()[0] * k, ch = l.chevron()[1] * k;
        strokes(g, (buf, pose) -> {
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= l.count(); i++) {
                    float x = ox + side * off[i];
                    if (i % l.chevronEvery() == 0) {
                        quadLine(buf, pose, x - cw, y + ch, x, y, t, ink(l.color()));
                        quadLine(buf, pose, x, y, x + cw, y + ch, t, ink(l.color()));
                    } else {
                        quadLine(buf, pose, x, y, x, y + (i % l.longEvery() == 0 ? l.tick()[1] : l.tick()[0]) * k, t, ink(l.color()));
                    }
                }
            }
        });
        for (int side = -1; side <= 1; side += 2) {
            for (int i = l.labelEvery(); i <= l.count(); i += l.labelEvery()) {
                text(g, number(i * l.step()), ox + side * off[i], y + l.labelDy() * k, l.size() * k, ink(l.color()));
            }
        }
        draw(g, l.unit(), ox + off[l.count()] + cw + 3 * k, y + l.labelDy() * k, l.size() * k, ink(l.color()), false);
    }

    /** The rangefinder scale: each foot as high above the base line as the target stands at its range. */
    private static void stadia(GuiGraphics g, SightStyle.Stadia s, float ox, float oy, float k, int h) {
        int sign = s.to() >= s.from() ? 1 : -1;
        int n = Math.abs(s.to() - s.from()) / s.every();
        float base = oy + s.y() * k;
        float x0 = ox + s.x() * k;
        float foot = s.foot() * k, stem = s.stem() * k;
        float t = Math.max(1, s.width() * k);
        float[] top = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            int r = s.from() + sign * i * s.every();
            top[i] = base - fall((float) Math.atan(s.height() / (r * (double) FireControl.LADDER_STEP)), h);
        }
        strokes(g, (buf, pose) -> {
            quadLine(buf, pose, x0 - foot, base, x0 + n * s.dx() * k + foot, base, t, ink(s.color()));
            for (int i = 0; i <= n; i++) {
                float x = x0 + i * s.dx() * k;
                quadLine(buf, pose, x - foot, top[i], x + foot, top[i], t, ink(s.color()));
                quadLine(buf, pose, x, top[i], x, top[i] - stem, t, ink(s.color()));
            }
        });
        for (int i = 0; i <= n; i++) {
            text(g, String.valueOf(s.from() + sign * i * s.every()), x0 + i * s.dx() * k, top[i] - stem - s.size() * 0.6F * k,
                    s.size() * k, ink(s.color()));
        }
        text(g, number(s.height()).replace('.', ','), x0 + n * s.dx() * k, base + s.size() * k, s.size() * k, ink(s.color()));
    }

    private static String number(float v) {
        return Math.abs(v - Math.round(v)) < 1e-3 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    /** Strokes into one batch. */
    private static void strokes(GuiGraphics g, java.util.function.BiConsumer<BufferBuilder, Matrix4f> draw) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        draw.accept(buf, g.pose().last().pose());
        MeshData mesh = buf.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** Corners around the next narrower field, on the screen centre. */
    private static void brackets(GuiGraphics g, SightStyle.Step step, int w, int h) {
        float[] b = step.brackets();
        if (b == null) return;
        float k = h / 1080F;
        float hw = b[0] * k, hh = b[1] * k, lx = b[2] * k, ly = b[3] * k, t = Math.max(1, b[4] * k);
        int color = ink(step.palette() ? LINE : step.color());
        float cx = w / 2F;
        float cy = h / 2F;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                float x = cx + sx * hw;
                float y = cy + sy * hh;
                rect(g, Math.min(x, x - sx * lx), Math.min(y, y - sy * t), Math.max(x, x - sx * lx), Math.max(y, y - sy * t), color);
                rect(g, Math.min(x, x - sx * t), Math.min(y, y - sy * ly), Math.max(x, x - sx * t), Math.max(y, y - sy * ly), color);
            }
        }
    }

    /**
     * The step's reticle, or the one it borrows, around a point: a texture, boxes, strokes and circles. An angular
     * reticle scales with the magnification against the step it was drawn for; nothing gets thinner than a pixel.
     */
    private static void reticle(GuiGraphics g, SightStyle style, SightStyle.Step step, float cx, float cy, int w, int h) {
        SightStyle.Step src = style.source(step);
        float s = reticleScale(style, step);
        float k = h / 1080F * s;
        float kw = style.fixedWidth() ? h / 1080F * step.scale() : k;
        int color = ink(src.palette() ? LINE : src.color());
        int ringColor = src.ringColor() != 0 ? ink(src.ringColor()) : color;
        if (src.texture() != null) texture(g, inked(src.texture()), w, h, cx - w / 2F, cy - h / 2F, s, false);
        for (float[] r : src.rects()) {
            float x0 = cx + r[0] * k, x1 = cx + r[2] * k, y0 = cy + r[1] * k, y1 = cy + r[3] * k;
            if (x1 - x0 < 1) { float m = (x0 + x1) / 2; x0 = m - 0.5F; x1 = m + 0.5F; }
            if (y1 - y0 < 1) { float m = (y0 + y1) / 2; y0 = m - 0.5F; y1 = m + 0.5F; }
            rect(g, x0, y0, x1, y1, color);
        }
        for (SightStyle.Text t : src.texts()) text(g, t.text(), cx + t.x() * k, cy + t.y() * k, t.size() * k, color);
        if (src.lines().isEmpty() && src.rings().isEmpty()) return;
        Matrix4f pose = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (float[] l : src.lines()) {
            quadLine(buf, pose, cx + l[0] * k, cy + l[1] * k, cx + l[2] * k, cy + l[3] * k, Math.max(1, l[4] * kw), color);
        }
        for (float[] r : src.rings()) {
            float rx = cx + r[0] * k, ry = cy + r[1] * k, rad = r[2] * k, t = Math.max(1, r[3] * kw);
            for (int i = 0; i < RING_SEGMENTS; i++) {
                double a0 = 2 * Math.PI * i / RING_SEGMENTS, a1 = 2 * Math.PI * (i + 1) / RING_SEGMENTS;
                float in = Math.max(0, rad - t / 2), out = rad + t / 2;
                colored(buf, pose, rx + Math.cos(a0) * in, ry + Math.sin(a0) * in, ringColor);
                colored(buf, pose, rx + Math.cos(a1) * in, ry + Math.sin(a1) * in, ringColor);
                colored(buf, pose, rx + Math.cos(a1) * out, ry + Math.sin(a1) * out, ringColor);
                colored(buf, pose, rx + Math.cos(a0) * out, ry + Math.sin(a0) * out, ringColor);
            }
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** How much larger than drawn the step's reticle shows: an angular one grows with the magnification. */
    private static float reticleScale(SightStyle style, SightStyle.Step step) {
        return step.scale() * (style.angular() ? (float) (SightSession.zoom() / style.source(step).magnification()) : 1);
    }

    private static void quadLine(BufferBuilder buf, Matrix4f pose, double x0, double y0, double x1, double y1, double t, int color) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-3) return;
        double nx = -(y1 - y0) / len * t / 2;
        double ny = (x1 - x0) / len * t / 2;
        colored(buf, pose, x0 + nx, y0 + ny, color);
        colored(buf, pose, x1 + nx, y1 + ny, color);
        colored(buf, pose, x1 - nx, y1 - ny, color);
        colored(buf, pose, x0 - nx, y0 - ny, color);
    }

    private static void colored(BufferBuilder buf, Matrix4f pose, double x, double y, int color) {
        buf.addVertex(pose, (float) x, (float) y, 0).setColor(color);
    }

    /** The rising reticle drops to the impact point, only up and down as in the real sight; any other stays at the centre. */
    private static float[] reticleShift(int h) {
        Vector3f impact = SightSession.impactInCamera();
        if (impact == null || impact.z > -0.01F) return new float[]{0, 0};
        double pxPerTan = (h / 2.0) / Math.tan(Math.toRadians(SightSession.viewFov()) / 2);
        float y = (float) (-impact.y / -impact.z * pxPerTan);
        // a barrel far off the gaze would take the whole reticle and its scales out of the eyepiece
        float most = h * 0.3F;
        return new float[]{0, Math.max(-most, Math.min(most, y))};
    }

    /**
     * A 16:9 sight texture as tall as the screen, centred and shifted; a vignette also blacks out the sides a wider
     * screen leaves.
     */
    /** A reticle's texture with its black in the thermal line colour; made once for each colour. */
    private static ResourceLocation inked(ResourceLocation texture) {
        int color = ink(0xFF000000);
        if (color == 0xFF000000) return texture;
        return INKED.computeIfAbsent(texture + " " + color, key -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(texture)) {
                NativeImage image = NativeImage.read(in);
                for (int x = 0; x < image.getWidth(); x++) {
                    for (int y = 0; y < image.getHeight(); y++) {
                        // the image keeps red in the low byte
                        int abgr = image.getPixelRGBA(x, y);
                        if ((abgr & 255) > DARK || (abgr >> 8 & 255) > DARK || (abgr >> 16 & 255) > DARK) continue;
                        image.setPixelRGBA(x, y, abgr & 0xFF000000 | (color & 255) << 16 | color & 0xFF00 | color >> 16 & 255);
                    }
                }
                ResourceLocation id = ModernArsenal.id("inked/" + INKED.size());
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
                return id;
            } catch (IOException e) {
                return texture;
            }
        });
    }

    private static final Map<String, ResourceLocation> INKED = new HashMap<>();

    private static void texture(GuiGraphics g, ResourceLocation texture, int w, int h, float dx, float dy, float scale, boolean fillSides) {
        float tw = h * 16F / 9F * scale;
        float th = h * scale;
        float x0 = (w - tw) / 2 + dx;
        float y0 = (h - th) / 2 + dy;
        if (fillSides && x0 > 0) {
            rect(g, 0, 0, x0, h, 0xFF000000);
            rect(g, x0 + tw, 0, w, h, 0xFF000000);
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().scale(tw / TEX_W, th / TEX_H, 1);
        g.blit(texture, 0, 0, 0, 0, TEX_W, TEX_H, TEX_W, TEX_H);
        g.pose().popPose();
        RenderSystem.disableBlend();
    }

    /** Sight textures are mapped as 16:9 whatever their pixel size. */
    private static final int TEX_W = 1920;
    private static final int TEX_H = 1080;

    /** Ready box, a line and four range digits, as in the M1's sights; y and sizes in pixels of a 1080 px screen. */
    private static void readout(GuiGraphics g, int w, int h, OpticsModuleBlockEntity module, SightStyle.Readout r) {
        if (module == null) return;
        float k = h / 1080F * r.scale();
        float cx = w / 2F;
        float y = h / 2F + r.y() * h / 1080F;
        float t = Math.max(1, 2 * k);
        float box = 20 * k;
        float bx = cx - 116 * k;
        outline(g, bx - box / 2, y - box / 2, bx + box / 2, y + box / 2, t, r.color());
        if (module.ready()) rect(g, bx - box / 2, y - box / 2, bx + box / 2, y + box / 2, r.color());
        rect(g, cx - 83 * k, y - t / 2, cx + 83 * k, y + t / 2, r.color());
        int range = module.shownRange();
        text(g, range < 0 ? "0000" : String.format("%04d", Math.min(range, 9999)), cx, y + 37 * k, 22 * k, r.color());
    }

    private static final DateTimeFormatter OSD_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final DateTimeFormatter OSD_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter LABEL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final float[] OSD_BARS = {57, 23, 8};

    /**
     * A thermal camera's own display, as the T-72M2's: a black strip at the bottom with the date and time on the left,
     * channels 1, 2, 3 on the right with level bars over them (drawn as seen, their meaning is not known).
     */
    private static void osd(GuiGraphics g, int w, int h) {
        float k = h / 1080F;
        float cx = w / 2F;
        rect(g, 0, h - 46 * k, w, h, 0xFF000000);
        float y = h - 25 * k;
        LocalDateTime now = LocalDateTime.now();
        text(g, now.format(OSD_DATE), cx - 763 * k, y, 23 * k, 0xFFFFFFFF);
        text(g, now.format(OSD_TIME), cx - 572 * k, y, 23 * k, 0xFFFFFFFF);
        for (int i = 0; i < 3; i++) {
            float x = cx + (623 + 73.5F * i) * k;
            text(g, String.valueOf(i + 1), x, y, 23 * k, 0xFFFFFFFF);
            float bottom = h - 73 * k;
            rect(g, x - 4 * k, bottom - OSD_BARS[i] * k, x + 4 * k, bottom, 0xFFFFFFFF);
        }
    }

    /** The loaded round's kind as Western displays write it. */
    private static final Map<String, String> ROUND_EN = Map.of("Б", "AP", "О", "HE", "К", "HEAT");

    /** The step's display boxes, from the screen centre in pixels of a 1080 px screen. */
    private static void labels(GuiGraphics g, SightStyle.Step step, int w, int h, OpticsModuleBlockEntity module) {
        float k = h / 1080F;
        float cx = w / 2F, cy = h / 2F;
        boolean ready = module != null && module.ready();
        for (SightStyle.Label l : step.labels()) {
            if (l.ready() && !ready) continue;
            float[] b = l.box();
            if (l.fill() != 0) rect(g, cx + b[0] * k, cy + b[1] * k, cx + b[2] * k, cy + b[3] * k, l.fill());
            int range = module == null ? -1 : module.shownRange();
            String round = module == null ? "" : module.round();
            String s = l.text().replace("{round_en}", ROUND_EN.getOrDefault(round, round)).replace("{round}", round)
                    .replace("{range}", String.format("%04d", Math.max(0, Math.min(range, 9999))))
                    .replace("{fov}", String.format(java.util.Locale.ROOT, "%.1f", SightStyle.field(SightSession.zoom())))
                    .replace("{date}", LocalDateTime.now().format(LABEL_DATE)).replace("{time}", LocalDateTime.now().format(OSD_TIME));
            text(g, s, cx + (b[0] + b[2]) / 2 * k, cy + (b[1] + b[3]) / 2 * k, fitted(s, l.size(), b[2] - b[0]) * k, l.fill() == 0 ? ink(l.color()) : l.color());
        }
    }

    /** Text height, shrunk so the text fits a box this wide with a little margin. */
    private static float fitted(String s, float size, float width) {
        Font font = Minecraft.getInstance().font;
        float wide = font.width(s) * size / font.lineHeight;
        float room = width * 0.94F;
        return wide > room && wide > 0 ? size * room / wide : size;
    }

    /** A white square low left of the centre, filled when the gun is laid. */
    private static void readyBox(GuiGraphics g, int w, int h, OpticsModuleBlockEntity module) {
        float k = h / 1080F;
        float x0 = w / 2F - 208 * k, y0 = h / 2F + 200 * k, x1 = w / 2F - 176 * k, y1 = h / 2F + 232 * k;
        outline(g, x0, y0, x1, y1, Math.max(1, 2 * k), 0xFFFFFFFF);
        if (module != null && module.ready()) rect(g, x0, y0, x1, y1, 0xFFFFFFFF);
    }

    // the M1's thermal sight, pixels of a 1080 px screen from its centre
    private static final float TAPE_Y = -389;
    private static final float TAPE_W = 453;
    private static final float TAPE_H = 54;
    private static final float TAPE_SPAN = 60;
    private static final float TIS_TEXT = 26;
    private static final float TIS_RANGE_Y = 389;
    private static final float TIS_RANGE = 76;
    private static final float TIS_CORNER_Y = 335;

    /**
     * The M1's thermal sight display: a heading tape in a box (degrees / 10) with NFOV or WFOV at its left, the range
     * in big digits at the bottom, the round at the lower left and READY at the lower right.
     */
    private static void tis(GuiGraphics g, int w, int h, OpticsModuleBlockEntity module, SightStyle style) {
        float k = h / 1080F;
        int color = style.readout().color();
        float cx = w / 2F, cy = h / 2F;
        float line = Math.max(1, 2.7F * k);
        float tw = TAPE_W * k;
        float y0 = cy + (TAPE_Y - TAPE_H / 2) * k, y1 = y0 + TAPE_H * k;
        outline(g, cx - tw / 2, y0, cx + tw / 2, y1, line, color);
        Vector3f f = SightSession.cameraForward();
        float heading = (float) Math.toDegrees(Math.atan2(f.x, -f.z));
        for (int t = (int) Math.ceil((heading - TAPE_SPAN / 2) / 5) * 5; t <= heading + TAPE_SPAN / 2; t += 5) {
            float x = cx + (t - heading) / TAPE_SPAN * tw;
            boolean big = Math.floorMod(t, 10) == 0;
            rect(g, x - line / 2, y1 - (big ? 0.45F : 0.25F) * TAPE_H * k, x + line / 2, y1, color);
            if (big) text(g, String.valueOf(Math.floorMod(t, 360) / 10), x, y0 + 0.3F * TAPE_H * k, TIS_TEXT * 0.8F * k, color);
        }
        rect(g, cx - line, y1, cx + line, y1 + 22 * k, color);
        boolean narrow = SightSession.zoom() >= (style.minZoom() + style.maxZoom()) / 2;
        draw(g, narrow ? "NFOV" : "WFOV", cx - tw / 2 - 108 * k, (y0 + y1) / 2, TIS_TEXT * k, color, false);
        if (module == null) return;
        int range = module.shownRange();
        text(g, range < 0 ? "----" : String.format("%04d", Math.min(range, 9999)), cx, cy + TIS_RANGE_Y * k, TIS_RANGE * k, color);
        String round = switch (module.round()) {
            case "Б" -> "SABOT";
            case "К" -> "HEAT";
            case "О" -> "HE";
            default -> "";
        };
        draw(g, round, cx - 670 * k, cy + TIS_CORNER_Y * k, TIS_TEXT * k, color, false);
        if (module.ready()) draw(g, "READY", cx + 475 * k, cy + TIS_CORNER_Y * k, TIS_TEXT * k, color, false);
    }

    private static void outline(GuiGraphics g, float x0, float y0, float x1, float y1, float t, int color) {
        rect(g, x0, y0, x1, y0 + t, color);
        rect(g, x0, y1 - t, x1, y1, color);
        rect(g, x0, y0, x0 + t, y1, color);
        rect(g, x1 - t, y0, x1, y1, color);
    }

    /** Text centred on a point, scaled to a height in gui pixels. */
    static void text(GuiGraphics g, String s, float x, float y, float height, int color) {
        draw(g, s, x, y, height, color, true);
    }

    private static void draw(GuiGraphics g, String s, float x, float y, float height, int color, boolean centred) {
        if (s.isEmpty()) return;
        Font font = Minecraft.getInstance().font;
        float scale = height / font.lineHeight;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, centred ? -font.width(s) / 2 : 0, -font.lineHeight / 2 + 1, color, false);
        g.pose().popPose();
    }

    private static void rect(GuiGraphics g, float x0, float y0, float x1, float y1, int color) {
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().scale(x1 - x0, y1 - y0, 1);
        g.fill(0, 0, 1, 1, color);
        g.pose().popPose();
    }

    private static void drawGaze(GuiGraphics graphics, int w, int h) {
        float[] gaze = onScreen(SightSession.lookInCamera(), w, h, (float) RING_RADIUS + 2);
        double cx = w / 2.0;
        double cy = h / 2.0;
        double gx = gaze[0];
        double gy = gaze[1];

        Matrix4f pose = graphics.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double dx = gx - cx;
        double dy = gy - cy;
        double dist = Math.hypot(dx, dy);
        if (dist > RING_RADIUS) {
            stroke(buf, pose, cx, cy, gx - dx / dist * RING_RADIUS, gy - dy / dist * RING_RADIUS);
        }
        for (int i = 0; i < RING_SEGMENTS; i++) {
            ringSegment(buf, pose, gx, gy, 2 * Math.PI * i / RING_SEGMENTS, 2 * Math.PI * (i + 1) / RING_SEGMENTS);
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** A line segment as three strips across its width: feather, core, feather. */
    private static void stroke(BufferBuilder buf, Matrix4f pose, double x0, double y0, double x1, double y1) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-3) return;
        double nx = -(y1 - y0) / len;
        double ny = (x1 - x0) / len;
        double core = STROKE / 2;
        double edge = core + FEATHER;
        double[] offsets = {-edge, -core, core, edge};
        float[] alphas = {0, ALPHA, ALPHA, 0};
        for (int k = 0; k < 3; k++) {
            vertex(buf, pose, x0 + nx * offsets[k], y0 + ny * offsets[k], alphas[k]);
            vertex(buf, pose, x1 + nx * offsets[k], y1 + ny * offsets[k], alphas[k]);
            vertex(buf, pose, x1 + nx * offsets[k + 1], y1 + ny * offsets[k + 1], alphas[k + 1]);
            vertex(buf, pose, x0 + nx * offsets[k + 1], y0 + ny * offsets[k + 1], alphas[k + 1]);
        }
    }

    private static void ringSegment(BufferBuilder buf, Matrix4f pose, double cx, double cy, double a0, double a1) {
        double core = STROKE / 2;
        double edge = core + FEATHER;
        double[] radii = {RING_RADIUS - edge, RING_RADIUS - core, RING_RADIUS + core, RING_RADIUS + edge};
        float[] alphas = {0, ALPHA, ALPHA, 0};
        for (int k = 0; k < 3; k++) {
            vertex(buf, pose, cx + Math.cos(a0) * radii[k], cy + Math.sin(a0) * radii[k], alphas[k]);
            vertex(buf, pose, cx + Math.cos(a1) * radii[k], cy + Math.sin(a1) * radii[k], alphas[k]);
            vertex(buf, pose, cx + Math.cos(a1) * radii[k + 1], cy + Math.sin(a1) * radii[k + 1], alphas[k + 1]);
            vertex(buf, pose, cx + Math.cos(a0) * radii[k + 1], cy + Math.sin(a0) * radii[k + 1], alphas[k + 1]);
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f pose, double x, double y, float alpha) {
        buf.addVertex(pose, (float) x, (float) y, 0).setColor(GRAY, GRAY, GRAY, Math.round(alpha * 255));
    }

    private SightOverlay() {}
}
