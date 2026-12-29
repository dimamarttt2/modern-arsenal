package dev.modernarsenal.compat.offroad;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlock;
import dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** Offroad's wheel mount with a solid wheel. Same states and saved data, so changing the id converts a mount. */
public final class ArsenalWheelBlock extends WheelMountBlock {

    public ArsenalWheelBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntityType<? extends WheelMountBlockEntity> getBlockEntityType() {
        return OffroadCompat.WHEEL_MOUNT_BE.get();
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        List<ItemRequirement.StackRequirement> items = new ArrayList<>();
        items.add(new ItemRequirement.StackRequirement(new ItemStack(this), ItemRequirement.ItemUseType.CONSUME));
        if (blockEntity instanceof WheelMountBlockEntity wheel && !wheel.getHeldItem().isEmpty()) {
            items.add(new ItemRequirement.StrictNbtStackRequirement(wheel.getHeldItem(), ItemRequirement.ItemUseType.CONSUME));
        }
        return new ItemRequirement(items);
    }
}
