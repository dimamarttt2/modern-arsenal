package dev.modernarsenal.compat.distanthorizons;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import dev.modernarsenal.optics.client.ThermalView;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * While the thermal view is on, the far terrain of DH, lit by DH itself, is dimmed and greyed to the cold of the near
 * world. API overrides only: the player's own DH settings come back as they were.
 */
final class DhThermal {

    /** Near the brightness the thermal lightmap gives a cold surface in daylight. */
    private static final float FAR_BRIGHTNESS = 0.18F;

    private static boolean applied;

    static void init() {
        NeoForge.EVENT_BUS.addListener(DhThermal::onTick);
    }

    private static void onTick(ClientTickEvent.Post event) {
        boolean on = ThermalView.active();
        if (on == applied || DhApi.Delayed.configs == null) return;
        applied = on;
        IDhApiGraphicsConfig graphics = DhApi.Delayed.configs.graphics();
        if (on) {
            graphics.brightnessMultiplier().setValue(FAR_BRIGHTNESS);
            graphics.saturationMultiplier().setValue(0F);
        } else {
            graphics.brightnessMultiplier().clearValue();
            graphics.saturationMultiplier().clearValue();
        }
    }

    private DhThermal() {}
}
