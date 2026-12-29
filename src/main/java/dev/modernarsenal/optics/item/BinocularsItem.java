package dev.modernarsenal.optics.item;

import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.binoculars.Binoculars;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpyglassItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

/**
 * Binoculars: right-click an optics channel, a Luacuit or a computer to link it; shift + right-click in the air opens
 * the menu (tick, unlink, the channels' weapons, numbers for scripts, hold or toggle the view); look through them, and
 * the attack button lases a point for every ticked link. Holding the button clears it.
 */
public class BinocularsItem extends SpyglassItem {

    public BinocularsItem(Properties properties) {
        super(properties);
    }

    /** Not a spyglass to the game: its scope, zoom and slow mouse are drawn by the binoculars themselves. */
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return ability != ItemAbilities.SPYGLASS_SCOPE && super.canPerformAction(stack, ability);
    }

    /** Before the block's own use: a Luacuit or a computer would open its screen instead. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Binoculars.Kind kind = Binoculars.kind(level, context.getClickedPos());
        if (kind == Binoculars.Kind.MISSING) return InteractionResult.PASS;
        Player player = context.getPlayer();
        if (!level.isClientSide) {
            BinocularsLinks links = Binoculars.links(stack);
            GlobalPos pos = GlobalPos.of(level.dimension(), context.getClickedPos().immutable());
            String key = links.indexOf(pos) >= 0 ? "already" : links.links().size() >= BinocularsLinks.MAX_LINKS ? "full" : "linked";
            stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), links.with(pos));
            if (player != null) player.displayClientMessage(Component.translatable("item.modernarsenal.binoculars." + key,
                    Component.translatable("item.modernarsenal.binoculars.kind." + kind.name().toLowerCase()),
                    pos.pos().toShortString()).withStyle(key.equals("linked") ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // in toggle mode the client switches the view itself: nothing is used
        if (!player.isShiftKeyDown()) return Binoculars.links(player.getItemInHand(hand)).toggle()
                ? InteractionResultHolder.pass(player.getItemInHand(hand)) : super.use(level, player, hand);
        if (player instanceof ServerPlayer server) Binoculars.showMenu(server);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    /** Binoculars from before several links keep their channel. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        GlobalPos old = stack.get(OpticsRegistries.BINOCULARS_LINK.get());
        if (old == null || level.isClientSide) return;
        stack.set(OpticsRegistries.BINOCULARS_LINKS.get(), Binoculars.links(stack).with(old));
        stack.remove(OpticsRegistries.BINOCULARS_LINK.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BinocularsLinks links = Binoculars.links(stack);
        tooltip.add(links.links().isEmpty()
                ? Component.translatable("item.modernarsenal.binoculars.unlinked").withStyle(ChatFormatting.GRAY)
                : Component.translatable("item.modernarsenal.binoculars.links", links.ticked().size(), links.links().size())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.modernarsenal.binoculars.menu_hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
