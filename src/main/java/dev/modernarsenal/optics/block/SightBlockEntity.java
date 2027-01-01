package dev.modernarsenal.optics.block;

import dev.modernarsenal.optics.net.LoaderPacket;
import net.minecraft.world.entity.player.Player;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import com.verr1.synaxis.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.solid.Solid;
import dev.modernarsenal.MAConfig;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.ResistorDrive;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.optics.TurretDrive;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.loader.Loaders;
import dev.modernarsenal.optics.bus.GazeInputPort;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.net.GazePacket;
import dev.modernarsenal.weapons.block.GunHost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The sight: the operator's place. It holds up to {@link #MAX_STATIONS} stations, one per linked optics module, each
 * with the bearings it drives; every setting lives in the module itself. Its own settings are its device name and the order of the stations. On the
 * Synaxis bus it shows the controls of whichever module is looked through, plus debug outputs.
 */
public class SightBlockEntity extends OffsetBlockEntity {

    public static final int MAX_STATIONS = 20;

    public record Link(LinkType type, BlockPos pos) {}

    public enum LinkState { VALID, MISSING, UNLOADED }

    /**
     * What the operator looks through and where, with the controls held at that moment: the axes yaw, pitch, roll,
     * thrust (-1..1) and the buttons b0..b31 as bits, from the module's own bindings.
     */
    public record Gaze(BlockPos module, Vector3f direction, float[] axes, long buttons) {}

    /**
     * One bearing's share of a station's aim: the joint turn that lays the barrel about its axis, radians (NaN near
     * the axis or without a bearing), whether the joint's polarity is learned yet, and the joint angle now.
     */
    public record Axis(double turn, boolean known, double angle) {
        public static final Axis NONE = new Axis(Double.NaN, false, Double.NaN);
    }

    /**
     * What a station aims at this tick, whether or not it turns its bearings: the crosshair point, the world direction
     * the barrel has to take for the shell to land there, where the barrel points now, and each bearing's turn.
     * {@code looked} is the station looked through; the others of its gaze group aim with it.
     */
    public record Aim(boolean looked, Vec3 point, Vector3f target, Vector3f barrel, Axis turret, Axis gun) {
        public static final Aim IDLE = new Aim(false, null, null, null, Axis.NONE, Axis.NONE);

        public boolean aiming() {
            return target != null;
        }
    }

    /** A linked module and what it drives: any number of bearings, cannons and machine guns. */
    public final class Station {
        private final BlockPos module;
        private final Map<LinkType, List<BlockPos>> parts = new EnumMap<>(LinkType.class);
        /** Drive state of every bearing the station has taken, by bearing. */
        private final Map<BlockPos, TurretDrive.State> drives = new HashMap<>();
        /** Drive state of every linked resistor, not saved: it is learned again in a few ticks. */
        private final Map<BlockPos, ResistorDrive.State> resistors = new HashMap<>();
        private Aim aim = Aim.IDLE;
        /** The weapons in the order set by hand; empty until then. */
        private List<BlockPos> order = List.of();

        private Station(BlockPos module) {
            this.module = module.immutable();
        }

        public BlockPos module() {
            return module;
        }

        /** The first part of this type: the one that counts where only one can (the cannon the ballistics use). */
        public Optional<BlockPos> part(LinkType type) {
            return parts(type).stream().findFirst();
        }

        public List<BlockPos> parts(LinkType type) {
            List<BlockPos> own = parts.getOrDefault(type, List.of());
            List<BlockPos> carried = carried(level, module, type);
            if (carried.isEmpty() || own.containsAll(carried)
                    || type == LinkType.CANNON && parts.getOrDefault(LinkType.MACHINE_GUN, List.of()).containsAll(carried)) return List.copyOf(own);
            List<BlockPos> all = new ArrayList<>(carried);
            for (BlockPos pos : own) if (!carried.contains(pos)) all.add(pos);
            return List.copyOf(all);
        }

        /** Cannons and machine guns in the order set; new links go last. */
        List<BlockPos> weapons() {
            List<BlockPos> all = new ArrayList<>(parts(LinkType.CANNON));
            all.addAll(parts(LinkType.MACHINE_GUN));
            all.sort(Comparator.comparingInt(pos -> order.contains(pos) ? order.indexOf(pos) : Integer.MAX_VALUE));
            return all;
        }

        void order(List<BlockPos> weapons) {
            order = List.copyOf(weapons);
            changed();
        }

        /** The module's block entity, where the station's settings are. */
        public Optional<OpticsModuleBlockEntity> settings(Level level) {
            return level != null && level.hasChunkAt(module) && level.getBlockEntity(module) instanceof OpticsModuleBlockEntity m
                    ? Optional.of(m) : Optional.empty();
        }

        public Aim aim() {
            return aim;
        }

        public void aim(Aim aim) {
            this.aim = aim;
        }

        /** Drive state of a linked bearing. */
        public TurretDrive.State drive(BlockPos bearing) {
            return drives.computeIfAbsent(bearing.immutable(), p -> new TurretDrive.State(SightBlockEntity.this::setChanged));
        }

        public ResistorDrive.State resistor(BlockPos pos) {
            return resistors.computeIfAbsent(pos.immutable(), p -> new ResistorDrive.State());
        }

        /** Gives back the bearings and resistors the station held and no longer has linked. */
        public void dropUnlinked(ServerLevel level) {
            List<BlockPos> linked = new ArrayList<>(parts(LinkType.TURRET_BEARING));
            linked.addAll(parts(LinkType.GUN_BEARING));
            drives.entrySet().removeIf(e -> {
                if (linked.contains(e.getKey())) return false;
                TurretDrive.releaseAt(level, e.getValue());
                return true;
            });
            List<BlockPos> wired = new ArrayList<>(parts(LinkType.RESISTOR_X));
            wired.addAll(parts(LinkType.RESISTOR_Y));
            resistors.entrySet().removeIf(e -> {
                if (wired.contains(e.getKey())) return false;
                ResistorDrive.releaseAt(level, e.getKey(), e.getValue());
                return true;
            });
        }
    }

    /** What a channel on a mount has linked by standing there: the mount as its bearings, and the weapon beside it. */
    static List<BlockPos> carried(Level level, BlockPos module, LinkType type) {
        if (level == null || type != LinkType.TURRET_BEARING && type != LinkType.GUN_BEARING && type != LinkType.CANNON) return List.of();
        return Mount.carrying(level, module).map(mount -> switch (type) {
            case TURRET_BEARING -> mount.full ? mount.pos() : null;
            case GUN_BEARING -> mount.pos();
            default -> module.equals(mount.weapon()) ? null : mount.weapon();
        }).map(List::of).orElse(List.of());
    }

    public enum Toggle { LINKED, UNLINKED, FULL }

    private static final int CHECK_INTERVAL = 10;
    private static final int GAZE_TIMEOUT = 20;

    private static final ComponentTypeId PORT_TYPE = ComponentTypeId.of("modernarsenal:plant/sight");

    /**
     * What a monitor has a channel do while nobody aims with its sight: follow the target
     * {@code at} a point of the world with this {@code velocity} (blocks a second), and fire on it. {@code tracked}: the
     * motion is known well enough for a shell.
     */
    public record Order(Vec3 at, Vec3 velocity, boolean tracked, boolean fire) {

        Order withoutFire() {
            return new Order(at, velocity, tracked, false);
        }
    }

    private final List<Station> stations = new ArrayList<>();
    private final PortRegistration port = new PortRegistration();
    private record Given(BlockPos by, Order order, long tick) {}

    private final Map<BlockPos, Given> orders = new HashMap<>();

    // not saved: the gaze only lives while a player looks through the sight
    private Gaze gaze;
    private long gazeTick;
    private UUID gazePlayer;
    /** The station a point was set for from binoculars, and who set it; it aims there while nobody looks. */
    private BlockPos designated;
    private UUID designator;
    /** The station turning onto a laser source this tick while nobody looks; it outranks a designation. */
    private BlockPos aligning;

    public SightBlockEntity(BlockPos pos, BlockState state) {
        this(OpticsRegistries.SIGHT_BE.get(), pos, state);
    }

    protected SightBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "Sight";
    }

    @Override
    protected List<Solid> solids() {
        return getBlockState().getBlock() instanceof SightBlock
                ? List.of(new Solid(SightBlock.plate(getBlockState()), restTurn(), restOffset())) : super.solids();
    }

    /** Moves a station to another place in the order. */
    public void moveStation(BlockPos module, int to) {
        Station moved = station(module).orElse(null);
        if (moved == null || to < 0 || to >= stations.size()) return;
        stations.remove(moved);
        stations.add(to, moved);
        changed();
    }

    @Override
    protected void defineUi(UiSchema.Builder ui) {
        addDeviceNameUi(ui.page("settings", SynaxisUiText.text("common.page.settings"))
                .group("identity", SynaxisUiText.text("common.group.identity")));
    }

    // --- stations ---

    public List<Station> stations() {
        return List.copyOf(stations);
    }

    public Optional<Station> station(int slot) {
        return slot >= 0 && slot < stations.size() ? Optional.of(stations.get(slot)) : Optional.empty();
    }

    public Optional<Station> station(BlockPos module) {
        return stations.stream().filter(s -> s.module.equals(module)).findFirst();
    }

    /** Every link of every station, modules first, for outlines and hints. */
    public List<Link> links() {
        List<Link> all = new ArrayList<>();
        for (Station s : stations) all.add(new Link(LinkType.MODULE, s.module));
        for (Station s : stations) for (LinkType type : LinkType.values()) for (BlockPos pos : linked(s, type)) all.add(new Link(type, pos));
        return all;
    }

    /** Modules whose block is there and loaded, in station order. */
    public List<BlockPos> validModules(Level level) {
        return stations.stream().map(s -> s.module)
                .filter(pos -> stateOf(level, new Link(LinkType.MODULE, pos)) == LinkState.VALID).toList();
    }

    /** The sight that keeps the links of the station's channel: another one when a monitor shares the channel with it. */
    private SightBlockEntity keeper(Station station) {
        return standsIn() ? station.settings(level).flatMap(OpticsModuleBlockEntity::sightEntity).orElse(this) : this;
    }

    /** What is linked to the station's channel, whichever sight keeps it. */
    public List<BlockPos> linked(Station station, LinkType type) {
        return keeper(station).station(station.module).map(s -> s.parts(type)).orElse(List.of());
    }

    /** The channel aims by this sight from now on; a monitor leaves it to the sight it has. */
    private void claim(Station station) {
        station.settings(level).filter(m -> keeper(station) == this).ifPresent(m -> m.setSight(worldPosition));
    }

    private void forget(Station station) {
        station.settings(level).filter(m -> keeper(station) == this).ifPresent(m -> m.setSight(null));
    }

    /** What was linked to a channel here goes to the sight that has taken it. */
    protected void handOver() {
        for (Station s : stations) {
            SightBlockEntity keeper = keeper(s);
            if (keeper == this || s.parts.values().stream().allMatch(List::isEmpty)) continue;
            release(s);
            Station kept = keeper.station(s.module).orElseThrow();
            s.parts.forEach((type, own) -> {
                for (BlockPos pos : own) if (!kept.parts(type).contains(pos) && !(type.single() && !kept.parts(type).isEmpty())) keeper.togglePart(kept, type, pos);
            });
            s.parts.clear();
            changed();
        }
    }

    /** Adds a station for the module, or removes it when it already has one. */
    public Toggle toggleModule(BlockPos module) {
        Optional<Station> existing = station(module);
        if (existing.isPresent()) {
            release(existing.get());
            stations.remove(existing.get());
            forget(existing.get());
            changed();
            return Toggle.UNLINKED;
        }
        if (stations.size() >= MAX_STATIONS) prune(level);
        if (stations.size() >= MAX_STATIONS) return Toggle.FULL;
        Station added = new Station(module);
        stations.add(added);
        claim(added);
        changed();
        return Toggle.LINKED;
    }

    /**
     * Links the part to the station's module, or unlinks it when it is linked already. A single type replaces the
     * part it had, the others add to theirs. True if now linked.
     */
    public boolean togglePart(Station station, LinkType type, BlockPos target) {
        SightBlockEntity keeper = keeper(station);
        if (keeper != this) return keeper.togglePart(keeper.station(station.module).orElseThrow(), type, target);
        List<BlockPos> list = station.parts.computeIfAbsent(type, t -> new ArrayList<>());
        boolean linked = !list.contains(target);
        if (linked) {
            if (type.single()) list.clear();
            list.add(target.immutable());
            // from now on it loads what the gunner asks for
            if (type == LinkType.LOADER && level.getBlockEntity(target) instanceof LoaderArm arm) Loaders.hold(List.of(arm), true);
        } else {
            list.remove(target);
            if (type == LinkType.LOADER && level.getBlockEntity(target) instanceof LoaderArm arm) Loaders.release(arm);
        }
        changed();
        return linked;
    }

    /** A mount is the bearings and the weapon on it at once: links or unlinks them together. True when now linked. */
    public boolean toggleMount(Station station, Mount mount, LinkType weaponType) {
        boolean linked = !linked(station, LinkType.GUN_BEARING).contains(mount.pos());
        if (mount.full) link(station, LinkType.TURRET_BEARING, mount.pos(), linked);
        link(station, LinkType.GUN_BEARING, mount.pos(), linked);
        BlockPos weapon = mount.weapon();
        if (weapon != null) link(station, weaponType, weapon, linked);
        return linked;
    }

    private void link(Station station, LinkType type, BlockPos pos, boolean linked) {
        if (linked(station, type).contains(pos) != linked) togglePart(station, type, pos);
    }

    public void clear() {
        stations.forEach(s -> {
            release(s);
            forget(s);
        });
        stations.clear();
        changed();
    }

    /**
     * Whether what the link points at is still there. Chunks that are not loaded are UNLOADED, not MISSING,
     * so a link is never dropped just because its body is far away.
     */
    public static LinkState stateOf(Level level, Link link) {
        if (!level.hasChunkAt(link.pos())) return LinkState.UNLOADED;
        BlockState state = level.getBlockState(link.pos());
        boolean ok = switch (link.type()) {
            case MODULE -> level.getBlockEntity(link.pos()) instanceof OpticsModuleBlockEntity;
            case TURRET_BEARING, GUN_BEARING -> level.getBlockEntity(link.pos()) instanceof AbstractDynamicMotorBlockEntity
                    || Mount.at(level, link.pos()).isPresent();
            case RESISTOR_X, RESISTOR_Y -> level.getBlockEntity(link.pos()) instanceof KineticResistorBlockEntity;
            case MACHINE_GUN -> level.getBlockEntity(link.pos()) instanceof GunHost;
            case LOADER -> level.getBlockEntity(link.pos()) instanceof LoaderArm;
            case LASER_RECEIVER -> level.getBlockEntity(link.pos()) instanceof LaserReceiverBlockEntity;
            default -> !state.isAir();
        };
        return ok ? LinkState.VALID : LinkState.MISSING;
    }

    /** Whether the link is to be dropped; with kept links only an empty place counts, so a swapped block keeps it. */
    private static boolean gone(Level level, Link link) {
        LinkState state = stateOf(level, link);
        return state == LinkState.MISSING && (!MAConfig.OPTICS_KEEP_LINKS.get() || level.getBlockState(link.pos()).isAir());
    }

    /** A channel linked to a monitor before it was linked as to a sight. */
    protected void restore(BlockPos module) {
        if (station(module).isEmpty() && stations.size() < MAX_STATIONS) stations.add(new Station(module));
    }

    /** Drops stations whose module is gone and parts that are gone. */
    private void prune(Level level) {
        boolean removed = stations.removeIf(s -> {
            boolean gone = gone(level, new Link(LinkType.MODULE, s.module));
            if (gone) release(s);
            return gone;
        });
        for (Station s : stations) {
            for (Map.Entry<LinkType, List<BlockPos>> e : s.parts.entrySet()) {
                removed |= e.getValue().removeIf(pos -> gone(level, new Link(e.getKey(), pos)));
            }
        }
        if (removed) changed();
    }

    private void release(Station station) {
        if (!(level instanceof ServerLevel server)) return;
        station.drives.values().forEach(st -> TurretDrive.releaseAt(server, st));
        station.resistors.forEach((pos, st) -> ResistorDrive.releaseAt(server, pos, st));
        // an arm another station still links is held again by that channel's next tick
        for (BlockPos pos : station.parts.getOrDefault(LinkType.LOADER, List.of())) {
            if (server.hasChunkAt(pos) && server.getBlockEntity(pos) instanceof LoaderArm arm) Loaders.release(arm);
        }
    }

    // --- gaze ---

    /** First player to send a gaze owns the sight until it goes stale; others are ignored. */
    public void setGaze(UUID player, Gaze next, long gameTime) {
        boolean stale = gaze == null || gameTime - gazeTick > GAZE_TIMEOUT;
        if (!stale && !player.equals(gazePlayer)) return;
        // someone has just entered the sight
        if (stale) prune(level);
        designated = null;
        gaze = next;
        gazeTick = gameTime;
        gazePlayer = player;
    }

    public void releaseGaze(UUID player) {
        if (player.equals(gazePlayer)) gaze = null;
    }

    /** The last gaze if it is not older than one second, otherwise empty (nobody is aiming, the turret stops). */
    public Optional<Gaze> freshGaze(long gameTime) {
        if (looking(gameTime)) return Optional.of(gaze);
        if (aligning != null && level.getBlockEntity(aligning) instanceof OpticsModuleBlockEntity module && module.alert() != null) {
            return Optional.of(new Gaze(aligning, new Vector3f(module.alert().direction()), new float[GazePacket.AXES], 0));
        }
        if (ordered()) return stations.stream().flatMap(st -> orderedGaze(st.module).stream()).findFirst();
        if (designated == null || !(level instanceof ServerLevel server) || station(designated).isEmpty()
                || !(level.getBlockEntity(designated) instanceof OpticsModuleBlockEntity module)) return Optional.empty();
        return module.designatedLook(server).map(look -> new Gaze(designated, look, new float[GazePacket.AXES], 0));
    }

    /** The gaze of one channel, empty while it aims at nothing by itself; others of its group may still aim with it. */
    public Optional<Gaze> gaze(BlockPos module, long gameTime) {
        return order(module) != null ? orderedGaze(module) : freshGaze(gameTime).filter(g -> g.module().equals(module));
    }

    /** Each channel with an order looks at the target from where it stands. */
    private Optional<Gaze> orderedGaze(BlockPos module) {
        return order(module) == null || !(level instanceof ServerLevel server) ? Optional.empty()
                : station(module).flatMap(s -> s.settings(server)).flatMap(m -> m.orderedLook(server))
                .map(look -> new Gaze(module, look, new float[GazePacket.AXES], 0));
    }

    /** Takes an order for a channel, good for this tick and the next; while another monitor gives them they are its. */
    void order(BlockPos module, BlockPos by, Order order) {
        Given last = orders.get(module);
        if (last == null || last.by.equals(by) || level.getGameTime() - last.tick > 1) orders.put(module, new Given(by, order, level.getGameTime()));
    }

    /** What this channel is ordered to do, null while it is not or the sight is busy. */
    public Order order(BlockPos module) {
        Given given = orders.get(module);
        return given == null || level.getGameTime() - given.tick > 1 || busy() ? null : given.order;
    }

    /** Whether it aims by a monitor's order now. */
    public boolean ordered() {
        return !orders.isEmpty() && stations.stream().anyMatch(s -> order(s.module) != null);
    }

    /** Someone looks through it, has set a point with binoculars, or it turns onto a laser: a monitor waits. */
    public boolean busy() {
        return looking(level.getGameTime()) || aligning != null && !standsIn() || designated != null && !BUS_DESIGNATOR.equals(designator);
    }

    /** A monitor: a channel that has a sight as well belongs to the sight. */
    protected boolean standsIn() {
        return false;
    }

    /** Whether {@code other} is laid on the point of the channel looked through. */
    public boolean together(OpticsModuleBlockEntity looked, OpticsModuleBlockEntity other) {
        return ordered() ? order(other.getBlockPos()) != null : looked.sameGroup(other);
    }

    /** Whether a player looks through this channel now. */
    boolean manned(BlockPos module) {
        return looking(level.getGameTime()) && gaze.module().equals(module);
    }

    private boolean looking(long gameTime) {
        return gaze != null && gameTime - gazeTick <= GAZE_TIMEOUT;
    }

    /**
     * The station aims at the point lased for it from binoculars while nobody looks through the sight; a player
     * looking through it takes over. Null stops it.
     */
    public void designate(BlockPos module, UUID player) {
        if (level != null && looking(level.getGameTime())) return;
        designated = module == null ? null : module.immutable();
        designator = player;
    }

    /** The channel the station is designated through, null without a designation. */
    public BlockPos designated() {
        return designated;
    }

    /** Who a point given on the bus designates as: the script, not a player. */
    public static final UUID BUS_DESIGNATOR = new UUID(0L, 0L);

    /** Lets go of a designation that {@code player} made, and of no other (binoculars keep theirs). */
    public void releaseDesignation(UUID player) {
        if (designated != null && player != null && player.equals(designator)) {
            designated = null;
            designator = null;
        }
    }

    /** Age of the last received gaze; -1 means none has been received. */
    public long gazeAgeTicks(long gameTime) {
        return gaze == null ? -1L : Math.max(0L, gameTime - gazeTick);
    }

    public UUID gazePlayer() {
        if (level != null && ordered()) return new UUID(0x6d6f6e69746f72L, worldPosition.asLong());
        return level != null && !looking(level.getGameTime()) && designated != null ? designator : gazePlayer;
    }

    /** Whether the station aims only because the bus gave it a point: nobody looks, and the bus must not read that as a gaze. */
    boolean designatedByBus(long gameTime) {
        return !ordered() && !looking(gameTime) && aligning == null && designated != null && BUS_DESIGNATOR.equals(designator);
    }

    /** 1-based number of the station looked through right now, 0 when nobody looks. */
    private int activeStation() {
        if (level == null) return 0;
        if (designatedByBus(level.getGameTime())) return 0;
        return freshGaze(level.getGameTime()).flatMap(g -> station(g.module())).map(s -> stations.indexOf(s) + 1).orElse(0);
    }

    // --- lifecycle ---

    @Override
    protected void serverTick() {
        ServerLevel server = (ServerLevel) level;
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            // for a monitor nobody enters the sight, and a weapon taken away would stay the chosen one
            if (!MAConfig.OPTICS_KEEP_LINKS.get() || ordered()) prune(level);
            // a replaced channel block, or a station linked before modules knew their sight
            for (Station s : stations) if (s.settings(level).filter(m -> !m.hasSight() || !standsIn() && m.onMonitor()).isPresent()) claim(s);
        }
        watchLasers(server);
        TurretDrive.tick(server, this);
        tickPort(server);
    }

    protected void tickPort(ServerLevel server) {
        port.tick(server, new Port(this, port.endpoint()));
    }

    /** Takes over the channels of another one with all that is linked to them. */
    protected void adopt(SightBlockEntity other) {
        List<Station> taken = List.copyOf(other.stations);
        // its channels are free for this one only once it does not count them
        other.stations.clear();
        for (Station s : taken) {
            other.release(s);
            if (station(s.module).isPresent() || stations.size() >= MAX_STATIONS) continue;
            Station own = new Station(s.module);
            s.parts.forEach((type, linked) -> own.parts.put(type, new ArrayList<>(linked)));
            own.order = s.order;
            stations.add(own);
            claim(own);
        }
        other.changed();
        changed();
    }

    /** The linked blocks went elsewhere with the vehicle. */
    protected void carryLinks(UnaryOperator<BlockPos> moved) {
        List<Station> carried = new ArrayList<>();
        for (Station s : stations) {
            Station now = new Station(moved.apply(s.module));
            s.parts.forEach((type, linked) -> now.parts.put(type, new ArrayList<>(linked.stream().map(moved).toList())));
            now.order = s.order.stream().map(moved).toList();
            s.drives.forEach((pos, st) -> now.drives.put(moved.apply(pos).immutable(), st));
            carried.add(now);
        }
        stations.clear();
        stations.addAll(carried);
        carried.forEach(this::claim);
    }

    /** The block's centre in the world, on its Sable body as the body stands now. */
    static Vec3 inWorld(Level level, BlockPos pos) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        Vec3 centre = Vec3.atCenterOf(pos);
        return body == null ? centre : body.logicalPose().transformPosition(centre);
    }

    /** The laser receivers of the station and of those that look together with it. */
    public List<LaserReceiverBlockEntity> receivers(Station station) {
        OpticsModuleBlockEntity module = station.settings(level).orElse(null);
        return stations.stream().filter(s -> s == station || module != null && s.settings(level).filter(module::sameGroup).isPresent())
                .flatMap(s -> s.parts(LinkType.LASER_RECEIVER).stream()).distinct().filter(level::hasChunkAt)
                .map(level::getBlockEntity).filter(LaserReceiverBlockEntity.class::isInstance).map(LaserReceiverBlockEntity.class::cast)
                .toList();
    }

    /** Tells every station of the worst laser its receivers see, a missile's first, then the latest. */
    private void watchLasers(ServerLevel server) {
        aligning = null;
        for (Station s : stations) {
            OpticsModuleBlockEntity module = s.settings(server).orElse(null);
            if (module == null || keeper(s) != this) continue;
            module.alert(server, receivers(s).stream().flatMap(r -> r.contact().stream())
                    .max(Comparator.comparing(LaserReceiverBlockEntity.Contact::kind)
                            .thenComparingLong(LaserReceiverBlockEntity.Contact::tick)
                            .thenComparingInt(LaserReceiverBlockEntity.Contact::id)).orElse(null));
            if (aligning == null && module.alert() != null && module.alert().align() && !(standsIn() && ordered())) aligning = s.module;
        }
    }

    /** Breaking the sight hands the bearings back to their own settings; an unloading chunk does not. */
    @Override
    public void remove() {
        stations.forEach(this::release);
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        port.remove(level);
        super.invalidate();
    }

    protected void changed() {
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        ListTag list = new ListTag();
        for (Station s : stations) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("module", s.module.asLong());
            CompoundTag parts = new CompoundTag();
            s.parts.forEach((type, linked) -> parts.putLongArray(type.name(), linked.stream().mapToLong(BlockPos::asLong).toArray()));
            entry.put("parts", parts);
            if (!s.order.isEmpty()) entry.putLongArray("order", s.order.stream().mapToLong(BlockPos::asLong).toArray());
            if (!clientPacket) {
                ListTag drives = new ListTag();
                s.drives.values().forEach(st -> drives.add(st.save()));
                entry.put("drives", drives);
            }
            list.add(entry);
        }
        tag.put("stations", list);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        List<Station> loaded = new ArrayList<>();
        for (Tag raw : tag.getList("stations", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            BlockPos module = BlockPos.of(entry.getLong("module"));
            Station s = station(module).orElseGet(() -> new Station(module));
            s.parts.clear();
            s.order = Arrays.stream(entry.getLongArray("order")).mapToObj(BlockPos::of).toList();
            CompoundTag parts = entry.getCompound("parts");
            for (String name : parts.getAllKeys()) {
                List<BlockPos> list = new ArrayList<>();
                if (parts.getTagType(name) == Tag.TAG_LONG) list.add(BlockPos.of(parts.getLong(name)));
                else for (long pos : parts.getLongArray(name)) list.add(BlockPos.of(pos));
                s.parts.put(LinkType.byName(name), list);
            }
            if (!clientPacket) {
                List<CompoundTag> saved = new ArrayList<>();
                entry.getList("drives", Tag.TAG_COMPOUND).forEach(t -> saved.add((CompoundTag) t));
                // before several bearings: one turret and one gun drive
                if (entry.contains("turretDrive")) saved.add(entry.getCompound("turretDrive"));
                if (entry.contains("gunDrive")) saved.add(entry.getCompound("gunDrive"));
                for (CompoundTag t : saved) {
                    TurretDrive.State st = new TurretDrive.State(this::setChanged);
                    st.load(t);
                    if (st.bearing() != null) s.drives.put(st.bearing(), st);
                }
            }
            loaded.add(s);
        }
        stations.clear();
        stations.addAll(loaded);
    }

    /** Every linked position in this block entity's saved data: modules, their parts and driven bearings. */
    public static void remapLinks(CompoundTag tag, LinkRemap map) {
        ListTag stations = tag.getList("stations", Tag.TAG_COMPOUND);
        for (int i = stations.size() - 1; i >= 0; i--) {
            CompoundTag entry = stations.getCompound(i);
            Long module = map.map(entry.getLong("module"));
            if (module == null) {
                stations.remove(i);
                continue;
            }
            entry.putLong("module", module);
            CompoundTag parts = entry.getCompound("parts");
            for (String name : parts.getAllKeys()) {
                long[] linked = parts.getTagType(name) == Tag.TAG_LONG
                        ? new long[]{parts.getLong(name)} : parts.getLongArray(name);
                parts.putLongArray(name, Arrays.stream(linked).mapToObj(map::map).filter(Objects::nonNull)
                        .mapToLong(Long::longValue).toArray());
            }
            entry.putLongArray("order", Arrays.stream(entry.getLongArray("order")).mapToObj(map::map).filter(Objects::nonNull)
                    .mapToLong(Long::longValue).toArray());
            ListTag drives = entry.getList("drives", Tag.TAG_COMPOUND);
            for (int j = drives.size() - 1; j >= 0; j--) {
                CompoundTag drive = drives.getCompound(j);
                if (!drive.contains("bearing")) continue;
                Long bearing = map.map(drive.getLong("bearing"));
                if (bearing == null) drives.remove(j);
                else drive.putLong("bearing", bearing);
            }
        }
    }

    /**
     * The sight on the bus: the controls of whichever module is looked through (bindings of that module), the active
     * station (1-based, 0 = nobody), the number of stations, the gaze age in ticks, and every station's aim as
     * {@code s<n>_<field>}: {@code aiming looked ready drives autoalign laser} (bool), {@code range} (blocks, -1 unlased),
     * {@code point target barrel} (world), {@code turret gun} (joint turn that lays the bearing, degrees),
     * {@code weapon weapons} (the cannon the ballistics is for, 1-based, and how many are linked).
     */
    private static final class Port extends GazeInputPort<SightBlockEntity> {

        private static final ComponentSchema SCHEMA = ComponentSchema.of(inputs(), outputs());

        Port(SightBlockEntity sight, EndpointId endpoint) {
            super(sight, endpoint);
        }

        private static List<PortDef> outputs() {
            List<PortDef> outputs = controls();
            outputs.add(PortDef.output("station", SignalType.REAL));
            outputs.add(PortDef.output("stations", SignalType.REAL));
            outputs.add(PortDef.output("gaze_age", SignalType.REAL));
            for (int n = 1; n <= MAX_STATIONS; n++) {
                String s = "s" + n + "_";
                for (String b : new String[]{"aiming", "looked", "ready", "drives", "autoalign", "laser", "locked"}) outputs.add(PortDef.output(s + b, SignalType.BOOLEAN));
                outputs.add(PortDef.output(s + "range", SignalType.REAL));
                for (String v : new String[]{"point", "target", "barrel"}) outputs.add(PortDef.output(s + v, SignalType.VEC3));
                outputs.add(PortDef.output(s + "turret", SignalType.REAL));
                outputs.add(PortDef.output(s + "gun", SignalType.REAL));
                outputs.add(PortDef.output(s + "weapon", SignalType.REAL));
                outputs.add(PortDef.output(s + "weapons", SignalType.REAL));
            }
            return outputs;
        }

        @Override
        protected Optional<Gaze> gaze() {
            Level level = blockEntity.level;
            if (level != null && blockEntity.designatedByBus(level.getGameTime())) return Optional.empty();
            return level == null ? Optional.empty() : blockEntity.freshGaze(level.getGameTime())
                    .flatMap(g -> blockEntity.station(g.module())).flatMap(s -> s.settings(level))
                    .flatMap(OpticsModuleBlockEntity::controls);
        }

        @Override
        protected SignalValue extra(String name) {
            return switch (name) {
                case "station" -> new SignalValue.Real(blockEntity.activeStation());
                case "stations" -> new SignalValue.Real(blockEntity.stations.size());
                case "gaze_age" -> new SignalValue.Real(blockEntity.level == null ? -1
                        : blockEntity.gazeAgeTicks(blockEntity.level.getGameTime()));
                default -> stationOutput(name);
            };
        }

        private SignalValue stationOutput(String name) {
            int slot = slot(name);
            if (slot < 0) return null;
            Optional<Station> station = blockEntity.station(slot);
            Aim aim = station.map(Station::aim).orElse(Aim.IDLE);
            Optional<OpticsModuleBlockEntity> module = station.flatMap(s -> s.settings(blockEntity.level));
            return switch (field(name)) {
                case "aiming" -> new SignalValue.Bool(aim.aiming());
                case "looked" -> new SignalValue.Bool(aim.looked());
                case "ready" -> new SignalValue.Bool(aim.looked() && module.map(OpticsModuleBlockEntity::ready).orElse(false));
                case "drives" -> new SignalValue.Bool(module.map(OpticsModuleBlockEntity::drives).orElse(false));
                case "autoalign" -> new SignalValue.Bool(module.map(m -> m.system(SightSystem.AUTOALIGN)).orElse(false));
                case "laser" -> new SignalValue.Bool(module.map(OpticsModuleBlockEntity::alert).isPresent());
                case "locked" -> new SignalValue.Bool(module.map(m -> m.lockedTarget() != null).orElse(false));
                case "range" -> new SignalValue.Real(module.map(OpticsModuleBlockEntity::shownRange).orElse(-1));
                case "point" -> vec(aim.point() == null ? new Vector3d() : new Vector3d(aim.point().x, aim.point().y, aim.point().z));
                case "target" -> vec(aim.target() == null ? new Vector3d() : new Vector3d(aim.target()));
                case "barrel" -> vec(aim.barrel() == null ? new Vector3d() : new Vector3d(aim.barrel()));
                case "turret" -> degrees(aim.turret());
                case "gun" -> degrees(aim.gun());
                case "weapon" -> new SignalValue.Real(module.map(m -> m.weapons().isEmpty() ? 0 : m.weapon() + 1).orElse(0));
                case "weapons" -> new SignalValue.Real(module.map(m -> m.weapons().size()).orElse(0));
                default -> null;
            };
        }

        /** The station's place in the order from a port name {@code s<n>_<field>}, below 0 for any other name. */
        private static int slot(String name) {
            int split = name.indexOf('_');
            if (split < 2 || split > 3 || name.charAt(0) != 's') return -1;
            int n = 0;
            for (int i = 1; i < split; i++) {
                int digit = name.charAt(i) - '0';
                if (digit < 0 || digit > 9) return -1;
                n = n * 10 + digit;
            }
            return n - 1;
        }

        private static String field(String name) {
            return name.substring(name.indexOf('_') + 1);
        }

        private static SignalValue vec(Vector3d v) {
            return new SignalValue.Vec3(v);
        }

        private static SignalValue degrees(Axis axis) {
            return new SignalValue.Real(Double.isNaN(axis.turn()) ? 0 : Math.toDegrees(axis.turn()));
        }

        @Override
        public ComponentTypeId componentType() {
            return PORT_TYPE;
        }

        @Override
        public ComponentSchema schema() {
            return SCHEMA;
        }

        // inputs of every station: s<n>_range_set (REAL, metres) and so on
        private static List<PortDef> inputs() {
            List<PortDef> in = new ArrayList<>();
            for (int i = 1; i <= MAX_STATIONS; i++) {
                in.add(PortDef.input("s" + i + "_range_set", SignalType.REAL));
                // a world point the station lays the gun on by itself, every tick, with its ballistics and its
                // stabiliser, until released: the script only has to move the point when the target moves
                in.add(PortDef.input("s" + i + "_aim_at", SignalType.VEC3));
                // locks the vehicle seen at a world point: the station follows it with lead until aim_off
                in.add(PortDef.input("s" + i + "_lock_at", SignalType.VEC3));
                in.add(PortDef.input("s" + i + "_aim_off", SignalType.BOOLEAN));
                // a world direction the barrel is held along, no ballistics (manual laying), until released
                in.add(PortDef.input("s" + i + "_aim_dir", SignalType.VEC3));
                // the cannon the ballistics is worked out for: its number (1-based, 0 leaves it), or a press for the next
                in.add(PortDef.input("s" + i + "_weapon_set", SignalType.REAL));
                in.add(PortDef.input("s" + i + "_weapon_next", SignalType.BOOLEAN));
                // turning onto lasers: 1 switches it on, -1 off, 0 (an unwired input) leaves it
                in.add(PortDef.input("s" + i + "_autoalign_set", SignalType.REAL));
            }
            return in;
        }

        @Override
        public void applyInput(String name, SignalValue value) {
            SightBlockEntity sight = blockEntity;
            var station = sight.station(slot(name)).orElse(null);
            if (station == null) return;
            var module = station.settings(sight.getLevel()).orElse(null);
            if (module == null) return;
            switch (field(name)) {
                case "range_set" -> {
                    if (value instanceof SignalValue.Real real) module.setRangeAbs(real.value());
                }
                case "aim_at" -> {
                    // (0, 0, 0) is what an unwired input holds: it never sets or clears anything
                    if (value instanceof SignalValue.Vec3 v && (v.x() != 0.0 || v.y() != 0.0 || v.z() != 0.0)) {
                        module.aimAtWorld(new Vec3(v.x(), v.y(), v.z()));
                    }
                }
                case "lock_at" -> {
                    if (value instanceof SignalValue.Vec3 v && (v.x() != 0.0 || v.y() != 0.0 || v.z() != 0.0)) {
                        module.lockOn(new Vec3(v.x(), v.y(), v.z()));
                    }
                }
                case "aim_off" -> {
                    if (bool(value)) module.unlock();
                }
                case "aim_dir" -> {
                    if (value instanceof SignalValue.Vec3 v && (v.x() != 0.0 || v.y() != 0.0 || v.z() != 0.0)) {
                        module.aimAlongWorld(new Vector3f((float) v.x(), (float) v.y(), (float) v.z()));
                    }
                }
                case "weapon_set" -> {
                    if (value instanceof SignalValue.Real real && real.value() >= 1) module.setWeapon((int) Math.round(real.value()) - 1);
                }
                case "weapon_next" -> module.weaponNext(bool(value));
                case "autoalign_set" -> {
                    if (value instanceof SignalValue.Real real && real.value() != 0) module.switchGroup(SightSystem.AUTOALIGN, real.value() > 0);
                }
                default -> {
                }
            }
        }
    }

    /** As far as its window opens, not only Create's 8 blocks. */
    @Override
    public boolean canPlayerUse(Player player) {
        return super.canPlayerUse(player) || LoaderPacket.near(player, worldPosition);
    }
}
