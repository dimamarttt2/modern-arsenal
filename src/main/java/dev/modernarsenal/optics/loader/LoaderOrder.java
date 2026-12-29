package dev.modernarsenal.optics.loader;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What a loading arm was told: the {@code round} to bring (empty: any), whether to load at all, {@code single} to stop
 * after one, and the output to bring it to (1-based, 0: any). An arm without an order works as Create has it.
 */
public record LoaderOrder(ItemStack round, boolean on, boolean single, int target) {

    private static final List<Predicate<ItemStack>> SUPPLIES = new ArrayList<>();

    /** Items that are no rounds of their own (propellant, belts): arms bring them whatever round is chosen. */
    public static void registerSupply(Predicate<ItemStack> supply) {
        SUPPLIES.add(supply);
    }

    public static boolean isRound(ItemStack stack) {
        return !stack.isEmpty() && SUPPLIES.stream().noneMatch(p -> p.test(stack));
    }

    public boolean wants(ItemStack stack) {
        return !isRound(stack) || on && (round.isEmpty() || ItemStack.isSameItemSameComponents(round, stack));
    }

    public LoaderOrder stopped() {
        return new LoaderOrder(round, false, false, target);
    }

    public static boolean same(LoaderOrder a, LoaderOrder b) {
        if (a == null || b == null) return a == b;
        return a.on == b.on && a.single == b.single && a.target == b.target && ItemStack.isSameItemSameComponents(a.round, b.round);
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("round", round.saveOptional(registries));
        tag.putBoolean("on", on);
        tag.putBoolean("single", single);
        tag.putInt("target", target);
        return tag;
    }

    public static LoaderOrder load(CompoundTag tag, HolderLookup.Provider registries) {
        return new LoaderOrder(ItemStack.parseOptional(registries, tag.getCompound("round")), tag.getBoolean("on"),
                tag.getBoolean("single"), tag.getInt("target"));
    }
}
