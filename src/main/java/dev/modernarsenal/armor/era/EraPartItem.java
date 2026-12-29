package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * An ERA module or stand. Parts are set only in the node's workspace; in the hand it opens that (sneak + right-click,
 * client side) or, on a part, fills what has gone off ({@link EraWorkspace#touch}).
 */
public abstract class EraPartItem extends Item {

    /** Real millimetres per block, from the Kontakt-1 bricks of the reference T-80BV (314 mm container = 0.53 block). */
    public static final float MM_PER_BLOCK = 590;

    protected EraPartItem(Properties properties) {
        super(properties);
    }

    public abstract EraPart.Kind kind();

    /** The part's size in blocks; null if the stack cannot make one (a module of an unknown preset). */
    public abstract @Nullable Vector3f size(@Nullable Level level, ItemStack stack);

    public abstract @Nullable ResourceLocation preset(ItemStack stack);

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (!player.isShiftKeyDown()) player.displayClientMessage(Component.translatable("item.modernarsenal.era.where"), true);
        return InteractionResultHolder.pass(stack);
    }

    /** Stacks from when parts were set by hand carry the angles they were set at, which keep them from stacking. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide) return;
        stack.remove(ArmorRegistries.ERA_TURN.get());
        stack.remove(ArmorRegistries.ERA_TILT.get());
    }
}
