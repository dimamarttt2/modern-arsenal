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
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** A tablet is held as a map is, in both hands or, with the other one busy, in one, with its monitor's picture live on the screen. */
public final class HeldTablet {

    /** The screen of the model, and just above what is drawn on it. */
    private static final float LEFT = 2 / 16f, RIGHT = 14 / 16f, TOP = 3.5f / 16, BOTTOM = 11.3f / 16, GLASS = 9.15f / 16;

    public static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            return entity.getItemInHand(other(hand)).isEmpty() ? HumanoidModel.ArmPose.CROSSBOW_HOLD : null;
        }
    };

    private static InteractionHand other(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    static void onRenderHand(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
        ItemStack both = off.isEmpty() && main.is(Navy.TABLET.get()) ? main : main.isEmpty() && off.is(Navy.TABLET.get()) ? off : null;
        if (both != null) {
            // both hands hold it: nothing else is drawn in the other one
            event.setCanceled(true);
            if (event.getHand() == InteractionHand.MAIN_HAND) inBothHands(event, player, both);
        } else if (event.getItemStack().is(Navy.TABLET.get())) {
            event.setCanceled(true);
            inOneHand(event, player, event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite());
        }
    }

    private static void inBothHands(RenderHandEvent event, LocalPlayer player, ItemStack stack) {
        PoseStack pose = event.getPoseStack();
        float swing = event.getSwingProgress(), root = Mth.sqrt(swing);
        // as the vanilla map: flat while looking ahead, raised to the eyes while looking down
        float flat = -Mth.cos(Mth.clamp(1.1f - event.getInterpolatedPitch() / 45, 0, 1) * Mth.PI) * 0.5f + 0.5f;
        pose.pushPose();
        pose.translate(0, 0.1f * Mth.sin(swing * Mth.PI), -0.4f * Mth.sin(root * Mth.PI));
        pose.translate(0, 0.04f - 1.2f * event.getEquipProgress() - 0.5f * flat, -0.72f);
        pose.mulPose(Axis.XP.rotationDegrees(-85 * flat));
        if (!player.isInvisible()) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90));
            for (int side : new int[]{1, -1}) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(92));
                pose.mulPose(Axis.XP.rotationDegrees(45));
                pose.mulPose(Axis.ZP.rotationDegrees(side * -41));
                pose.translate(side * 0.3f, -1.1f, 0.45f);
                hand(event, player, side > 0);
                pose.popPose();
            }
            pose.popPose();
        }
        pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(root * Mth.PI) * 20));
        tablet(event, stack, 1);
        pose.popPose();
    }

    /** In the corner of the arm that holds it, half the size. */
    private static void inOneHand(RenderHandEvent event, LocalPlayer player, HumanoidArm arm) {
        PoseStack pose = event.getPoseStack();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float equip = event.getEquipProgress(), swing = event.getSwingProgress(), root = Mth.sqrt(swing);
        float struck = Mth.sin(root * Mth.PI), back = Mth.sin(swing * Mth.PI), lift = Mth.sin(root * Mth.TWO_PI);
        pose.pushPose();
        pose.translate(side * 0.125f, -0.125f, 0);
        if (!player.isInvisible()) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(side * 10));
            pose.translate(side * (0.64f - 0.3f * struck), -0.6f + 0.4f * lift - 0.6f * equip, -0.72f - 0.4f * back);
            pose.mulPose(Axis.YP.rotationDegrees(side * (45 + 70 * struck)));
            pose.mulPose(Axis.ZP.rotationDegrees(side * -20 * Mth.sin(swing * swing * Mth.PI)));
            pose.translate(-side, 3.6f, 3.5f);
            pose.mulPose(Axis.ZP.rotationDegrees(side * 120));
            pose.mulPose(Axis.XP.rotationDegrees(200));
            pose.mulPose(Axis.YP.rotationDegrees(side * -135));
            pose.translate(side * 5.6f, 0, 0);
            hand(event, player, side > 0);
            pose.popPose();
        }
        pose.translate(side * 0.51f, -0.08f - 1.2f * equip, -0.75f);
        pose.translate(side * -0.5f * struck, 0.4f * lift - 0.3f * struck, -0.3f * back);
        pose.mulPose(Axis.XP.rotationDegrees(-45 * struck));
        pose.mulPose(Axis.YP.rotationDegrees(side * -30 * struck));
        tablet(event, player.getItemInHand(event.getHand()), 0.5f);
        pose.popPose();
    }

    private static void hand(RenderHandEvent event, LocalPlayer player, boolean right) {
        PlayerRenderer renderer = (PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().<LocalPlayer>getRenderer(player);
        if (right) renderer.renderRightHand(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), player);
        else renderer.renderLeftHand(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), player);
    }

    /** The model facing the eyes, and on its screen the monitor's picture while there is one. */
    private static void tablet(RenderHandEvent event, ItemStack stack, float size) {
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        pose.scale(size, size, size);
        // the model lies on its back
        pose.mulPose(Axis.XP.rotationDegrees(90));
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, event.getPackedLight(), OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        GlobalPos link = stack.get(Navy.TABLET_LINK.get());
        ResourceLocation picture = link == null || !link.dimension().equals(mc.level.dimension()) ? null : Monitors.held(link.pos());
        if (picture == null) return;
        pose.translate(-0.5f, -0.5f, -0.5f);
        VertexConsumer glass = buffers.getBuffer(RenderType.text(picture));
        corner(glass, pose, LEFT, TOP, 0, 1);
        corner(glass, pose, LEFT, BOTTOM, 0, 0);
        corner(glass, pose, RIGHT, BOTTOM, 1, 0);
        corner(glass, pose, RIGHT, TOP, 1, 1);
    }

    /** The picture is a render target: its first row is the bottom one. */
    private static void corner(VertexConsumer out, PoseStack pose, float x, float z, float u, float v) {
        out.addVertex(pose.last(), x, GLASS, z).setColor(0xFFFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
