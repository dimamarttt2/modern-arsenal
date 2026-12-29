package dev.modernarsenal.compat.mianbao;

import dev.modernarsenal.optics.WeaponInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** A mianbao gun block's kind, from its id (rotary, auto, flame, grenade, heavy machine gun, station), and its ammunition. */
final class MianbaoWeaponInfo {

    private static final String[][] KINDS = {
            {"rotary", "rotary_cannon"},
            {"autocannon", "autocannon"},
            {"flamelauncher", "flamethrower"},
            {"grenade", "grenade_launcher"},
            {"antimangrenade", "grenade_launcher"},
            {"heavymachinegun", "heavy_machine_gun"},
            {"heavycannonweaponstation", "weapon_station"},
    };

    static WeaponInfo read(ServerLevel level, BlockPos pos) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        if (!MianbaoCompat.MOD.equals(id.getNamespace())) return null;
        String path = id.getPath();
        for (String[] kind : KINDS) if (path.contains(kind[0])) return new WeaponInfo(kind[1], null, ammo(level, pos));
        return null;
    }

    /** The round the gun fires next: its procedures take it from slot 0 of the block entity, a {@link Container} (as {@code LegacyInventoryAccess} reads it). */
    private static ItemStack ammo(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof Container items && items.getContainerSize() > 0
                ? items.getItem(0).copy() : ItemStack.EMPTY;
    }

    private MianbaoWeaponInfo() {}
}
