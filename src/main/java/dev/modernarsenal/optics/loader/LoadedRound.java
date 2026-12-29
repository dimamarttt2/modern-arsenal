package dev.modernarsenal.optics.loader;

import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunTables;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.block.GunHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** What a weapon would fire now: its projectile, the item it was loaded as (empty when unknown) and its figures. */
public record LoadedRound(ResourceLocation type, ItemStack item, RoundStats stats) {

    /** Null for an empty weapon, one that cannot be read, and a machine gun, which has its belt. */
    static LoadedRound of(ServerLevel level, BlockPos weapon) {
        if (!level.hasChunkAt(weapon)) return null;
        if (level.getBlockEntity(weapon) instanceof AtgmLauncherBlockEntity launcher) {
            ItemStack next = launcher.next();
            return Atgm.typeOf(next).map(t -> new LoadedRound(t.id(), next.copyWithCount(1), RoundStats.missile(t))).orElse(null);
        }
        if (GunHost.at(level, weapon).isPresent()) return null;
        Shot shot = Ballistics.loaded(level, weapon);
        return shot == null ? inSlot(level, weapon) : new LoadedRound(shot.type(), RoundStats.item(shot.type()), RoundStats.of(level, shot.type(), shot.speed()));
    }

    /** A gun that keeps its ammunition as an item: what lies there, with the speed its table gives. */
    private static LoadedRound inSlot(ServerLevel level, BlockPos weapon) {
        WeaponInfo info = WeaponInfo.of(level, weapon);
        if (info == null || info.ammo().isEmpty()) return null;
        ResourceLocation id = RoundStats.type(info.ammo());
        Shot shot = GunTables.shot(level, weapon);
        return new LoadedRound(id, info.ammo(), RoundStats.of(level, id, shot == null ? 0 : shot.speed()));
    }

    /** Nothing to bring to the weapon: it is loaded (a launcher in every tube), or it is a machine gun. */
    static boolean full(ServerLevel level, BlockPos weapon) {
        if (!level.hasChunkAt(weapon) || GunHost.at(level, weapon).isPresent()) return true;
        if (level.getBlockEntity(weapon) instanceof AtgmLauncherBlockEntity launcher) return launcher.loaded() >= launcher.tubes();
        return of(level, weapon) != null;
    }

    public Component name() {
        return item.isEmpty() ? BuiltInRegistries.ENTITY_TYPE.getOptional(type).map(t -> t.getDescription())
                .orElse(Component.literal(type.getPath())) : item.getHoverName();
    }

    static CompoundTag save(LoadedRound round, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (round == null) return tag;
        tag.putString("type", round.type.toString());
        tag.put("item", round.item.saveOptional(registries));
        tag.put("stats", round.stats.save());
        return tag;
    }

    static LoadedRound load(CompoundTag tag, HolderLookup.Provider registries) {
        ResourceLocation type = tag.contains("type") ? ResourceLocation.tryParse(tag.getString("type")) : null;
        return type == null ? null : new LoadedRound(type, ItemStack.parseOptional(registries, tag.getCompound("item")),
                RoundStats.load(tag.getCompound("stats")));
    }
}
