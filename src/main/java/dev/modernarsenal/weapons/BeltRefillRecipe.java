package dev.modernarsenal.weapons;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** A belt box with cartridges of its caliber: as many as fit, the last ones may fill it only in part. */
public class BeltRefillRecipe extends CustomRecipe {

    public BeltRefillRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !fill(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return fill(input);
    }

    private static ItemStack fill(CraftingInput input) {
        ItemStack box = ItemStack.EMPTY;
        CartridgeItem cartridges = null;
        int handfuls = 0;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof MagazineItem && !MagazineItem.creative(stack) && box.isEmpty()) {
                box = stack;
            } else if (stack.getItem() instanceof CartridgeItem c && (cartridges == null || cartridges == c)) {
                cartridges = c;
                handfuls++;
            } else {
                return ItemStack.EMPTY;
            }
        }
        if (cartridges == null || !(box.getItem() instanceof MagazineItem magazine)
                || !magazine.caliber().equals(cartridges.caliber)) return ItemStack.EMPTY;
        // every handful has to add something, or it would be spent for nothing
        int missing = box.getDamageValue();
        if ((handfuls - 1) * cartridges.rounds >= missing) return ItemStack.EMPTY;
        ItemStack out = box.copyWithCount(1);
        out.setDamageValue(Math.max(0, missing - handfuls * cartridges.rounds));
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WeaponsRegistries.BELT_REFILL.get();
    }
}
