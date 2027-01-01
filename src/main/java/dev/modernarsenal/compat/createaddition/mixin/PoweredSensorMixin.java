package dev.modernarsenal.compat.createaddition.mixin;

import com.mrh0.createaddition.blocks.connector.ConnectorType;
import com.mrh0.createaddition.config.CommonConfig;
import com.mrh0.createaddition.energy.IWireNode;
import com.mrh0.createaddition.energy.LocalNode;
import com.mrh0.createaddition.energy.WireType;
import com.mrh0.createaddition.energy.network.EnergyNetwork;
import dev.modernarsenal.weapons.navy.PoweredSensor;
import dev.modernarsenal.weapons.navy.Sensor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * A wire of Crafts & Additions goes straight to a radar or a sonar: the same node a small connector is
 * ({@code AbstractConnectorBlockEntity} 1.7.0), which feeds the sensor's own store.
 */
@Mixin(value = PoweredSensor.class, remap = false)
public abstract class PoweredSensorMixin extends Sensor implements IWireNode {

    @Unique
    private static final int MODERNARSENAL$WIRES = 4;

    @Unique
    private final LocalNode[] modernarsenal$nodes = new LocalNode[MODERNARSENAL$WIRES];
    @Unique
    private final IWireNode[] modernarsenal$others = new IWireNode[MODERNARSENAL$WIRES];
    @Unique
    private final Set<LocalNode> modernarsenal$cut = new HashSet<>();
    @Unique
    private EnergyNetwork modernarsenal$network;

    private PoweredSensorMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Shadow
    public abstract IEnergyStorage energy();

    @Inject(method = "consume", at = @At("HEAD"))
    private void modernarsenal$pull(boolean working, CallbackInfo ci) {
        if (!modernarsenal$cut.isEmpty()) handleWireCache(level, modernarsenal$cut);
        if (!hasAnyConnection()) return;
        awakeNetwork(level);
        int room = energy().receiveEnergy(CommonConfig.SMALL_CONNECTOR_MAX_OUTPUT.get(), true);
        energy().receiveEnergy(modernarsenal$network.pull(modernarsenal$network.demand(room)), false);
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void modernarsenal$write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        ListTag nodes = new ListTag();
        for (LocalNode node : modernarsenal$nodes) {
            if (node == null) continue;
            CompoundTag wire = new CompoundTag();
            node.write(wire);
            nodes.add(wire);
        }
        tag.put(LocalNode.NODES, nodes);
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void modernarsenal$read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        Arrays.fill(modernarsenal$nodes, null);
        for (Tag wire : tag.getList(LocalNode.NODES, Tag.TAG_COMPOUND)) {
            LocalNode node = new LocalNode(this, (CompoundTag) wire);
            if (node.getIndex() >= 0 && node.getIndex() < MODERNARSENAL$WIRES) modernarsenal$nodes[node.getIndex()] = node;
        }
        modernarsenal$changed();
    }

    /** The other ends let go and drop the wires. */
    @Override
    public void remove() {
        if (level != null && !level.isClientSide) {
            for (int i = 0; i < MODERNARSENAL$WIRES; i++) {
                LocalNode node = modernarsenal$nodes[i];
                IWireNode other = node == null ? null : getWireNode(i);
                if (other != null) other.removeNode(node.getOtherIndex(), !node.isInvalid());
            }
            modernarsenal$changed();
        }
        super.remove();
    }

    @Unique
    private void modernarsenal$changed() {
        invalidateNodeCache();
        if (modernarsenal$network != null) modernarsenal$network.invalidate();
    }

    @Override
    public IWireNode getWireNode(int index) {
        return IWireNode.getWireNodeFrom(index, this, modernarsenal$nodes, modernarsenal$others, level);
    }

    @Override
    public LocalNode getLocalNode(int index) {
        return modernarsenal$nodes[index];
    }

    @Override
    public void setNode(int index, int other, BlockPos pos, WireType type) {
        modernarsenal$nodes[index] = new LocalNode(this, index, other, type, pos);
        modernarsenal$changed();
        notifyUpdate();
    }

    @Override
    public void removeNode(int index, boolean dropWire) {
        LocalNode old = modernarsenal$nodes[index];
        modernarsenal$nodes[index] = null;
        modernarsenal$changed();
        notifyUpdate();
        if (dropWire && old != null) modernarsenal$cut.add(old);
    }

    @Override
    public int getNodeCount() {
        return MODERNARSENAL$WIRES;
    }

    @Override
    public Vec3 getNodeOffset(int index) {
        return offset();
    }

    @Override
    public BlockPos getPos() {
        return worldPosition;
    }

    @Override
    public void invalidateNodeCache() {
        Arrays.fill(modernarsenal$others, null);
    }

    @Override
    public void setNetwork(int index, EnergyNetwork network) {
        modernarsenal$network = network;
    }

    @Override
    public EnergyNetwork getNetwork(int index) {
        return modernarsenal$network;
    }

    @Override
    public ConnectorType getConnectorType() {
        return ConnectorType.Small;
    }

    @Override
    public int getMaxWireLength() {
        return CommonConfig.SMALL_CONNECTOR_MAX_LENGTH.get();
    }
}
