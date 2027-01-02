package dev.modernarsenal.optics.loader;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * A channel's weapons as the sight and the binoculars list them. {@code chosen}: the one the ballistics is for;
 * {@code rounds} and {@code tubes}: a launcher's loaded missiles and its size, -1 and 0 for other weapons;
 * {@code battery}: the state in the battery; {@code loaders}: whether the channel has loading arms.
 */
public record WeaponsView(int chosen, List<Weapon> weapons, boolean loaders, LoaderView loader) {

    public record Weapon(String name, int rounds, int tubes, int battery) {}

    public int count() {
        return weapons.size();
    }

    /** The server's side of it: {@code loader} is a saved {@link LoaderView}. */
    public static CompoundTag save(int chosen, List<Weapon> weapons, boolean loaders, CompoundTag loader) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("chosen", chosen);
        ListTag names = new ListTag();
        for (Weapon w : weapons) names.add(StringTag.valueOf(w.name));
        tag.put("names", names);
        tag.putIntArray("rounds", weapons.stream().mapToInt(Weapon::rounds).toArray());
        tag.putIntArray("tubes", weapons.stream().mapToInt(Weapon::tubes).toArray());
        tag.putIntArray("battery", weapons.stream().mapToInt(Weapon::battery).toArray());
        tag.putBoolean("loaders", loaders);
        tag.put("loader", loader);
        return tag;
    }

    public static WeaponsView load(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag names = tag.getList("names", Tag.TAG_STRING);
        int[] rounds = tag.getIntArray("rounds");
        int[] tubes = tag.getIntArray("tubes");
        int[] battery = tag.getIntArray("battery");
        List<Weapon> weapons = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) weapons.add(new Weapon(names.getString(i), rounds[i], tubes[i], battery[i]));
        return new WeaponsView(tag.getInt("chosen"), weapons, tag.getBoolean("loaders"), LoaderView.load(tag.getCompound("loader"), registries));
    }
}
