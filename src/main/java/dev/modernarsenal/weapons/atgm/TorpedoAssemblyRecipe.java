package dev.modernarsenal.weapons.atgm;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * A torpedo from its modules, laid out any way: one head, one fuse, one engine, and at least one charge and one fuel
 * section, no more than {@link TorpedoBuild#SECTIONS} sections together.
 */
public class TorpedoAssemblyRecipe extends CustomRecipe {

    public TorpedoAssemblyRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !put(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return put(input);
    }

    private static ItemStack put(CraftingInput input) {
        Boolean acoustic = null, electric = null;
        TorpedoBuild.Fuse fuse = null;
        int charge = 0, fuel = 0;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) continue;
            Item item = stack.getItem();
            if (item == Atgm.CHARGE.get()) charge++;
            else if (item == Atgm.FUEL.get()) fuel++;
            else if (acoustic == null && (item == Atgm.HEAD_STRAIGHT.get() || item == Atgm.HEAD_ACOUSTIC.get())) {
                acoustic = item == Atgm.HEAD_ACOUSTIC.get();
            } else if (electric == null && (item == Atgm.ENGINE_GAS.get() || item == Atgm.ENGINE_ELECTRIC.get())) {
                electric = item == Atgm.ENGINE_ELECTRIC.get();
            } else {
                TorpedoBuild.Fuse of = item == Atgm.FUSE_CONTACT.get() ? TorpedoBuild.Fuse.CONTACT
                        : item == Atgm.FUSE_MAGNETIC.get() ? TorpedoBuild.Fuse.MAGNETIC
                        : item == Atgm.FUSE_REMOTE.get() ? TorpedoBuild.Fuse.REMOTE : null;
                if (of == null || fuse != null) return ItemStack.EMPTY;
                fuse = of;
            }
        }
        if (acoustic == null || fuse == null || electric == null || charge == 0 || fuel == 0
                || charge + fuel > TorpedoBuild.SECTIONS) return ItemStack.EMPTY;
        ItemStack out = Atgm.MODULAR_TORPEDO.toStack();
        out.set(Atgm.BUILD.get(), new TorpedoBuild(acoustic, fuse, electric, charge, fuel, TorpedoBuild.DEFAULT.depth()));
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 5;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return Atgm.ASSEMBLY.get();
    }
}
