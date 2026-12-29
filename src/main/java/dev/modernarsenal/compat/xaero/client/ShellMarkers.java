package dev.modernarsenal.compat.xaero.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import xaero.common.HudMod;
import xaero.common.IXaeroMinimap;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.common.minimap.element.render.MinimapElementReader;
import xaero.common.minimap.element.render.MinimapElementRenderLocation;
import xaero.common.minimap.element.render.MinimapElementRenderProvider;
import xaero.common.minimap.element.render.MinimapElementRenderer;
import xaero.common.minimap.render.MinimapRendererHelper;

import java.util.Iterator;
import java.util.List;

/**
 * Shells in flight as dots on Xaero's minimap and world map, through Xaero's own element renderers (the way its radar
 * and Open Parties and Claims draw there). They are registered once both mods have set up their renderers.
 */
public final class ShellMarkers extends MinimapElementRenderer<Vec3, Object> {

    private static final int COLOR = 0xFFFFC21A;
    private static final int OUTLINE = 0xFF000000;

    private static boolean minimapDone;
    private static boolean worldMapDone;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ShellMarkers::tick);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (minimapDone && worldMapDone) return;
        HudMod hud = HudMod.INSTANCE;
        if (hud == null || hud.getMinimap() == null || hud.getMinimap().getOverMapRendererHandler() == null) return;
        if (!minimapDone) {
            hud.getMinimap().getOverMapRendererHandler().add(new ShellMarkers());
            minimapDone = true;
        }
        if (!worldMapDone) {
            worldMapDone = !ModList.get().isLoaded("xaeroworldmap") || WorldMapMarkers.register(new ShellMarkers(), hud);
        }
    }

    private ShellMarkers() {
        super(new Reader(), new Provider(), new Object());
    }

    @Override
    public boolean renderElement(int location, boolean highlighted, boolean outOfBounds, GuiGraphics graphics,
                                 MultiBufferSource.BufferSource buffers, Font font, RenderTarget framebuffer,
                                 MinimapRendererHelper helper, Entity renderEntity, Player player, double renderX,
                                 double renderY, double renderZ, int elementIndex, double optionalDepth,
                                 float optionalScale, Vec3 shell, double partialX, double partialY, boolean cave,
                                 float partialTicks) {
        if (outOfBounds) return false;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(partialX, partialY, 0);
        float scale = location == MinimapElementRenderLocation.OVER_MINIMAP ? optionalScale * 0.5f : optionalScale;
        pose.scale(scale, scale, 1);
        graphics.fill(-2, -2, 2, 2, OUTLINE);
        graphics.fill(-1, -1, 1, 1, COLOR);
        pose.popPose();
        return true;
    }

    @Override
    public void preRender(int location, Entity renderEntity, Player player, double renderX, double renderY,
                          double renderZ, IXaeroMinimap modMain, MultiBufferSource.BufferSource buffers,
                          MultiTextureRenderTypeRendererProvider multiTexture) {
    }

    @Override
    public void postRender(int location, Entity renderEntity, Player player, double renderX, double renderY,
                           double renderZ, IXaeroMinimap modMain, MultiBufferSource.BufferSource buffers,
                           MultiTextureRenderTypeRendererProvider multiTexture) {
    }

    @Override
    public boolean shouldRender(int location) {
        return location == MinimapElementRenderLocation.OVER_MINIMAP || location == MinimapElementRenderLocation.WORLD_MAP;
    }

    private static final class Provider extends MinimapElementRenderProvider<Vec3, Object> {
        private Iterator<Vec3> shells = List.<Vec3>of().iterator();

        @Override
        public void begin(int location, Object context) {
            shells = FarShellsClient.positions(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))
                    .iterator();
        }

        @Override
        public boolean hasNext(int location, Object context) {
            return shells.hasNext();
        }

        @Override
        public Vec3 getNext(int location, Object context) {
            return shells.next();
        }

        @Override
        public void end(int location, Object context) {
            shells = List.<Vec3>of().iterator();
        }
    }

    private static final class Reader extends MinimapElementReader<Vec3, Object> {
        @Override
        public boolean isHidden(Vec3 shell, Object context) {
            return false;
        }

        @Override
        public double getRenderX(Vec3 shell, Object context, float partialTicks) {
            return shell.x;
        }

        @Override
        public double getRenderY(Vec3 shell, Object context, float partialTicks) {
            return shell.y;
        }

        @Override
        public double getRenderZ(Vec3 shell, Object context, float partialTicks) {
            return shell.z;
        }

        @Override
        public int getInteractionBoxLeft(Vec3 shell, Object context, float partialTicks) {
            return -2;
        }

        @Override
        public int getInteractionBoxRight(Vec3 shell, Object context, float partialTicks) {
            return 2;
        }

        @Override
        public int getInteractionBoxTop(Vec3 shell, Object context, float partialTicks) {
            return -2;
        }

        @Override
        public int getInteractionBoxBottom(Vec3 shell, Object context, float partialTicks) {
            return 2;
        }

        @Override
        public int getRenderBoxLeft(Vec3 shell, Object context, float partialTicks) {
            return -2;
        }

        @Override
        public int getRenderBoxRight(Vec3 shell, Object context, float partialTicks) {
            return 2;
        }

        @Override
        public int getRenderBoxTop(Vec3 shell, Object context, float partialTicks) {
            return -2;
        }

        @Override
        public int getRenderBoxBottom(Vec3 shell, Object context, float partialTicks) {
            return 2;
        }

        @Override
        public int getLeftSideLength(Vec3 shell, Minecraft mc) {
            return 0;
        }

        @Override
        public String getMenuName(Vec3 shell) {
            return "Shell";
        }

        @Override
        public String getFilterName(Vec3 shell) {
            return "Shell";
        }

        @Override
        public int getMenuTextFillLeftPadding(Vec3 shell) {
            return 0;
        }

        @Override
        public int getRightClickTitleBackgroundColor(Vec3 shell) {
            return COLOR;
        }

        @Override
        public boolean shouldScaleBoxWithOptionalScale() {
            return true;
        }

        @Override
        public boolean isInteractable(int location, Vec3 shell) {
            return false;
        }
    }
}
