package dev.modernarsenal.weapons.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;

import java.util.Optional;

/** A block entity that carries a machine gun: a machine gun block, a weapon station. */
public interface GunHost {

    Gun gun();

    /** The gun of the block at the position, if it carries one. */
    static Optional<Gun> at(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof GunHost host ? Optional.of(host.gun()) : Optional.empty();
    }
}
