package dev.modernarsenal.compat.computercraft;

import dan200.computercraft.shared.computer.blocks.AbstractComputerBlockEntity;
import dan200.computercraft.shared.computer.core.ServerComputer;
import dev.modernarsenal.optics.binoculars.Binoculars;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Binoculars linked to a computer queue their lases and numbers as events on it. */
final class BinocularsComputers implements Binoculars.Computers {

    @Override
    public boolean is(BlockEntity be) {
        return be instanceof AbstractComputerBlockEntity;
    }

    @Override
    public void queue(BlockEntity be, String event, Object... args) {
        ServerComputer computer = be instanceof AbstractComputerBlockEntity c ? c.getServerComputer() : null;
        if (computer != null) computer.queueEvent(event, args);
    }
}
