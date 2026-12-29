package dev.modernarsenal.weapons;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A handful of cartridges that fill a belt box of their caliber ({@link BeltRefillRecipe}). */
public class CartridgeItem extends Item {

    final String caliber;
    final int rounds;

    public CartridgeItem(String caliber, int rounds, Properties properties) {
        super(properties);
        this.caliber = caliber;
        this.rounds = rounds;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("weapons.modernarsenal.cartridges.rounds", rounds).withStyle(ChatFormatting.GRAY));
    }
}
