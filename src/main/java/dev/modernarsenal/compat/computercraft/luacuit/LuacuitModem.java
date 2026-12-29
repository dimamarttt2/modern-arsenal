package dev.modernarsenal.compat.computercraft.luacuit;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.peripheral.modem.ModemState;
import dan200.computercraft.shared.peripheral.modem.wireless.WirelessModemPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The wireless modem built into every Luacuit, attached as {@code modem}: CC's own wireless modem (range, channels,
 * {@code modem_message}), so {@code rednet} reaches computers and other Luacuits. Sable moves the position of modems
 * on bodies into the world, as for CC's modem blocks.
 */
final class LuacuitModem extends WirelessModemPeripheral {

    static final String NAME = "modem";

    private final ServerLevel level;
    private final Vec3 position;

    LuacuitModem(ServerLevel level, BlockPos pos) {
        super(new ModemState(), false);
        this.level = level;
        this.position = Vec3.atCenterOf(pos);
    }

    @Override
    public ServerLevel getLevel() {
        return level;
    }

    @Override
    public Vec3 getPosition() {
        return position;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other == this;
    }
}
