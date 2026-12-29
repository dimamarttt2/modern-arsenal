package dev.modernarsenal.synaxis.cable;

import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * The Luacuit cable. It only makes sense with something that names peripherals (CC), which turns it on and
 * supplies {@link PeripheralTypes} and the computers that may hold a cable as a Luacuit does.
 */
public final class Cables {

    /** The CC type of the peripheral on a face of a block, or null if there is none. */
    @FunctionalInterface
    public interface PeripheralTypes {
        String type(ServerLevel level, BlockPos pos, Direction face);
    }

    /** Whether a block is a computer that may be the script end of a cable. */
    @FunctionalInterface
    public interface Computers {
        boolean at(ServerLevel level, BlockPos pos);
    }

    public static final DeferredItem<CableItem> CABLE =
            MARegistries.ITEMS.registerItem("luacuit_cable", CableItem::new, new Item.Properties());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CableItem.End>> END =
            MARegistries.DATA_COMPONENTS.registerComponentType("luacuit_cable_end",
                    b -> b.persistent(CableItem.End.CODEC).networkSynchronized(CableItem.End.STREAM_CODEC));

    private static PeripheralTypes types = (level, pos, face) -> null;
    private static Computers computers = (level, pos) -> false;

    public static void init(IEventBus modBus, PeripheralTypes peripheralTypes, Computers computerTest) {
        types = peripheralTypes;
        computers = computerTest;
        LuacuitCables.enabled = true;
        TabSection.VEHICLE.items.add(CABLE);
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(CableSyncPacket.TYPE, CableSyncPacket.CODEC, CableSyncPacket::handle));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(Cables::onBreak);
        NeoForge.EVENT_BUS.addListener(Cables::onExplosion);
        if (FMLEnvironment.dist.isClient()) CableRenderer.init();
    }

    static String peripheralType(ServerLevel level, BlockPos pos, Direction face) {
        return types.type(level, pos, face);
    }

    static boolean computer(ServerLevel level, BlockPos pos) {
        return computers.at(level, pos);
    }

    private static void sync(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer server) CableSyncPacket.send(server);
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) drop(level, event.getPos());
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) event.getAffectedBlocks().forEach(pos -> drop(level, pos));
    }

    private static void drop(ServerLevel level, BlockPos pos) {
        LuacuitCables cables = LuacuitCables.get(level);
        if (cables.touches(pos)) cables.removeAt(level, pos);
    }

    /** The cable item is in a hand. */
    static boolean holding(net.minecraft.world.entity.player.Player player) {
        return player.getMainHandItem().is(CABLE.get()) || player.getOffhandItem().is(CABLE.get());
    }

    static boolean sameLevel(Level level, CableItem.End end) {
        return end != null && end.pos().dimension().equals(level.dimension());
    }

    private Cables() {}
}
