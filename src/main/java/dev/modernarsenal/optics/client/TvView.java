package dev.modernarsenal.optics.client;

import dev.modernarsenal.optics.sight.Look;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;

/** The day channel of a sight whose file gives it a tone of its own ({@code look.day}, or {@code tv}). */
public final class TvView {

    private static final ResourceLocation CHAIN = ModernArsenal.id("shaders/post/tv.json");
    private static PostChain chain;
    private static int width;
    private static int height;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(TvView::onRender);
    }

    private static boolean active() {
        return SightSession.active() && !ThermalView.active() && SightSession.style().look().day() != null;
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
        Look.Day day = SightSession.style().look().day();
        chain.setUniform("Saturation", day.saturation());
        chain.setUniform("Lift", day.lift());
        chain.setUniform("Gain", day.gain());
        chain.setUniform("Tint", day.tint());
        chain.setUniform("Grain", day.grain());
        chain.setUniform("Vignette", day.vignette());
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        chain.process(event.getPartialTick().getGameTimeDeltaTicks());
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
    }

    private TvView() {}
}
