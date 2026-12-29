package dev.modernarsenal.armor.client;

import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.armor.era.EraCellItem;
import dev.modernarsenal.armor.era.EraStock;
import dev.modernarsenal.armor.net.EraCopiedPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The player's opened element ({@link EraStock}): a bar on the first stack of its kind they carry, as on a worn tool. */
final class EraStockBar {

    static void register(RegisterItemDecorationsEvent event) {
        for (EraCellItem cell : ArmorRegistries.cells()) event.register(cell, EraStockBar::render);
    }

    private static boolean render(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        int left = left(Minecraft.getInstance().player, stack);
        if (left == 0) return false;
        int wide = Math.max(1, Math.round(13F * left / EraStock.UNIT));
        graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 15, y + 15, 0xFF000000);
        graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 2 + wide, y + 14,
                0xFF000000 | Mth.hsvToRgb(left / (3F * EraStock.UNIT), 1, 1));
        return false;
    }

    static void tooltip(ItemTooltipEvent event) {
        int left = left(event.getEntity(), event.getItemStack());
        if (left == 0) return;
        event.getToolTip().add(Component.translatable("item.modernarsenal.era.left", left / 10F).withStyle(ChatFormatting.YELLOW));
    }

    /** The pick-block button in an inventory copies the stack under the mouse, or deals out the one held as it is dragged. */
    static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.getAbilities().instabuild
                || !(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || !mc.options.keyPickItem.matchesMouse(event.getButton())) return;
        ItemStack carried = screen.getMenu().getCarried();
        Slot slot = screen.getSlotUnderMouse();
        copied(mc.player, carried.isEmpty() && slot != null ? slot.getItem() : carried);
    }

    /** Copies are whole: the opened element goes, or its bar would show on them. */
    static void copied(Player player, ItemStack stack) {
        if (stack.getItem() instanceof EraCellItem cell && EraStock.left(player, cell.preset()) > 0) {
            PacketDistributor.sendToServer(new EraCopiedPacket(cell.preset()));
        }
    }

    /** What the bar on this very stack shows; 0 for none. */
    private static int left(Player player, ItemStack stack) {
        if (player == null || !(stack.getItem() instanceof EraCellItem cell)) return 0;
        int left = EraStock.left(player, cell.preset());
        if (left == 0) return 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(cell)) return inventory.getItem(i) == stack ? left : 0;
        }
        return 0;
    }

    private EraStockBar() {}
}
