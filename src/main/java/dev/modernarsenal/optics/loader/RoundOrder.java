package dev.modernarsenal.optics.loader;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The gunner's own order of the rounds in a channel. Rounds never moved come after the moved ones, in the order of
 * {@link Loaders#rounds}; those out of reach now keep their places.
 */
public final class RoundOrder {

    private final List<ItemStack> ranked = new ArrayList<>();

    public List<Loaders.Rounds> sort(List<Loaders.Rounds> rounds) {
        if (ranked.isEmpty()) return rounds;
        return rounds.stream().sorted(Comparator.comparingInt(r -> {
            int at = Loaders.find(ranked, r.round());
            return at < 0 ? Integer.MAX_VALUE : at;
        })).toList();
    }

    /** Moves round {@code index} of the shown ones a place up; the first goes to the end. */
    public void raise(List<ItemStack> shown, int index) {
        if (index >= 0 && index < shown.size()) move(shown, shown.get(index), index == 0 ? shown.size() - 1 : index - 1);
    }

    /** Moves a round to place {@code to} of the shown ones. */
    public void move(List<ItemStack> shown, ItemStack round, int to) {
        int from = Loaders.find(shown, round);
        if (from < 0 || to < 0 || to >= shown.size()) return;
        List<Integer> places = new ArrayList<>();
        for (ItemStack each : shown) {
            int at = Loaders.find(ranked, each);
            if (at < 0) {
                at = ranked.size();
                ranked.add(each.copyWithCount(1));
            }
            places.add(at);
        }
        List<ItemStack> now = new ArrayList<>(shown);
        now.add(to, now.remove(from));
        for (int i = 0; i < now.size(); i++) ranked.set(places.get(i), now.get(i).copyWithCount(1));
    }

    public ListTag save(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ItemStack round : ranked) list.add(round.save(registries));
        return list;
    }

    public void load(ListTag list, HolderLookup.Provider registries) {
        ranked.clear();
        for (Tag t : list) {
            ItemStack round = ItemStack.parseOptional(registries, (CompoundTag) t);
            if (!round.isEmpty()) ranked.add(round);
        }
    }
}
