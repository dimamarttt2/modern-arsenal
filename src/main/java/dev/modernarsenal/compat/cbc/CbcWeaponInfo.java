package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;

import java.util.Locale;

/** A mounted CBC cannon: big cannon, autocannon or another mod's kind, and the material of the block it was assembled from. */
final class CbcWeaponInfo {

    static WeaponInfo read(ServerLevel level, BlockPos pos) {
        var entity = CoaxFire.contraptionAt(level, pos);
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption c)) return null;
        StructureBlockInfo start = c.getBlocks().get(c.getStartPos());
        Block block = start == null ? null : start.state().getBlock();
        return switch (c) {
            case MountedBigCannonContraption b -> new WeaponInfo("big_cannon",
                    block instanceof BigCannonBlock big ? big.getCannonMaterial().name() : null);
            case MountedAutocannonContraption a -> new WeaponInfo("autocannon",
                    block instanceof AutocannonBlock auto ? auto.getAutocannonMaterial().name() : null);
            default -> new WeaponInfo(kind(c), null);
        };
    }

    /** Another mod's mounted cannon (Modern Warfare rotary, CBC-MS dual...): its kind from the class, {@code MountedXContraption} → x. */
    private static String kind(AbstractMountedCannonContraption c) {
        String name = c.getClass().getSimpleName().replace("Mounted", "").replace("Contraption", "");
        return name.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private CbcWeaponInfo() {}
}
