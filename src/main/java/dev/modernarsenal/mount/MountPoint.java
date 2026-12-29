package dev.modernarsenal.mount;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A mount as a mechanical arm's target: whatever weapon is on it now takes and gives through its own target. */
public final class MountPoint extends ArmInteractionPoint {

    public static final class Type extends ArmInteractionPointType {

        @Override
        public boolean canCreatePoint(Level level, BlockPos pos, BlockState state) {
            return Mount.at(level, pos).isPresent();
        }

        @Override
        public ArmInteractionPoint createPoint(Level level, BlockPos pos, BlockState state) {
            return new MountPoint(this, level, pos, state);
        }
    }

    private ArmInteractionPoint weapon;

    private MountPoint(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
        super(type, level, pos, state);
    }

    /** The block an arm's target feeds: the weapon for a mount, else the target's own. */
    public static BlockPos weapon(ArmInteractionPoint point) {
        BlockPos on = point instanceof MountPoint mount ? mount.weaponPos() : null;
        return on == null ? point.getPos() : on;
    }

    private BlockPos weaponPos() {
        return Mount.at(level, pos).map(Mount::weapon).orElse(null);
    }

    private ArmInteractionPoint weapon() {
        BlockPos at = weaponPos();
        if (at == null || at.equals(pos)) return weapon = null;
        if (weapon == null || !weapon.getPos().equals(at) || !weapon.isValid()) {
            weapon = ArmInteractionPoint.create(level, at, level.getBlockState(at));
        }
        return weapon;
    }

    @Override
    public ItemStack insert(ArmBlockEntity arm, ItemStack stack, boolean simulate) {
        if (pos.equals(weaponPos())) {
            return Mount.at(level, pos).map(Mount::cannon).map(cannon -> cannon.insert(stack, simulate)).orElse(stack);
        }
        ArmInteractionPoint to = weapon();
        return to == null ? stack : to.insert(arm, stack, simulate);
    }

    @Override
    public ItemStack extract(ArmBlockEntity arm, int slot, int amount, boolean simulate) {
        ArmInteractionPoint from = weapon();
        return from == null ? ItemStack.EMPTY : from.extract(arm, slot, amount, simulate);
    }

    @Override
    public int getSlotCount(ArmBlockEntity arm) {
        ArmInteractionPoint from = weapon();
        return from == null ? 0 : from.getSlotCount(arm);
    }
}
