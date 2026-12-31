package dev.modernarsenal.weapons.navy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A click on a sonar, a radar or a receiver picks what the monitor will show; one already placed can be clicked to change over. */
public class MonitorItem extends BlockItem {

    private static final String STATION = "station";

    public MonitorItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockEntity clicked = level.getBlockEntity(context.getClickedPos());
        BlockPos picked = picked(stack);
        if (player == null || !(clicked instanceof Station) && (picked == null || !(clicked instanceof MonitorBlockEntity))) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (clicked instanceof MonitorBlockEntity monitor) {
            monitor.show(picked);
            message(player, "linked", level.getBlockState(picked).getBlock().getName());
        } else {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putLong(STATION, clicked.getBlockPos().asLong()));
            message(player, "picked", clicked.getBlockState().getBlock().getName());
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state) {
        BlockPos picked = picked(stack);
        if (picked != null && !level.isClientSide && level.getBlockEntity(pos) instanceof MonitorBlockEntity monitor
                && level.getBlockEntity(picked) instanceof Station) monitor.show(picked);
        return super.updateCustomBlockEntityTag(pos, level, player, stack, state);
    }

    private static BlockPos picked(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains(STATION) ? BlockPos.of(tag.getLong(STATION)) : null;
    }

    private static void message(Player player, String key, Component what) {
        player.displayClientMessage(Component.translatable("block.modernarsenal.monitor." + key, what), true);
    }
}
