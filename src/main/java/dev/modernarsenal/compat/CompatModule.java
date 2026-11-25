package dev.modernarsenal.compat;

import net.neoforged.bus.api.IEventBus;

/**
 * Entry point of one integration. Loaded by name only when its mod is present,
 * so nothing outside its package may touch the target mod's classes.
 */
public interface CompatModule {

    void init(IEventBus modBus);
}
