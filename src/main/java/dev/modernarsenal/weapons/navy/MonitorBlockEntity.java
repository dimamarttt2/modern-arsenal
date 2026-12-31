package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.block.LinkRemap;
import dev.modernarsenal.optics.net.LoaderPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** Shows players near it what a sonar, a radar or a warning receiver sees; without a link, the nearest one on its vehicle. */
public final class MonitorBlockEntity extends OffsetBlockEntity {

    private static final String STATION = "station";
    private static final int WATCH = 10;

    private BlockPos station;

    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(Navy.MONITOR_BE.get(), pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "Monitor";
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
    }

    public BlockPos station() {
        return station;
    }

    public void show(BlockPos station) {
        this.station = station;
        setChanged();
        if (level instanceof ServerLevel) sendData();
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        if ((level.getGameTime() + worldPosition.asLong()) % WATCH != 0) return;
        Station from = shown();
        if (from == null) return;
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (LoaderPacket.near(player, worldPosition)) from.monitored(player);
        }
    }

    /** Null when there is nothing to show, or its chunk is not loaded. Assembling a vehicle moves both blocks: the link is found anew. */
    Station shown() {
        if (station != null) {
            if (!level.isLoaded(station)) return null;
            if (level.getBlockEntity(station) instanceof Station there) return there;
        }
        Station nearest = Station.nearest((ServerLevel) level, worldPosition);
        if (nearest != null) show(nearest.getBlockPos());
        return nearest;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (station != null) tag.putLong(STATION, station.asLong());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        station = tag.contains(STATION) ? BlockPos.of(tag.getLong(STATION)) : null;
    }

    /** For a schematic: the station's position after placing. */
    public static void remapLinks(CompoundTag tag, LinkRemap map) {
        if (!tag.contains(STATION)) return;
        Long placed = map.map(tag.getLong(STATION));
        if (placed == null) tag.remove(STATION);
        else tag.putLong(STATION, placed);
    }
}
