package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** A part that finds others, with a display players open and a port on the bus; azimuths are from its bow mark. */
public abstract class Station extends OffsetBlockEntity {

    /** Ticks between two pictures for the display, and after which a silent watcher is forgotten. */
    protected static final int PICTURE = 5;
    private static final int WATCHED = 40;
    private static final double REACH = 64;

    private final PortRegistration port = new PortRegistration();
    private static final Set<Station> ALL = Collections.newSetFromMap(new WeakHashMap<>());

    private final Map<ServerPlayer, Long> watching = new WeakHashMap<>();

    protected Station(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    protected abstract CustomPacketPayload view(boolean open);

    protected abstract BlockPlantPort<?> port(PortRegistration registration);

    /** Listens and looks, every server tick. */
    protected abstract void work(ServerLevel level);

    /** Taken away or unloaded. */
    protected void gone() {}

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
    }

    @Override
    public boolean canPlayerUse(Player player) {
        return super.canPlayerUse(player) || LoaderPacket.near(player, worldPosition);
    }

    protected SubLevel body() {
        return Sable.HELPER.getContaining(level, worldPosition);
    }

    protected UUID own() {
        SubLevel body = body();
        return body == null ? null : body.getUniqueId();
    }

    Vec3 inWorld() {
        SubLevel body = body();
        return body == null ? centerLocal() : body.logicalPose().transformPosition(centerLocal());
    }

    /** Where the bow mark looks, degrees clockwise from north. */
    double heading() {
        Vector3f bow = turn().transform(facing().step());
        SubLevel body = body();
        if (body != null) new Quaternionf(body.logicalPose().orientation()).transform(bow);
        return bearing(new Vec3(bow));
    }

    static double bearing(Vec3 way) {
        return Math.toDegrees(Math.atan2(way.x, -way.z));
    }

    /** Of a direction in the world, + to the right, -180..180. */
    double fromBow(Vec3 way) {
        return Math.IEEEremainder(bearing(way) - heading(), 360);
    }

    double azimuth(Vec3 point) {
        return fromBow(point.subtract(inWorld()));
    }

    protected void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }

    void show(ServerPlayer player) {
        watched(player);
        PacketDistributor.sendToPlayer(player, view(true));
    }

    /** Every one of a monitor's vehicle or, on land, within {@link #REACH}: radars first, then the nearest. */
    static List<Station> around(ServerLevel level, BlockPos monitor) {
        SubLevel body = Sable.HELPER.getContaining(level, monitor);
        Vec3 from = Vec3.atCenterOf(monitor);
        return ALL.stream().filter(s -> s.level == level && !s.isRemoved() && (body == null ? s.body() == null && s.inWorld().distanceTo(from) < REACH
                : Hulls.joined(body, s.own()))).sorted(Comparator.<Station, MonitorView.Station>comparing(Station::sort)
                .thenComparing(s -> s.worldPosition)).toList();
    }

    protected abstract MonitorView.Station sort();

    /** For a monitor: what it sees now. */
    abstract void report(Consumer<MonitorBlockEntity.Contact> out, long now);

    protected boolean sees() {
        return true;
    }

    MonitorView.Source source(double heading) {
        return new MonitorView.Source(sort(), sees(), (float) Math.IEEEremainder(heading() - heading, 360), 0);
    }

    boolean near(ServerPlayer player) {
        return LoaderPacket.near(player, worldPosition);
    }

    void watched(ServerPlayer player) {
        watching.put(player, level.getGameTime());
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        ALL.add(this);
        long now = level.getGameTime();
        work((ServerLevel) level);
        if ((now + worldPosition.asLong()) % PICTURE == 0) {
            watching.values().removeIf(tick -> now - tick > WATCHED);
            if (!watching.isEmpty()) {
                CustomPacketPayload view = view(false);
                watching.keySet().forEach(p -> PacketDistributor.sendToPlayer(p, view));
            }
        }
        port.tick((ServerLevel) level, port(port));
    }

    @Override
    public void remove() {
        gone();
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        gone();
        port.remove(level);
        super.invalidate();
    }
}
