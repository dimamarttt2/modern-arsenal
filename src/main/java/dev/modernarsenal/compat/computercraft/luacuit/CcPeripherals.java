package dev.modernarsenal.compat.computercraft.luacuit;

import com.mojang.logging.LogUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dan200.computercraft.core.methods.PeripheralMethod;
import dan200.computercraft.impl.Peripherals;
import dan200.computercraft.shared.computer.blocks.AbstractComputerBlockEntity;
import dan200.computercraft.shared.computer.core.ServerContext;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.computercraft.GunPeripheral;
import dev.modernarsenal.compat.computercraft.computer.SynaxisPeripheral;
import dev.modernarsenal.synaxis.cable.CableItem;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import java.util.Map;

/**
 * CC's peripherals as a computer finds them, and their methods. Uses CC internals (checked against 1.120.0):
 * {@code impl.Peripherals} for generic peripherals and {@code ServerContext.peripheralMethods()} for calling,
 * the way CC's wired modem does it.
 */
public final class CcPeripherals {

    static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The peripheral on a face of a block: our own blocks keep theirs; otherwise the block's Synaxis face (it beats
     * another mod's peripheral, e.g. NeoPeripheral's cannon mount), with the gun's ballistics on it if it carries one, else its own, else a generic one (inventories, tanks).
     */
    public static IPeripheral at(ServerLevel level, BlockPos pos, Direction face) {
        IPeripheral own = level.getCapability(PeripheralCapability.get(), pos, face);
        boolean ours = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getNamespace().equals(ModernArsenal.MOD_ID);
        if (own != null && ours) return own;
        SynaxisPeripheral synaxis = SynaxisPeripheral.at(level, pos);
        if (synaxis != null || own == null) {
            IPeripheral gun = GunPeripheral.at(level, pos, synaxis);
            if (gun != null) return gun;
        }
        if (synaxis != null) return synaxis;
        return own != null ? own : Peripherals.getGenericPeripheral(level, pos, face, level.getBlockEntity(pos));
    }

    /** A block that holds cables: a Luacuit or a CC computer. */
    public static boolean host(ServerLevel level, BlockPos pos) {
        return CableItem.isLuacuit(level, pos) || level.getBlockEntity(pos) instanceof AbstractComputerBlockEntity;
    }

    /** What a cable gives the block holding it: the far block's peripheral, or a modem to it if it holds cables too. */
    public static IPeripheral end(ServerLevel level, BlockPos holder, LuacuitCables.Cable cable) {
        return host(level, cable.pos()) ? new LinkModem(level, holder, cable.pos()) : at(level, cable.pos(), cable.face());
    }

    public static String type(ServerLevel level, BlockPos pos, Direction face) {
        IPeripheral p = at(level, pos, face);
        return p == null ? null : p.getType();
    }

    public static Map<String, PeripheralMethod> methods(ServerLevel level, IPeripheral peripheral) {
        return ServerContext.get(level.getServer()).peripheralMethods().getSelfMethods(peripheral);
    }

    private CcPeripherals() {}
}
