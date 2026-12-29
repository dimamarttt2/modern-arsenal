package dev.modernarsenal.compat.computercraft.luacuit;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One {@link PeripheralHost} per running Luacuit, made on its first step and dropped once it stops stepping. */
final class PeripheralHosts {

    private record Key(ResourceKey<Level> dimension, BlockPos pos) {}

    private static final Map<Key, PeripheralHost> HOSTS = new ConcurrentHashMap<>();

    static PeripheralHost.Snapshot capture(ResourceKey<Level> dimension, BlockPos pos) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.getLevel(dimension);
        if (level == null) return PeripheralHost.Snapshot.EMPTY;
        return HOSTS.computeIfAbsent(new Key(dimension, pos.immutable()), k -> new PeripheralHost(level, k.pos())).capture();
    }

    static void submit(ResourceKey<Level> dimension, BlockPos pos, PeripheralHost.Request request) {
        PeripheralHost host = HOSTS.get(new Key(dimension, pos));
        if (host != null) host.submit(request);
    }

    static void tick(ServerTickEvent.Post event) {
        HOSTS.values().removeIf(host -> {
            if (!host.idle()) {
                host.tick();
                return false;
            }
            host.close();
            return true;
        });
    }

    static void stop(ServerStoppingEvent event) {
        HOSTS.values().forEach(PeripheralHost::close);
        HOSTS.clear();
    }

    private PeripheralHosts() {}
}
