package dev.modernarsenal.synaxis.cable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;

/** The client's copy of the cables of the level it is in. */
public final class CableView {

    private static volatile ResourceKey<Level> dimension;
    private static volatile List<LuacuitCables.Cable> cables = List.of();

    static void set(ResourceKey<Level> dimension, List<LuacuitCables.Cable> cables) {
        CableView.dimension = dimension;
        CableView.cables = List.copyOf(cables);
    }

    public static List<LuacuitCables.Cable> of(Level level) {
        return level.dimension().equals(dimension) ? cables : List.of();
    }

    private CableView() {}
}
