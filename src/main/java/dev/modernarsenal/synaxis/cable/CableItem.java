package dev.modernarsenal.synaxis.cable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.verr1.synaxis.content.blocks.cimulink.CimulinkEndpointBlockEntity;
import com.verr1.synaxis.foundation.cimulink.game.lua.LuacuitComponent;
import dev.modernarsenal.optics.block.SightBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Optional;

/**
 * Like a Drive By Wire wire: right-click a Luacuit or a CC computer and then the face of a block with a CC peripheral
 * (or the other way round), and the script sees that peripheral. Between two of them (Luacuit or computer) the
 * cable is a wired link: each end sees a modem, so they talk over rednet. The blocks may be on different Sable
 * bodies. A cable to a sight also lays one to each of its links that is a peripheral. Shift + right-click takes every
 * cable off the block.
 */
public class CableItem extends Item {

    /** The first end, until the second is clicked. */
    public record End(GlobalPos pos, Direction face) {
        public static final Codec<End> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(End::pos),
                Direction.CODEC.fieldOf("face").forGetter(End::face)).apply(i, End::new));
        public static final StreamCodec<ByteBuf, End> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, End::pos, Direction.STREAM_CODEC, End::face, End::new);
    }

    public CableItem(Properties properties) {
        super(properties);
    }

    public static boolean isLuacuit(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CimulinkEndpointBlockEntity endpoint && endpoint.kind() != null
                && LuacuitComponent.ID.equals(endpoint.kind().componentType());
    }

    /** The type a link between two script blocks is named after: each end sees it as a modem. */
    private static final String LINK = "modem";

    /** A block that holds cables: a Luacuit or a CC computer. */
    private static boolean host(ServerLevel level, BlockPos pos) {
        return isLuacuit(level, pos) || Cables.computer(level, pos);
    }

    /** Before the block's own use, so a computer takes the cable instead of opening its terminal. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        Direction face = context.getClickedFace();
        LuacuitCables cables = LuacuitCables.get(level);

        if (player != null && player.isShiftKeyDown()) {
            stack.remove(Cables.END.get());
            say(player, "removed", ChatFormatting.GRAY, cables.removeAt(level, pos));
            return InteractionResult.SUCCESS;
        }

        End first = stack.get(Cables.END.get());
        if (first == null || !first.pos().dimension().equals(level.dimension()) || first.pos().pos().equals(pos)) {
            if (!host(level, pos) && Cables.peripheralType(level, pos, face) == null) {
                stack.remove(Cables.END.get());
                say(player, "nothing", ChatFormatting.RED);
                return InteractionResult.FAIL;
            }
            stack.set(Cables.END.get(), new End(GlobalPos.of(level.dimension(), pos.immutable()), face));
            say(player, "first", ChatFormatting.YELLOW);
            return InteractionResult.SUCCESS;
        }

        stack.remove(Cables.END.get());
        BlockPos a = first.pos().pos();
        boolean aHost = host(level, a);
        boolean bHost = host(level, pos);
        if (!aHost && !bHost) {
            say(player, "no_luacuit", ChatFormatting.RED);
            return InteractionResult.FAIL;
        }
        if (aHost && bHost) {
            // Two script blocks: a link both ends see as a modem
            cables.add(level, a, pos, face, LINK).ifPresentOrElse(c -> {
                String back = cables.add(level, pos, a, first.face(), LINK).map(LuacuitCables.Cable::name).orElse("?");
                say(player, "connected", ChatFormatting.GREEN, c.name() + " / " + back);
            }, () -> say(player, "exists", ChatFormatting.RED));
            return InteractionResult.SUCCESS;
        }
        BlockPos luacuit = aHost ? a : pos;
        BlockPos end = aHost ? pos : a;
        Direction endFace = aHost ? face : first.face();
        String type = Cables.peripheralType(level, end, endFace);
        if (type == null) {
            say(player, "nothing", ChatFormatting.RED);
            return InteractionResult.FAIL;
        }
        Optional<LuacuitCables.Cable> added = cables.add(level, luacuit, end, endFace, type);
        int links = sightLinks(level, cables, luacuit, end);
        if (added.isEmpty() && links == 0) say(player, "exists", ChatFormatting.RED);
        else say(player, "connected", ChatFormatting.GREEN,
                added.map(LuacuitCables.Cable::name).orElse(type) + (links > 0 ? " + " + links : ""));
        return InteractionResult.SUCCESS;
    }

    /** A sight brings its links along: every linked block that is a peripheral gets its own cable; the number added. */
    private static int sightLinks(ServerLevel level, LuacuitCables cables, BlockPos luacuit, BlockPos sight) {
        if (!(level.getBlockEntity(sight) instanceof SightBlockEntity be)) return 0;
        int added = 0;
        for (SightBlockEntity.Link link : be.links()) {
            BlockPos pos = link.pos();
            if (cables.of(luacuit).stream().anyMatch(c -> c.pos().equals(pos))) continue;
            for (Direction face : Direction.values()) {
                String type = Cables.peripheralType(level, pos, face);
                if (type == null) continue;
                if (cables.add(level, luacuit, pos, face, type).isPresent()) added++;
                break;
            }
        }
        return added;
    }

    private static void say(Player player, String key, ChatFormatting style, Object... args) {
        if (player != null) player.displayClientMessage(
                Component.translatable("item.modernarsenal.luacuit_cable." + key, args).withStyle(style), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.modernarsenal.luacuit_cable.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
