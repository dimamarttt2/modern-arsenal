package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;

/** The day channel of a sight with a TV camera ({@code tv} in its style): black and white, washed out, grainy. */
public final class TvView {

    private static final ResourceLocation CHAIN = ModernArsenal.id("shaders/post/tv.json");
    private static PostChain chain;
    private static int width;
    private static int height;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(TvView::onRender);
    }

    /** A colour as the camera shows it, for the previews: the same lift and gain as the shader's. */
    public static int tone(int argb) {
        double lum = 0.2126 * (argb >> 16 & 255) + 0.7152 * (argb >> 8 & 255) + 0.0722 * (argb & 255);
        int v = (int) Math.min(255, 0.30 * 255 + 0.80 * lum);
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    private static boolean active() {
        return SightSession.active() && !ThermalView.active() && SightSession.style().tv();
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !active()) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (chain == null) {
            try {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), CHAIN);
            } catch (IOException e) {
                ModernArsenal.LOGGER.error("TV shader failed to load", e);
                return;
            }
            width = -1;
        }
        if (w != width || h != height) {
            chain.resize(w, h);
            width = w;
            height = h;
        }
        chain.setUniform("Time", (mc.level.getGameTime() % 24000 + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20F);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        chain.process(event.getPartialTick().getGameTimeDeltaTicks());
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
    }

    private TvView() {}
}
