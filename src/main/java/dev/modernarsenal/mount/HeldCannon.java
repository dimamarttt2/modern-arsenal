package dev.modernarsenal.mount;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** A cannon built of blocks that a mount assembles and holds by itself, without a cannon mount of its mod. */
public interface HeldCannon {

    interface Kind {

        boolean is(BlockState state);

        /** The cannon the block belongs to, as its mod assembles it. Throws when the blocks make no cannon. */
        Shape survey(Level level, BlockPos at) throws AssemblyException;

        HeldCannon create(Mount mount);
    }

    /** Where a cannon points and all its blocks. */
    record Shape(Direction front, Set<BlockPos> blocks) {}

    /** The assembled cannon, null when there is none. */
    @Nullable
    AbstractContraptionEntity entity();

    void assemble(BlockPos at) throws AssemblyException;

    /** Puts its blocks back where they stood. */
    void takeApart();

    /** Every tick on both sides after the mount has turned. */
    void carry(Seat seat);

    /** The mount's fire signal, 0 to 15; {@code toggled} when it has just come on or gone. */
    void signal(int power, boolean toggled);

    /** What is left of a round given by an arm. */
    ItemStack insert(ItemStack stack, boolean simulate);
}
