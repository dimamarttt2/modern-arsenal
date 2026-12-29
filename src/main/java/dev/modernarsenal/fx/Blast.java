package dev.modernarsenal.fx;

import dev.modernarsenal.fx.client.BlastClient;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Tells the clients around of blasts, farther than the game shows its own explosions. */
public final class Blast {

    private static final double RANGE = 256;

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(BlastPacket.TYPE, BlastPacket.CODEC, (p, ctx) -> BlastClient.accept(p)));
    }

    public static void jet(ServerLevel level, Vec3 charge, Vec3 end) {
        send(level, new BlastPacket(BlastPacket.Kind.JET, charge, end, 0, 0, 0, false));
    }

    public static void send(ServerLevel level, BlastPacket packet) {
        Vec3 at = packet.at();
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, RANGE, packet);
    }

    private Blast() {}
}
