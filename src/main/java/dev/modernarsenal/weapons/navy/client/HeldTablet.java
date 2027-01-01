package dev.modernarsenal.weapons.navy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.weapons.navy.Navy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** A tablet in hand, with nothing else to hold, is held as a map is, in both hands, with its monitor's picture live on the screen. */
public final class HeldTablet {

    /** The screen of the model, and just above what is drawn on it. */
    private static final float LEFT = 2 / 16f, RIGHT = 14 / 16f, TOP = 3.5f / 16, BOTTOM = 11.3f / 16, GLASS = 9.15f / 16;

    public static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            return hand == InteractionHand.MAIN_HAND || entity.getMainHandItem().isEmpty() ? HumanoidModel.ArmPose.CROSSBOW_HOLD : null;
        }
    };

    /** The tablet both hands hold: the main hand's, or the other one's while the main hand is empty. */
    private static ItemStack held(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        ItemStack stack = main.isEmpty() ? player.getOffhandItem() : main;
        return stack.is(Navy.TABLET.get()) ? stack : null;
    }

    static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ItemStack stack = player == null ? null : held(player);
        if (stack == null) return;
        // both hands hold it: nothing else is drawn in the other one
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        float swing = event.getSwingProgress(), root = Mth.sqrt(swing);
        // as the vanilla map: flat while looking ahead, raised to the eyes while looking down
        float flat = -Mth.cos(Mth.clamp(1.1f - event.getInterpolatedPitch() / 45, 0, 1) * Mth.PI) * 0.5f + 0.5f;
        pose.pushPose();
        pose.translate(0, 0.1f * Mth.sin(swing * Mth.PI), -0.4f * Mth.sin(root * Mth.PI));
        pose.translate(0, 0.04f - 1.2f * event.getEquipProgress() - 0.5f * flat, -0.72f);
        pose.mulPose(Axis.XP.rotationDegrees(-85 * flat));
        if (!player.isInvisible()) {
            PlayerRenderer renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().<LocalPlayer>getRenderer(player);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90));
            for (int side : new int[]{1, -1}) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(92));
                pose.mulPose(Axis.XP.rotationDegrees(45));
                pose.mulPose(Axis.ZP.rotationDegrees(side * -41));
                pose.translate(side * 0.3f, -1.1f, 0.45f);
                if (side > 0) renderer.renderRightHand(pose, buffers, light, player);
                else renderer.renderLeftHand(pose, buffers, light, player);
                pose.popPose();
            }
            pose.popPose();
        }
        pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(root * Mth.PI) * 20));
        // the model lies on its back: turned to face the eyes
        pose.mulPose(Axis.XP.rotationDegrees(90));
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        GlobalPos link = stack.get(Navy.TABLET_LINK.get());
        ResourceLocation picture = link == null || !link.dimension().equals(mc.level.dimension()) ? null : Monitors.held(link.pos());
        if (picture != null) {
            pose.translate(-0.5f, -0.5f, -0.5f);
            VertexConsumer glass = buffers.getBuffer(RenderType.text(picture));
            corner(glass, pose, LEFT, TOP, 0, 1);
            corner(glass, pose, LEFT, BOTTOM, 0, 0);
            corner(glass, pose, RIGHT, BOTTOM, 1, 0);
            corner(glass, pose, RIGHT, TOP, 1, 1);
        }
        pose.popPose();
    }

    /** The picture is a render target: its first row is the bottom one. */
    private static void corner(VertexConsumer out, PoseStack pose, float x, float z, float u, float v) {
        out.addVertex(pose.last(), x, GLASS, z).setColor(0xFFFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
