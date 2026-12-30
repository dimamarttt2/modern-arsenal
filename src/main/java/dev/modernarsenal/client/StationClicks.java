package dev.modernarsenal.client;

import dev.modernarsenal.optics.client.SightSession;
import dev.modernarsenal.weapons.client.GunnerSession;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * At a sight or a machine gun the hands are on the controls: mouse buttons break, place, pick and use nothing.
 * The trigger and the chair bindings still work, they are read from the mouse directly.
 */
public final class StationClicks {

    /** Must come before every other listener of ours: those of one priority run in the order they are added. */
    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (InputEvent.InteractionKeyMappingTriggered event) -> {
            if (!SightSession.active() && !GunnerSession.active()) return;
            event.setCanceled(true);
            event.setSwingHand(false);
        });
    }

    private StationClicks() {}
}
