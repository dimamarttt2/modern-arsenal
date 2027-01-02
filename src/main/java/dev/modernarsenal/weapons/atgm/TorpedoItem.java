package dev.modernarsenal.weapons.atgm;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** An assembled modular torpedo: its build is on the stack, a use in the air sets the depth it runs at. */
public class TorpedoItem extends Item {

    private static final String KEY = "tooltip.modernarsenal.torpedo.";

    public TorpedoItem(Properties properties) {
        super(properties);
    }

    public static TorpedoBuild build(ItemStack stack) {
        return stack.getOrDefault(Atgm.BUILD.get(), TorpedoBuild.DEFAULT);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            TorpedoBuild build = build(stack).deeper(player.isShiftKeyDown() ? -1 : 1);
            stack.set(Atgm.BUILD.get(), build);
            player.displayClientMessage(Component.translatable(KEY + "depth", build.depth()), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        TorpedoBuild build = build(stack);
        lines.add(line(build.acoustic() ? "head.acoustic" : "head.straight"));
        lines.add(line("fuse." + build.fuse().getSerializedName()));
        lines.add(line(build.electric() ? "engine.electric" : "engine.gas"));
        lines.add(line("sections", build.charge(), build.fuel()));
        lines.add(line("depth", build.depth()));
    }

    private static MutableComponent line(String key, Object... args) {
        return Component.translatable(KEY + key, args).withStyle(ChatFormatting.GRAY);
    }
}
