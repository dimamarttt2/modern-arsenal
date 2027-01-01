package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.net.LoaderPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A player has touched a monitor. */
public record MonitorAsk(BlockPos pos, Act act, int arg, int far) implements CustomPacketPayload {

    /**
     * {@code ZOOM} by so many steps, 0 fits it to the targets; {@code CHOOSE} the mark of this number; {@code STATION}
     * in its place on the list: a radar is switched, a sonar pings; {@code FRIEND} the chosen one;
     * {@code PINGING} makes the sonar in this place ping by itself or stop; {@code FIRE} pulls
     * the trigger of the guns for a moment; {@code WEAPON} chooses one, or takes it into the battery and out of it;
     * {@code BATTERY} and {@code ARM} switch those of the channel in this place, {@code INTERVAL} takes its next
     * pause between the guns of the battery; {@code ROUND} has its arms load one of the kind of this number, 0 calls them off;
     * {@code MAP} shows the land or not; {@code MARK} lays the guns on
     * the land at x {@code arg}, z {@code far}, {@code UNMARK} lets it go.
     */
    public enum Act { ZOOM, CHOOSE, STATION, FILTER, AUTO, FRIEND, PINGING, FIRE, WEAPON, BATTERY, ARM, INTERVAL, ROUND, MAP, MARK, UNMARK, DRIVE, WIPE }

    /** The argument of {@link Act#WEAPON} and {@link Act#ROUND}: the channel's place times this, and the weapon's or the round's. */
    public static final int WEAPONS = 64;

    public static final Type<MonitorAsk> TYPE = new Type<>(ModernArsenal.id("monitor_ask"));
    public static final StreamCodec<FriendlyByteBuf, MonitorAsk> CODEC = StreamCodec.ofMember(
            (ask, buf) -> buf.writeBlockPos(ask.pos).writeEnum(ask.act).writeInt(ask.arg).writeInt(ask.far),
            buf -> new MonitorAsk(buf.readBlockPos(), buf.readEnum(Act.class), buf.readInt(), buf.readInt()));

    static void handle(MonitorAsk ask, IPayloadContext context) {
        if (context.player().level().isLoaded(ask.pos) && context.player().level().getBlockEntity(ask.pos) instanceof MonitorBlockEntity monitor
                && monitor.main().seenBy(context.player())) monitor.main().act(ask.act, ask.arg, ask.far);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
