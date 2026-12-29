package dev.modernarsenal.compat.offroad;

import com.verr1.synaxis.foundation.controllerwire.ControllerWireRedstoneCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Redstone on top of a mount, 0..15, with the wires that Synaxis and other mods let stand in for it. */
public final class BrakeSignal {

    @FunctionalInterface
    public interface Source {
        int get(Level level, BlockPos pos, Direction side);
    }

    private static final List<Source> SOURCES =
            new ArrayList<>(List.of(ControllerWireRedstoneCompat::getSignalIncludingControllerWire));

    public static void add(Source source) {
        SOURCES.add(source);
    }

    static int at(Level level, BlockPos mount) {
        int signal = 0;
        for (Source s : SOURCES) signal = Math.max(signal, s.get(level, mount.above(), Direction.UP));
        return signal;
    }

    private BrakeSignal() {}
}
