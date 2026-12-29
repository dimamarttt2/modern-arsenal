package dev.modernarsenal.weapons.net;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.MagazineItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A belt box put into (from the hand) or taken out of a machine gun carried by a contraption, which Create's own
 * right-click would not reach.
 */
public record BeltPacket(int entity, BlockPos gun, InteractionHand hand, Action action) implements CustomPacketPayload {

    public enum Action { PUT, TAKE }

    public static final Type<BeltPacket> TYPE = new Type<>(ModernArsenal.id("belt"));
    public static final StreamCodec<FriendlyByteBuf, BeltPacket> CODEC =
            StreamCodec.ofMember(BeltPacket::write, BeltPacket::new);

    private BeltPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readBlockPos(), buf.readEnum(InteractionHand.class), buf.readEnum(Action.class));
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entity);
        buf.writeBlockPos(gun);
        buf.writeEnum(hand);
        buf.writeEnum(action);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BeltPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (!(player.level() instanceof ServerLevel level)
                || !(level.getEntity(packet.entity) instanceof AbstractContraptionEntity carrier)) return;
        Vec3 at = ContraptionParts.toWorld(carrier, Vec3.atCenterOf(packet.gun), 1F);
        if (player.getEyePosition().distanceToSqr(at) > ContraptionParts.REACH * ContraptionParts.REACH) return;
        CoaxFire.edit(level, carrier, packet.gun, gun -> {
            switch (packet.action) {
                case TAKE -> {
                    give(player, gun.takeMagazine());
                    return;
                }
                default -> {}
            }
            ItemStack stack = player.getItemInHand(packet.hand);
            if (!(stack.getItem() instanceof MagazineItem)) return;
            ItemStack box = stack.copyWithCount(1);
            ItemStack back = gun.swapMagazine(box);
            if (back == box) {
                player.displayClientMessage(Component.translatable("weapons.modernarsenal.magazine.wrong"), true);
                return;
            }
            stack.shrink(1);
            give(player, back);
        });
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }
}
