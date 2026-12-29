package dev.modernarsenal.weapons;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A belt box for one caliber. Rounds left = max damage - damage, so the bar shows the belt; an empty box stays.
 * The creative box fits every caliber and never runs out.
 */
public class MagazineItem extends Item {

    private final String caliber;
    private final boolean creative;

    public MagazineItem(String caliber, int capacity, boolean creative, Properties properties) {
        super(creative ? properties.stacksTo(1) : properties.stacksTo(1).durability(capacity));
        this.caliber = caliber;
        this.creative = creative;
    }

    public boolean fits(String gunCaliber) {
        return creative || caliber.equals(gunCaliber);
    }

    String caliber() {
        return caliber;
    }

    public static int rounds(ItemStack stack) {
        if (!(stack.getItem() instanceof MagazineItem magazine)) return 0;
        return magazine.creative ? Integer.MAX_VALUE : stack.getMaxDamage() - stack.getDamageValue();
    }

    public static boolean creative(ItemStack stack) {
        return stack.getItem() instanceof MagazineItem magazine && magazine.creative;
    }

    /** Takes one round; false when the box is empty. */
    public static boolean take(ItemStack stack) {
        if (rounds(stack) <= 0) return false;
        if (!creative(stack)) stack.setDamageValue(stack.getDamageValue() + 1);
        return true;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return !creative;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(creative
                ? Component.translatable("weapons.modernarsenal.magazine.creative")
                : Component.translatable("weapons.modernarsenal.magazine.rounds", rounds(stack), stack.getMaxDamage()));
        if (!creative) tooltip.add(Component.translatable("weapons.modernarsenal.magazine.refill").withStyle(ChatFormatting.DARK_GRAY));
    }
}
