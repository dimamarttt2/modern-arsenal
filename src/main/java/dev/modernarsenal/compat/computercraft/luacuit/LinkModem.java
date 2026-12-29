package dev.modernarsenal.compat.computercraft.luacuit;

import dan200.computercraft.api.network.Packet;
import dan200.computercraft.api.network.PacketNetwork;
import dan200.computercraft.api.network.PacketReceiver;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.peripheral.modem.ModemPeripheral;
import dan200.computercraft.shared.peripheral.modem.ModemState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A cable between two script blocks (Luacuits or CC computers) is a wired modem at each end: a network of just the
 * two, so {@code rednet} and {@code modem.transmit} carry messages along the cable, at any distance and across bodies.
 */
final class LinkModem extends ModemPeripheral {

    private record Key(ResourceKey<Level> dimension, BlockPos a, BlockPos b) {
        static Key of(ServerLevel level, BlockPos x, BlockPos y) {
            return x.compareTo(y) <= 0 ? new Key(level.dimension(), x, y) : new Key(level.dimension(), y, x);
        }
    }

    private static final Map<Key, Network> NETWORKS = new ConcurrentHashMap<>();

    private final ServerLevel level;
    private final BlockPos self;
    private final Key key;

    LinkModem(ServerLevel level, BlockPos self, BlockPos other) {
        super(new ModemState());
        this.level = level;
        this.self = self.immutable();
        this.key = Key.of(level, this.self, other.immutable());
    }

    @Override
    protected PacketNetwork getNetwork() {
        return NETWORKS.computeIfAbsent(key, Network::new);
    }

    @Override
    public ServerLevel getLevel() {
        return level;
    }

    @Override
    public Vec3 getPosition() {
        return Vec3.atCenterOf(self);
    }

    @Override
    public double getRange() {
        return Double.MAX_VALUE;
    }

    @Override
    public boolean isInterdimensional() {
        return false;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof LinkModem link && link.self.equals(self) && link.key.equals(key);
    }

    /** The two ends of one cable. */
    private static final class Network implements PacketNetwork {

        private final Key key;
        private final Set<PacketReceiver> receivers = ConcurrentHashMap.newKeySet();

        Network(Key key) {
            this.key = key;
        }

        @Override
        public void addReceiver(PacketReceiver receiver) {
            receivers.add(receiver);
        }

        @Override
        public void removeReceiver(PacketReceiver receiver) {
            receivers.remove(receiver);
            if (receivers.isEmpty()) NETWORKS.remove(key, this);
        }

        @Override
        public boolean isWireless() {
            return false;
        }

        @Override
        public void transmitSameDimension(Packet packet, double range) {
            for (PacketReceiver r : receivers) if (r != packet.sender()) r.receiveSameDimension(packet, 0);
        }

        @Override
        public void transmitInterdimensional(Packet packet) {
            transmitSameDimension(packet, 0);
        }
    }
}
