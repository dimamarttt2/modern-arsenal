package dev.modernarsenal.weapons;

import dev.modernarsenal.weapons.block.MachineGunBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A machine gun as an item: it carries its variant, so a gun goes where it has no settings screen (on a cannon) as
 * the one chosen. Sneak + use in the air steps to the next variant of its mount.
 */
public class MachineGunItem extends BlockItem {

    public MachineGunItem(MachineGunBlock block, Properties properties) {
        super(block, properties);
    }

    /** The variant the stack places: the one chosen on it, else its block's default. */
    public static ResourceLocation variant(ItemStack stack) {
        ResourceLocation chosen = stack.get(WeaponsRegistries.VARIANT.get());
        if (chosen != null || !(stack.getItem() instanceof MachineGunItem item)) return chosen;
        return ((MachineGunBlock) item.getBlock()).defaultVariant();
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        InteractionResult result = super.place(context);
        if (result.consumesAction() && context.getLevel() instanceof ServerLevel level) {
            CoaxMount.settle(level, pos, pos.relative(context.getClickedFace().getOpposite()));
        }
        return result;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) return super.use(level, player, hand);
        if (!level.isClientSide) {
            List<ResourceLocation> all = ((MachineGunBlock) getBlock()).variants(level.registryAccess());
            if (all.isEmpty()) return InteractionResultHolder.pass(stack);
            ResourceLocation next = all.get((all.indexOf(variant(stack)) + 1) % all.size());
            stack.set(WeaponsRegistries.VARIANT.get(), next);
            player.displayClientMessage(name(next), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(name(variant(stack)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("weapons.modernarsenal.item.variant_hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static net.minecraft.network.chat.MutableComponent name(ResourceLocation variant) {
        return Component.translatable("weapons.modernarsenal.variant." + variant.getPath());
    }
}
