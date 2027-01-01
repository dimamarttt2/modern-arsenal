package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.function.Consumer;

/** A part that finds others for the monitors linked to it, with a port on the bus; azimuths are from its bow mark. */
public abstract class Sensor extends OffsetBlockEntity {

    /** Where a target is now and how it moves, blocks a second; {@code tracked} when that is known well enough for a shell. */
    record Fix(Vec3 at, Vec3 velocity, boolean tracked) {}

    private final PortRegistration port = new PortRegistration();

    protected Sensor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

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

    /** Sneaking opens its name for the bus; the picture is on a monitor, and an item in the hand does its own work. */
    static InteractionResult use(Level level, BlockPos pos, Player player) {
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer server) SettingsPacket.open(server, pos);
        } else if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        } else if (level.isClientSide) {
            player.displayClientMessage(Component.translatable("message.modernarsenal.station.monitor"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    protected abstract MonitorView.Station sort();

    /** For a monitor: what it sees now. */
    abstract void report(Consumer<MonitorBlockEntity.Contact> out, long now);

    /** Where a target is at this very tick, null when it is not known. */
    Fix held(UUID target) {
        return null;
    }

    protected boolean sees() {
        return true;
    }

    /** What keeps it from working, null for nothing. */
    protected MonitorView.Fault fault() {
        return null;
    }

    MonitorView.Source source(double heading) {
        return new MonitorView.Source(sort(), sees(), (float) Math.IEEEremainder(heading() - heading, 360), 0, false, fault());
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        work((ServerLevel) level);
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
