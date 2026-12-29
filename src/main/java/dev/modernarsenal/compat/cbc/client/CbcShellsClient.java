package dev.modernarsenal.compat.cbc.client;

import dev.modernarsenal.optics.ballistics.client.FarShellsClient;
import dev.modernarsenal.optics.client.BodyHeat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** CBC shells on the client: drawn far off by their own renderer, turned by their orientation; a shot heats the muzzle. */
public final class CbcShellsClient {

    private static final float MUZZLE_HEAT_RADIUS = 2.5F;

    public static void init() {
        FarShellsClient.register(e -> e instanceof AbstractCannonProjectile,
                (e, velocity) -> ((AbstractCannonProjectile) e).setOrientation(velocity.normalize()));
        NeoForge.EVENT_BUS.addListener(CbcShellsClient::onJoin);
    }

    /** A big shell leaving the muzzle heats the barrel end for the thermal imager. */
    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel level && event.getEntity() instanceof AbstractBigCannonProjectile shell) {
            BodyHeat.pulse(level, shell.position(), 1F, MUZZLE_HEAT_RADIUS);
        }
    }

    private CbcShellsClient() {}
}
