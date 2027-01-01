package dev.modernarsenal.compat.cbcms.mixin;

import com.cainiao1053.cbcmoreshells.blocks.ammo_rack.AmmoRackBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.foundation.item.SmartInventory;
import dev.modernarsenal.optics.loader.StockedPoint;
import dev.modernarsenal.weapons.atgm.Atgm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The ammo rack gives an arm CBC's rounds only and takes nothing back: here it gives missiles too, and takes a round
 * the arm brings back. The second target is the point cbcmsmwcompat puts in place of the rack's own.
 */
@Pseudo
@Mixin(targets = {"com.cainiao1053.cbcmoreshells.blocks.ammo_rack.AmmoRackInteractionPoint",
        "com.qkdream.cbcmsmwcompat.ammorack.RackCompatInteractionPoint"}, remap = false)
public abstract class AmmoRackPointMixin implements StockedPoint {

    @Override
    public int modernarsenal$stock(int slot) {
        SmartInventory rack = modernarsenal$rack();
        return rack == null || slot >= rack.getSlots() ? 0 : rack.getStackInSlot(slot).getCount();
    }

    @Inject(method = "extract", at = @At("RETURN"), cancellable = true)
    private void modernarsenal$missiles(ArmBlockEntity arm, int slot, int amount, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        SmartInventory rack = cir.getReturnValue().isEmpty() ? modernarsenal$rack() : null;
        if (rack == null || slot >= rack.getSlots()) return;
        ItemStack stack = rack.getStackInSlot(slot);
        if (Atgm.typeOf(stack).isPresent() && rack.isItemValid(slot, stack)) cir.setReturnValue(rack.extractItem(slot, amount, simulate));
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$takeBack(ArmBlockEntity arm, ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        SmartInventory rack = modernarsenal$rack();
        cir.setReturnValue(rack == null ? stack : ItemHandlerHelper.insertItem(rack, stack, simulate));
    }

    @Unique
    private SmartInventory modernarsenal$rack() {
        ArmInteractionPoint point = (ArmInteractionPoint) (Object) this;
        return point.getLevel().getBlockEntity(point.getPos()) instanceof AmmoRackBlockEntity rack ? rack.getInventory() : null;
    }
}
