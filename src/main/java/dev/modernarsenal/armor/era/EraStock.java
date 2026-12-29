package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What a player pays for modules with, counted in {@link #UNIT}ths of an item. Items stay whole; what is left of the
 * last one a module took a part of is kept with the player, by preset, and shows as a bar on their stack. So stacks
 * merge and split as any others, and a part cannot be multiplied by it.
 */
public final class EraStock {

    /** Units in a whole item. */
    public static final int UNIT = 1000;

    /** What is left of the player's opened element, less than a {@link #UNIT}. */
    public static int left(Player player, @Nullable ResourceLocation preset) {
        return preset == null ? 0 : player.getData(ArmorRegistries.ERA_LEFT.get()).getOrDefault(preset, 0);
    }

    /** Units the player has: the items of a kind and the opened element of {@code preset}. */
    public static int have(Player player, Predicate<ItemStack> kind, @Nullable ResourceLocation preset) {
        return count(player, kind) * UNIT + left(player, preset);
    }

    private static int count(Player player, Predicate<ItemStack> kind) {
        Inventory inventory = player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (kind.test(inventory.getItem(i))) count += inventory.getItem(i).getCount();
        }
        return count;
    }

    /** Takes {@code units}, all or none, the opened element first; a creative player needs none. */
    static boolean take(Player player, Predicate<ItemStack> kind, @Nullable ResourceLocation preset, int units) {
        if (player.getAbilities().instabuild) return true;
        int missing = units - have(player, kind, preset);
        if (missing > 0) {
            player.displayClientMessage(Component.translatable("item.modernarsenal.era.short", text(missing))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        int rest = left(player, preset) - units;
        int items = rest < 0 ? Math.ceilDiv(-rest, UNIT) : 0;
        setLeft(player, preset, rest + items * UNIT);
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && items > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!kind.test(stack)) continue;
            int taken = Math.min(items, stack.getCount());
            stack.shrink(taken);
            items -= taken;
        }
        return true;
    }

    /** Gives {@code units} of {@code item} back, whole ones as items; nothing to a creative player. */
    static void give(Player player, ItemStack item, @Nullable ResourceLocation preset, int units) {
        if (!player.getAbilities().instabuild) put(player, item, preset, units);
    }

    /** {@link #give} to anyone, a creative player too. */
    static void put(Player player, ItemStack item, @Nullable ResourceLocation preset, int units) {
        if (item.isEmpty() || units <= 0) return;
        units += left(player, preset);
        setLeft(player, preset, units % UNIT);
        for (int items = units / UNIT; items > 0; items -= item.getMaxStackSize()) {
            player.getInventory().placeItemBackInInventory(item.copyWithCount(Math.min(items, item.getMaxStackSize())));
        }
    }

    /** Drops what is left of an opened element. */
    public static void clear(Player player, @Nullable ResourceLocation preset) {
        setLeft(player, preset, 0);
    }

    /** Units as a number of items: 4.35. */
    public static String text(int units) {
        return BigDecimal.valueOf(units, 3).stripTrailingZeros().toPlainString();
    }

    private static void setLeft(Player player, @Nullable ResourceLocation preset, int left) {
        if (preset == null || left == left(player, preset)) return;
        Map<ResourceLocation, Integer> all = new HashMap<>(player.getData(ArmorRegistries.ERA_LEFT.get()));
        if (left == 0) all.remove(preset);
        else all.put(preset, left);
        player.setData(ArmorRegistries.ERA_LEFT.get(), Map.copyOf(all));
    }

    private EraStock() {}
}
