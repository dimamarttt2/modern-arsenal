package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A laser on the vehicle: a blinking sign on the side it comes from (up is where the sight looks), and what it is. */
final class LaserWarning {

    private static final int RED = 0xFFF02030;
    /** Of the screen height: the circle the sign goes round and the sign's half width. */
    private static final float CIRCLE = 0.3F, HALF = 0.026F;
    private static final long BLINK_MILLIS = 250;

    static void render(GuiGraphics g, int w, int h, OpticsModuleBlockEntity.Alert alert) {
        Vector3f way = SightSession.toCamera(new Vector3f(alert.direction()));
        double side = Math.atan2(way.x, -way.z);
        float x = (float) (w / 2.0 + Math.sin(side) * h * CIRCLE), y = (float) (h / 2.0 - Math.cos(side) * h * CIRCLE);
        float half = h * HALF, line = h * 0.022F;
        if (System.currentTimeMillis() / BLINK_MILLIS % 4 != 3) {
            Matrix4f pose = g.pose().last().pose();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            buf.addVertex(pose, x - half, y - half * 0.8F, 0).setColor(RED);
            buf.addVertex(pose, x, y + half, 0).setColor(RED);
            buf.addVertex(pose, x + half, y - half * 0.8F, 0).setColor(RED);
            BufferUploader.drawWithShader(buf.buildOrThrow());
            RenderSystem.enableCull();
            SightOverlay.text(g, "!", x, y - half * 0.15F, half * 1.2F, 0xFFFFFFFF);
        }
        SightOverlay.text(g, I18n.get(alert.missile() ? "optics.modernarsenal.laser.missile" : "optics.modernarsenal.laser.rangefinder"),
                x, y + half + line, line, RED);
    }

    private LaserWarning() {}
}
