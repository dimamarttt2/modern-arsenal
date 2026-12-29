package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.compat.cbc.mixin.QuickfiringBreechAccessor;
import dev.modernarsenal.optics.loader.LoadProgress;
import dev.modernarsenal.optics.loader.Propellant;
import dev.modernarsenal.weapons.CoaxFire;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCannonPropellantBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlockItem;

import java.util.Set;

/** CBC's powder charges and big cartridges. A quick-firing breech gives its spent cartridge when an arm could load it. */
final class CbcPropellant implements Propellant {

    @Override
    public boolean is(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BigCannonPropellantBlock;
    }

    @Override
    public int cartridge(ItemStack stack) {
        return stack.getItem() instanceof BigCartridgeBlockItem ? BigCartridgeBlockItem.getPower(stack) : -1;
    }

    @Override
    public ItemStack spent() {
        return BigCartridgeBlockItem.getWithPower(0);
    }

    /** A cannon with a quick-firing breech, the only kind arms load: the round first, its cartridge after a pause. */
    static LoadProgress.Chamber chamber(ServerLevel level, BlockPos weapon) {
        if (!(CoaxFire.contraptionAt(level, weapon) instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getContraption() instanceof MountedBigCannonContraption cannon)) return null;
        BlockPos pos = cannon.getStartPos();
        if (!(cannon.presentBlockEntities.get(pos.relative(cannon.initialOrientation().getOpposite()))
                instanceof QuickfiringBreechBlockEntity breech)) return null;
        ResourceLocation round = null;
        while (round == null && cannon.presentBlockEntities.get(pos) instanceof IBigCannonBlockEntity barrel) {
            if (barrel.cannonBehavior().block().state().getBlock() instanceof ProjectileBlock<?> block) {
                round = EntityType.getKey(block.getAssociatedEntityType());
            }
            pos = pos.relative(cannon.initialOrientation());
        }
        return new LoadProgress.Chamber(round, Math.max(0, ((QuickfiringBreechAccessor) breech).modernarsenal$loadingCooldown()),
                CBCConfigs.server().cannons.quickfiringBreechLoadingCooldown.get());
    }

    @Override
    public ItemStack takeSpent(ServerLevel level, BlockPos weapon, boolean simulate) {
        if (!(CoaxFire.contraptionAt(level, weapon) instanceof PitchOrientedContraptionEntity entity)
                || !(entity.getContraption() instanceof MountedBigCannonContraption cannon)) return ItemStack.EMPTY;
        BlockPos chamber = cannon.getStartPos();
        BlockPos breechPos = chamber.relative(cannon.initialOrientation().getOpposite());
        if (!(cannon.presentBlockEntities.get(breechPos) instanceof QuickfiringBreechBlockEntity breech) || !breech.canBeAutomaticallyLoaded()
                || !(cannon.presentBlockEntities.get(chamber) instanceof IBigCannonBlockEntity barrel)) return ItemStack.EMPTY;
        StructureBlockInfo info = barrel.cannonBehavior().block();
        if (!(info.state().getBlock() instanceof BigCartridgeBlock block) || BigCartridgeBlock.getPowerFromData(info) != 0) return ItemStack.EMPTY;
        ItemStack spent = block.getExtractedItem(info, level.registryAccess());
        if (simulate) return spent;
        barrel.cannonBehavior().removeBlock();
        BigCannonBlock.writeAndSyncMultipleBlockData(Set.of(chamber), entity, cannon);
        return spent;
    }
}
