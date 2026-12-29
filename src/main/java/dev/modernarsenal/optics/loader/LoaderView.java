package dev.modernarsenal.optics.loader;

import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What the sight shows of the channel's rounds: a box per kind in reach of its loading arms, picked by its digit, and
 * what each weapon is loaded with (null: nothing known). {@code pending}: how many rounds the whole channel waits for;
 * {@code loading}: how far the weapon the boxes are for is with its next round, null when it can fire or nothing is
 * coming; {@code weapon}: that weapon's index, see {@link #next}.
 */
public record LoaderView(List<Box> boxes, List<Supply> supplies, List<LoadedRound> loaded, int pending, LoadProgress loading, int weapon) {

    /** Propellant in reach; {@code power}: a cartridge's charge, -1 for a plain charge. */
    public record Supply(ItemStack item, int count, int power) {}

    /** {@code queued}: asked for and not loaded yet; {@code standing}: loaded over and over by a script's order. */
    public record Box(ItemStack round, int count, int queued, boolean standing, boolean carried, boolean returned,
                      ResourceLocation type, RoundStats stats) {}

    public static final LoaderView NONE = new LoaderView(List.of(), List.of(), List.of(), 0, null, -1);

    /** Digits 1-9 pick a round; more kinds than that are not shown. */
    public static final int MAX = 9;

    /** The rounds the gunner may pick, in the gunner's order: those the arms can bring that are made for the chosen weapon (null: any). */
    public static List<Loaders.Rounds> choice(ServerLevel level, List<LoaderArm> arms, BlockPos weapon, RoundOrder order) {
        return all(level, arms, weapon, order).stream().limit(MAX).toList();
    }

    /** The same with those past the last digit. */
    public static List<Loaders.Rounds> all(ServerLevel level, List<LoaderArm> arms, BlockPos weapon, RoundOrder order) {
        return order.sort(fitting(level, arms, weapon, Loaders.rounds(arms)));
    }

    /**
     * The weapon to load next, the first of {@code weapons} that is not loaded and has a round on its way or in reach
     * of an arm that serves it; the very first when there is none.
     */
    public static BlockPos next(ServerLevel level, List<LoaderArm> arms, List<BlockPos> weapons) {
        for (BlockPos weapon : weapons) {
            if (LoadedRound.full(level, weapon)) continue;
            List<LoaderArm> serving = arms.stream()
                    .filter(a -> a.modernarsenal$outputs().stream().anyMatch(p -> MountPoint.weapon(p).equals(weapon))).toList();
            if (serving.isEmpty()) continue;
            if (LoadProgress.of(level, weapon, serving) != null || fitting(level, serving, weapon, Loaders.rounds(serving)).stream().anyMatch(r -> r.count() > 0)) return weapon;
        }
        return weapons.getFirst();
    }

    private static List<Loaders.Rounds> fitting(ServerLevel level, List<LoaderArm> arms, BlockPos weapon, List<Loaders.Rounds> all) {
        return weapon == null ? all : all.stream().filter(r -> Fits.test(level, arms, weapon, r.round())).toList();
    }

    /**
     * {@code arms} feed {@code weapon}, the one to load, {@code rounds} is their {@link #choice}; {@code shot} is what that weapon
     * fires or fired last: the figures of the rounds are for its charge.
     */
    public static CompoundTag save(ServerLevel level, List<LoaderArm> arms, List<Loaders.Rounds> rounds, LoaderQueue queue, int pending,
                                   List<BlockPos> weapons, BlockPos weapon, Shot shot) {
        HolderLookup.Provider registries = level.registryAccess();
        CompoundTag tag = new CompoundTag();
        ListTag loaded = new ListTag();
        LoadProgress loading = null;
        for (BlockPos w : weapons) {
            LoadedRound in = LoadedRound.of(level, w);
            loaded.add(LoadedRound.save(in, registries));
            if (in == null && w.equals(weapon)) loading = LoadProgress.of(level, w, arms);
        }
        if (loading != null) {
            tag.putString("loading", loading.type().toString());
            tag.putFloat("fill", loading.fill());
            tag.putFloat("rate", loading.rate());
        }
        tag.put("loaded", loaded);
        tag.putInt("pending", pending);
        tag.putInt("weapon", weapons.indexOf(weapon));
        if (arms.isEmpty()) return tag;
        ListTag list = new ListTag();
        for (Loaders.Rounds r : rounds) {
            CompoundTag entry = new CompoundTag();
            entry.put("round", r.round().save(registries));
            entry.putInt("count", r.count());
            entry.putInt("queued", queue.count(arms, r.round()));
            entry.putString("type", RoundStats.type(r.round()).toString());
            entry.put("stats", RoundStats.of(level, r.round(), shot).save());
            for (LoaderArm arm : arms) {
                LoaderOrder order = arm.modernarsenal$order();
                if (order != null && order.on() && !order.single() && ItemStack.isSameItemSameComponents(order.round(), r.round())) {
                    entry.putBoolean("standing", true);
                }
                if (!ItemStack.isSameItemSameComponents(arm.modernarsenal$held(), r.round())) continue;
                entry.putBoolean(order == null || order.wants(r.round()) ? "carried" : "returned", true);
            }
            list.add(entry);
        }
        tag.put("rounds", list);
        ListTag supplies = new ListTag();
        for (Loaders.Rounds r : fitting(level, arms, weapon, Loaders.supplies(arms))) {
            CompoundTag entry = new CompoundTag();
            entry.put("item", r.round().save(registries));
            entry.putInt("count", r.count());
            entry.putInt("power", Propellant.get().cartridge(r.round()));
            supplies.add(entry);
        }
        tag.put("supplies", supplies);
        return tag;
    }

    public static LoaderView load(CompoundTag tag, HolderLookup.Provider registries) {
        List<Box> boxes = new ArrayList<>();
        for (Tag t : tag.getList("rounds", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            boxes.add(new Box(ItemStack.parseOptional(registries, e.getCompound("round")), e.getInt("count"), e.getInt("queued"),
                    e.getBoolean("standing"), e.getBoolean("carried"), e.getBoolean("returned"),
                    ResourceLocation.parse(e.getString("type")), RoundStats.load(e.getCompound("stats"))));
        }
        List<LoadedRound> loaded = new ArrayList<>();
        for (Tag t : tag.getList("loaded", Tag.TAG_COMPOUND)) loaded.add(LoadedRound.load((CompoundTag) t, registries));
        List<Supply> supplies = new ArrayList<>();
        for (Tag t : tag.getList("supplies", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            supplies.add(new Supply(ItemStack.parseOptional(registries, e.getCompound("item")), e.getInt("count"), e.getInt("power")));
        }
        return new LoaderView(boxes, supplies, loaded, tag.getInt("pending"), !tag.contains("loading") ? null
                : new LoadProgress(ResourceLocation.parse(tag.getString("loading")), tag.getFloat("fill"), tag.getFloat("rate")),
                tag.contains("weapon") ? tag.getInt("weapon") : -1);
    }

    /** What weapon {@code i} is loaded with, null when nothing is known. */
    public LoadedRound loaded(int i) {
        return i < loaded.size() ? loaded.get(i) : null;
    }
}
