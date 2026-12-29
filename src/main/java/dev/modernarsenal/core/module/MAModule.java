package dev.modernarsenal.core.module;

import net.neoforged.bus.api.IEventBus;

public interface MAModule {

    String id();

    void init(IEventBus modBus);

    default void initClient(IEventBus modBus) {}
}
