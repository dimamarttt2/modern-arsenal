package dev.modernarsenal.optics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.ThermalPalette;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;

/**
 * The thermal imager's picture: looking through a thermal module. While on, the lightmap turns the world dim and block light warm, living things
 * and projectiles take its brightest cell and a white overlay (mixins), and a post pass reads the scene's brightness
 * as heat and colours it with the chosen palette; the sky is cold.
 */
public final class ThermalView {

    private static final ResourceLocation CHAIN = ModernArsenal.id("shaders/post/thermal.json");
    /** Block light from this level up warms a surface, fully at 15. */
    private static final int WARM_FROM = 10;
    private static final float COLD = 0.12F;
    private static final float SUN = 0.06F;
    private static final float WARM = 0.6F;
    /** Fully bright particles (flashes, gun smoke) are this warm: seen, but not as hot as the living. */
    private static final float PARTICLE_GLOW = 0.45F;
    /** A projectile slower than this, blocks per tick, is lying still. */
    private static final double FLYING = 0.05;

    /** The lightmap, refilled for the thermal picture of the world or of the particles and uploaded. */
    public interface Lightmap {
        void modernarsenal$thermal(boolean particles);
    }

    /** The palette picked with the key in this sight session, over the module's own setting. */
    private static ThermalPalette override;
    /** The channel of a module with both, day and thermal. */
    private static boolean dualThermal;
    private static PostChain chain;
    private static int width;
    private static int height;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ThermalView::onRender);
        NeoForge.EVENT_BUS.addListener(ThermalView::onFogColor);
    }

    /** The sky is not drawn in the thermal picture; what shows instead is the fog colour, cold black. */
    private static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!active()) return;
        event.setRed(0);
        event.setGreen(0);
        event.setBlue(0);
    }

    /** Whether the frame is drawn as the thermal imager sees it: looking through a thermal module. */
    public static boolean active() {
        return SightSession.active() && Minecraft.getInstance().level != null && SightSession.module(Minecraft.getInstance().level)
                .map(m -> m.thermalOnly() || m.dual() && dualThermal).orElse(false);
    }

    /** The palette of the module looked through, or the one picked with the key. */
    public static ThermalPalette palette() {
        if (override != null) return override;
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? ThermalPalette.WHITE_HOT
                : SightSession.module(mc.level).map(OpticsModuleBlockEntity::thermalPalette).orElse(ThermalPalette.WHITE_HOT);
    }

    /** A new sight session starts with the modules' own palettes. */
    static void reset() {
        override = null;
    }

    /** Day or thermal in a module with both channels. */
    static void toggleChannel() {
        dualThermal = !dualThermal;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(dualThermal
                ? palette().label() : Component.translatable("optics.modernarsenal.thermal.day"), true);
    }

    /** The next palette of the thermal imager. */
    static void cycle() {
        Minecraft mc = Minecraft.getInstance();
        if (!active()) {
            if (mc.player != null) mc.player.displayClientMessage(Component.translatable("optics.modernarsenal.thermal.none"), true);
            return;
        }
        override = palette().next();
        if (mc.player != null) mc.player.displayClientMessage(override.label(), true);
    }

    /**
     * Lightmap cell brightness, 0..1, for block and sky light 0..15. The 15/15 cell is kept for hot things; for
     * particles it is only warm.
     */
    public static float lightmap(int block, int sky, boolean particles) {
        if (block == 15 && sky == 15) return particles ? PARTICLE_GLOW : 1F;
        float t = Mth.clamp((block - WARM_FROM) / (15F - WARM_FROM), 0F, 1F);
        return COLD + SUN * sky / 15F + WARM * t * t * (3 - 2 * t);
    }

    /** Things warm by themselves: the living (not armour stands), and projectiles while they fly (one lying has cooled). */
    public static boolean hot(Entity entity) {
        return entity instanceof LivingEntity && !(entity instanceof ArmorStand)
                || entity instanceof Projectile && entity.getDeltaMovement().lengthSqr() > FLYING * FLYING;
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
                ModernArsenal.LOGGER.error("Thermal shader failed to load", e);
                return;
            }
            width = -1;
        }
        if (w != width || h != height) {
            chain.resize(w, h);
            width = w;
            height = h;
        }
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        BodyHeat.draw(mc.level, event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera(), pt);
        EntityHeat.draw(mc.level, event.getModelViewMatrix(), event.getCamera(), event.getFrustum(), pt);
        chain.setUniform("Time", (mc.level.getGameTime() % 24000 + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20F);
        chain.setUniform("Palette", palette().ordinal());
        chain.setUniform("Rows", (float) (double) SightSession.module(mc.level).map(OpticsModuleBlockEntity::thermalRows)
                .orElse(OpticsModuleBlockEntity.DEFAULT_THERMAL_ROWS));
        chain.setUniform("Noise", (float) (double) SightSession.module(mc.level).map(OpticsModuleBlockEntity::thermalNoise).orElse(0.0));
        // the sight file's own colours in place of the palette
        int[] colors = SightSession.style().look().thermal();
        chain.setUniform("Stops", colors == null ? 0 : colors.length);
        for (int i = 0; colors != null && i < colors.length; i++) chain.setUniform("Stop" + i, colors[i]);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        chain.process(event.getPartialTick().getGameTimeDeltaTicks());
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
    }

    private ThermalView() {}
}
