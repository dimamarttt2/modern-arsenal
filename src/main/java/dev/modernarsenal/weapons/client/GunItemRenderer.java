package dev.modernarsenal.weapons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.weapons.MachineGunItem;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.block.MachineGunBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** A machine gun item drawn as the variant it carries, on its mount: the same model as the placed block. */
final class GunItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static GunItemRenderer instance;

    static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (instance == null) instance = new GunItemRenderer();
            return instance;
        }
    };

    private GunItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffers,
                             int light, int overlay) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof MachineGunBlock)) return;
        MachineGunProfile profile = level.registryAccess().registry(MachineGunProfile.KEY)
                .map(r -> r.get(MachineGunItem.variant(stack))).orElse(null);
        if (profile != null) MachineGunRenderer.renderItem(profile, poseStack, buffers, light);
    }
}
