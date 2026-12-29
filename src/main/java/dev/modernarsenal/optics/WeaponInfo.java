package dev.modernarsenal.optics;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * A weapon's short description for menus: its kind ({@code weapon_type.modernarsenal.<type>}), the material it is
 * made of (null when it has none) and the ammunition it holds (empty when unknown). The mods that know the weapon
 * register a reader.
 */
public record WeaponInfo(String type, ResourceLocation material, ItemStack ammo) {

    public WeaponInfo(String type, ResourceLocation material) {
        this(type, material, ItemStack.EMPTY);
    }

    private static final List<BiFunction<ServerLevel, BlockPos, WeaponInfo>> READERS = new ArrayList<>();

    public static void register(BiFunction<ServerLevel, BlockPos, WeaponInfo> reader) {
        READERS.add(reader);
    }

    /** What the first reader that knows the weapon at {@code pos} says, else null. */
    public static WeaponInfo of(ServerLevel level, BlockPos pos) {
        for (var reader : READERS) {
            WeaponInfo info = reader.apply(level, pos);
            if (info != null) return info;
        }
        return null;
    }
}
