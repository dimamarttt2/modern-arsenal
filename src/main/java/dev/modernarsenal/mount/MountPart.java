package dev.modernarsenal.mount;

import com.simibubi.create.content.contraptions.AssemblyException;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A kind of block a mount can carry. Other mods' blocks are registered by their integrations. */
public interface MountPart {

    /** A mount carries one weapon and one optics channel. */
    enum Slot { WEAPON, OPTICS }

    List<MountPart> KINDS = new ArrayList<>();

    static Optional<MountPart> of(@Nullable BlockEntity be) {
        return be == null ? Optional.empty() : KINDS.stream().filter(kind -> kind.is(be)).findFirst();
    }

    boolean is(BlockEntity be);

    default Slot slot(BlockEntity be) {
        return Slot.WEAPON;
    }

    /** All the blocks that make this one part, itself included: launchers grouped with the connector are one weapon. */
    default List<BlockPos> members(BlockEntity be) {
        return List.of(be.getBlockPos());
    }

    /** Where its barrel or lens points in the block space with the mount taken apart; null when it points nowhere. */
    @Nullable
    Vector3f axis(BlockEntity be);

    /** The mount's assembly button, before the part is first carried. */
    default void assemble(BlockEntity be) throws AssemblyException {}

    /** Every tick on both sides after the mount has turned. */
    void carry(BlockEntity be, Seat seat);

    /** Taken off the mount: back to rest. */
    default void release(BlockEntity be) {}
}
