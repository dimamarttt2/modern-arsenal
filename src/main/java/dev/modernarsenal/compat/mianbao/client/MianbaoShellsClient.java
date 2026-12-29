package dev.modernarsenal.compat.mianbao.client;

import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import net.mcreator.myfirstmod.entity.LegacyProjectileArrow;

/** Mianbao's rounds are arrows: drawn far off by their own renderer, turned along their flight as arrows are. */
public final class MianbaoShellsClient {

    /** Mianbao's renderers turn a round along its motion. */
    public static void init() {
        FarShellsClient.register(e -> e instanceof LegacyProjectileArrow, (e, velocity) -> e.setDeltaMovement(velocity));
    }

    private MianbaoShellsClient() {}
}
