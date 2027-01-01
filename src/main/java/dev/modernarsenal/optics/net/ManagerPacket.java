package dev.modernarsenal.optics.net;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.optics.loader.Loaders;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The manager of a sight, server to client: its channels, their weapons and the rounds of each weapon, all in order.
 * {@code open}: opens the screen; without it only an open one is refreshed.
 */
public record ManagerPacket(BlockPos sight, boolean open, boolean monitor, List<Channel> channels) implements CustomPacketPayload {

    /** {@code device}: its name on the bus; {@code loaded}: its block is there. */
    public record Channel(BlockPos pos, String title, String device, boolean loaded, List<Weapon> weapons) {}

    /** {@code block}: the block's name key, empty when it is not loaded; {@code arms}: loading arms serve it. */
    public record Weapon(BlockPos pos, String name, String block, boolean arms, List<Round> rounds) {}

    public record Round(ItemStack stack, int count) {}

    public static final Type<ManagerPacket> TYPE = new Type<>(ModernArsenal.id("manager"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManagerPacket> CODEC =
            StreamCodec.ofMember(ManagerPacket::write, ManagerPacket::read);

    public static void send(ServerPlayer player, SightBlockEntity sight, boolean open) {
        ServerLevel level = (ServerLevel) sight.getLevel();
        List<Channel> channels = new ArrayList<>();
        for (SightBlockEntity.Station station : sight.stations()) {
            channels.add(station.settings(level).map(m -> new Channel(station.module(), m.title(), m.deviceName(), true, weapons(level, m)))
                    .orElse(new Channel(station.module(), "", "", false, List.of())));
        }
        PacketDistributor.sendToPlayer(player, new ManagerPacket(sight.getBlockPos(), open, sight instanceof MonitorBlockEntity, channels));
    }

    private static List<Weapon> weapons(ServerLevel level, OpticsModuleBlockEntity module) {
        List<Weapon> out = new ArrayList<>();
        List<BlockPos> weapons = module.weapons();
        for (int i = 0; i < weapons.size(); i++) {
            BlockPos pos = weapons.get(i);
            String block = level.hasChunkAt(pos) ? level.getBlockState(pos).getBlock().getDescriptionId() : "";
            List<Round> rounds = new ArrayList<>();
            for (Loaders.Rounds r : module.rounds(i)) rounds.add(new Round(r.round().copyWithCount(1), r.count()));
            out.add(new Weapon(pos, module.weaponName(i), block, !module.loaders(i).isEmpty(), rounds));
        }
        return out;
    }

    private static ManagerPacket read(RegistryFriendlyByteBuf buf) {
        return new ManagerPacket(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), buf.readList(b ->
                new Channel(b.readBlockPos(), b.readUtf(), b.readUtf(), b.readBoolean(), b.readList(w ->
                        new Weapon(w.readBlockPos(), w.readUtf(), w.readUtf(), w.readBoolean(), w.readList(r ->
                                new Round(ItemStack.STREAM_CODEC.decode(buf), r.readVarInt())))))));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(sight);
        buf.writeBoolean(open);
        buf.writeBoolean(monitor);
        buf.writeCollection(channels, (b, c) -> {
            b.writeBlockPos(c.pos);
            b.writeUtf(c.title);
            b.writeUtf(c.device);
            b.writeBoolean(c.loaded);
            b.writeCollection(c.weapons, (w, gun) -> {
                w.writeBlockPos(gun.pos);
                w.writeUtf(gun.name);
                w.writeUtf(gun.block);
                w.writeBoolean(gun.arms);
                w.writeCollection(gun.rounds, (r, round) -> {
                    ItemStack.STREAM_CODEC.encode(buf, round.stack);
                    r.writeVarInt(round.count);
                });
            });
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
