package dev.modernarsenal.weapons.navy;

import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** A monitor to carry: used on one it is linked to it, used anywhere else it opens its window. */
public class TabletItem extends Item {

    private static final String KEY = "item.modernarsenal.tablet.";

    public TabletItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        if (!(level.getBlockEntity(context.getClickedPos()) instanceof MonitorBlockEntity monitor)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            stack.set(Navy.TABLET_LINK.get(), GlobalPos.of(level.dimension(), monitor.main().getBlockPos()));
            say(context.getPlayer(), "linked", ChatFormatting.GREEN);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            MonitorBlockEntity monitor = monitor(level, stack);
            if (!stack.has(Navy.TABLET_LINK.get())) say(player, "unlinked", ChatFormatting.YELLOW);
            else if (monitor == null) say(player, "lost", ChatFormatting.RED);
            else {
                monitor.show(server);
                PacketDistributor.sendToPlayer(server, new TabletOpen(monitor.getBlockPos()));
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** The one it is linked to, null while that is gone, not loaded or in another dimension. */
    private static MonitorBlockEntity monitor(Level level, ItemStack stack) {
        GlobalPos link = stack.get(Navy.TABLET_LINK.get());
        return link != null && link.dimension().equals(level.dimension()) && level.isLoaded(link.pos())
                && level.getBlockEntity(link.pos()) instanceof MonitorBlockEntity monitor ? monitor.main() : null;
    }

    /** Whether the player holds a tablet of this monitor. */
    static boolean shows(Player player, MonitorBlockEntity monitor) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(Navy.TABLET.get()) && monitor(player.level(), stack) == monitor) return player.isAlive();
        }
        return false;
    }

    private static void say(Player player, String key, ChatFormatting colour) {
        if (player != null) player.displayClientMessage(Component.translatable(KEY + key).withStyle(colour), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        GlobalPos link = stack.get(Navy.TABLET_LINK.get());
        tooltip.add((link == null ? Component.translatable(KEY + "unlinked") : Component.translatable(KEY + "link", link.pos().toShortString())).withStyle(ChatFormatting.GRAY));
    }
}
