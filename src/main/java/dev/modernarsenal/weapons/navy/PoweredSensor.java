package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.MAConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** A sensor that runs on FE: any generator, wire or cable fills its store from any side. */
public abstract class PoweredSensor extends Sensor {

    /** Ticks of work it gathers before it comes on again, so that a weak generator does not make it flicker. */
    private static final int RESTART = 20;

    final class Store extends EnergyStorage {

        private Store() {
            super(10_000, 10_000, 0);
        }

        @Override
        public int receiveEnergy(int most, boolean simulate) {
            int received = super.receiveEnergy(most, simulate);
            if (received > 0 && !simulate) level.blockEntityChanged(worldPosition);
            return received;
        }

        private void take(int fe) {
            energy -= fe;
            level.blockEntityChanged(worldPosition);
        }

        private void fill(int fe) {
            energy = Math.clamp(fe, 0, capacity);
        }
    }

    private final Store store = new Store();
    private boolean powered;

    protected PoweredSensor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IEnergyStorage energy() {
        return store;
    }

    /** FE it takes a tick while it works. */
    protected abstract int upkeep();

    private static int cost(int fe) {
        return (int) Math.ceil(fe * MAConfig.POWER_CONSUMPTION.get());
    }

    public boolean powered() {
        return powered || !MAConfig.POWER_ENABLED.get();
    }

    /** How full the store is, 0..1. */
    float charge() {
        return MAConfig.POWER_ENABLED.get() ? (float) store.getEnergyStored() / store.getMaxEnergyStored() : 1;
    }

    /** Fills the store, for Ponder. */
    public void charge(boolean full) {
        store.fill(full ? store.getMaxEnergyStored() : 0);
        powered = full;
    }

    /** Every server tick: pays for it when {@code working}, and notices when the energy is gone or back. */
    protected void consume(boolean working) {
        if (!MAConfig.POWER_ENABLED.get()) return;
        int cost = cost(upkeep());
        boolean enough = store.getEnergyStored() >= (powered ? cost : RESTART * cost);
        if (enough && working) store.take(cost);
        if (enough == powered) return;
        powered = enough;
        sendData();
    }

    /** Whether the store holds this much at once and something to go on with. */
    protected boolean affords(int fe) {
        return !MAConfig.POWER_ENABLED.get() || store.getEnergyStored() >= cost(fe) + RESTART * cost(upkeep());
    }

    protected void pay(int fe) {
        if (MAConfig.POWER_ENABLED.get()) store.take(cost(fe));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("energy", store.getEnergyStored());
        tag.putBoolean("powered", powered);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        store.fill(tag.getInt("energy"));
        powered = tag.getBoolean("powered");
    }
}
