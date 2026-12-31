package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.SightReticle;
import dev.modernarsenal.optics.ThermalPalette;
import net.minecraft.client.gui.GuiGraphics;

import javax.annotation.Nullable;
import java.util.List;

/** The sight a setting's value names, drawn in a box of a menu. */
public final class SightPreview {

    /** The sight a value names: its index, past the built-in ones the server's. */
    static SightReticle reticle(int value) {
        return server(value) != null ? SightReticle.CUSTOM : SightReticle.of(value);
    }

    /** The file that draws a value's sight, empty for one drawn by the mod; {@code custom} is the channel's own link. */
    static String link(int value, String custom) {
        SightReticle.Linked linked = server(value);
        if (linked != null) return linked.link();
        SightReticle reticle = SightReticle.of(value);
        return reticle.file() != null ? reticle.file() : reticle == SightReticle.CUSTOM ? custom : "";
    }

    static SightReticle.Linked server(int value) {
        List<SightReticle.Linked> server = SightReticle.server();
        int at = value - SightReticle.values().length;
        return at >= 0 && at < server.size() ? server.get(at) : null;
    }

    public static void draw(GuiGraphics g, int value, String custom, @Nullable ThermalPalette palette, int x, int y, int w, int h) {
        SightOverlay.preview(g, reticle(value), link(value, custom), palette, 0, x, y, w, h);
    }

    private SightPreview() {}
}
