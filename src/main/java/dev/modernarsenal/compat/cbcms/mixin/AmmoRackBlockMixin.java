package dev.modernarsenal.compat.cbcms.mixin;

import com.cainiao1053.cbcmoreshells.blocks.ammo_rack.AmmoRackBlock;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The rack puts what it gives over whatever the hand holds, which is lost: a full hand keeps its own, the rest goes to the inventory. */
@Mixin(value = AmmoRackBlock.class, remap = false)
public abstract class AmmoRackBlockMixin {

    @WrapOperation(method = "useWithoutItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V"))
    private void modernarsenal$keepHeld(Player player, InteractionHand hand, ItemStack taken, Operation<Void> original) {
        if (player.getItemInHand(hand).isEmpty()) original.call(player, hand, taken);
        else if (!taken.isEmpty()) player.getInventory().placeItemBackInInventory(taken);
    }
}
