package dev.modernarsenal.weapons;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** The trigger of a cannon that is not on one of our mounts, as redstone pulls it; the mods that have such cannons register it. */
@FunctionalInterface
public interface GunTrigger {

    List<GunTrigger> KNOWN = new ArrayList<>();

    /** Pulls it or lets it go, once for each. False for a block that is not its cannon. */
    boolean pull(ServerLevel level, BlockPos cannon, boolean on);

    static void pullAt(ServerLevel level, BlockPos cannon, boolean on) {
        for (GunTrigger trigger : KNOWN) if (trigger.pull(level, cannon, on)) return;
    }
}
