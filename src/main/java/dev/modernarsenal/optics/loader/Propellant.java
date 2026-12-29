package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Charges and cartridges as the cannon mod knows them, and the spent cartridges left in its breeches. */
public interface Propellant {

    Propellant NONE = new Propellant() {};

    /** Whether the item is a propellant charge or a cartridge, full or spent. */
    default boolean is(ItemStack stack) {
        return false;
    }

    /** The charge in a cartridge, 0 for a spent one; -1 for anything else. */
    default int cartridge(ItemStack stack) {
        return -1;
    }

    /** A spent cartridge, empty when there is no such thing. */
    default ItemStack spent() {
        return ItemStack.EMPTY;
    }

    /** Takes the spent cartridge out of the weapon's breech; empty when there is none or the breech is busy. */
    default ItemStack takeSpent(ServerLevel level, BlockPos weapon, boolean simulate) {
        return ItemStack.EMPTY;
    }

    default boolean isSpent(ItemStack stack) {
        return !stack.isEmpty() && cartridge(stack) == 0;
    }

    /** Whether an arm's output is a bin for spent cartridges rather than a weapon: it takes one. */
    default boolean isBin(ArmBlockEntity arm, ArmInteractionPoint point) {
        ItemStack spent = spent();
        return !spent.isEmpty() && point.insert(arm, spent, true).isEmpty();
    }

    static Propellant get() {
        return Holder.value;
    }

    static void set(Propellant value) {
        Holder.value = value;
    }

    final class Holder {
        private static Propellant value = NONE;

        private Holder() {}
    }
}
