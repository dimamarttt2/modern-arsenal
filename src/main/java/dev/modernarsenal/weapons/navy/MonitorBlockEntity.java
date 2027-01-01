package dev.modernarsenal.weapons.navy;

import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.optics.block.LinkRemap;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.net.GazePacket;
import dev.modernarsenal.optics.net.LoaderPacket;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One picture of everything the stations of a vehicle see. Monitors side by side are one screen: its lower left block
 * is the main one and does all the work. It shows what the linked stations see, and it is a sight: channels are linked to it
 * with their bearings and weapons as to one, and the target chosen on it is the point they are laid on. A channel
 * that has a sight of its own can be linked besides, and follows the target while nobody looks through it.
 */
public final class MonitorBlockEntity extends SightBlockEntity {

    /** What a mark is, in the order of danger. */
    public enum Kind {
        HELD(Filter.SIGNALS), TORPEDO(Filter.UNDERWATER), PING(Filter.UNDERWATER), TRACK(Filter.SIGNALS), SUBMARINE(Filter.UNDERWATER),
        AIR(Filter.AIR), SHIP(Filter.SURFACE), GROUND(Filter.SURFACE), FOUND(Filter.SURFACE), SEARCH(Filter.SIGNALS), OWN_TORPEDO(Filter.UNDERWATER);

        final Filter filter;

        Kind(Filter filter) {
            this.filter = filter;
        }

        /** A threat to this very vehicle is never hidden. */
        private boolean shown(int filters) {
            return this == HELD || this == TORPEDO || filter.in(filters) || this == FOUND && Filter.AIR.in(filters);
        }

        private boolean target() {
            return this == AIR || this == SHIP || this == GROUND || this == FOUND || this == SUBMARINE;
        }
    }

    public enum Filter {
        AIR, SURFACE, UNDERWATER, SIGNALS;

        public static final int ALL = (1 << values().length) - 1;

        public boolean in(int filters) {
            return (filters >> ordinal() & 1) != 0;
        }

        /** Whether these stations give it something to choose from: only then it has a key, and only then it hides anything. */
        public boolean useful(Collection<MonitorView.Station> stations) {
            return switch (this) {
                case AIR, SURFACE -> stations.contains(MonitorView.Station.SEARCH) || stations.contains(MonitorView.Station.TRACK);
                case UNDERWATER -> stations.contains(MonitorView.Station.SONAR);
                case SIGNALS -> stations.contains(MonitorView.Station.WARNER);
            };
        }
    }

    /** {@code at} is null for a direction alone. */
    record Contact(UUID source, Kind kind, Vec3 way, Vec3 at, Vec3 velocity, double depth, double strength, int age) {}

    /** Blocks to the edge of the scope. */
    private static final int[] RANGES = {125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    private static final int USUAL = 3, SONAR = 2, FITTED = -1;
    private static final int PICTURE = 5, FORGET = 200, PULL = 8;
    public static final int MOST_LINKS = 16;

    private final PortRegistration port = new PortRegistration();

    // kept by the main block
    private final Set<BlockPos> sensors = new LinkedHashSet<>();
    /** Channels of other sights. */
    private final Set<BlockPos> guns = new LinkedHashSet<>();
    private final Set<UUID> friends = new LinkedHashSet<>();
    private int zoom = FITTED, filters = Filter.ALL;
    private boolean auto;
    /** Where this block stood when its links were saved. */
    private BlockPos linkedAt;

    // this block's place on the screen
    private int cellX, cellY, wide = 1, high = 1;
    private boolean unsettled = true;
    private int poseSeen;

    private final Map<UUID, Integer> ids = new HashMap<>();
    private List<Sensor> shown = List.of();
    private Map<UUID, Contact> contacts = new LinkedHashMap<>();
    private int counter, fitted = USUAL;
    private UUID chosen;
    private long chosenSeen;
    private boolean laying;
    private boolean triggerHeld;
    /** What its own channels do this tick, null without a target. */
    private Order order;
    private long triggerUntil = Long.MIN_VALUE;

    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(Navy.MONITOR_BE.get(), pos, state);
    }

    @Override
    protected String defaultDeviceName() {
        return "Monitor";
    }

    // --- the screen ---

    /** To the right of whoever looks at it. */
    public Direction right() {
        return getBlockState().getValue(OffsetBlock.FACING).getClockWise();
    }

    public int cellX() {
        return cellX;
    }

    public int cellY() {
        return cellY;
    }

    public int wide() {
        return wide;
    }

    public int high() {
        return high;
    }

    /** Sides with more of the screen beyond them: 1 left, 2 right, 4 below, 8 above. */
    public int joined() {
        return (cellX > 0 ? 1 : 0) | (cellX < wide - 1 ? 2 : 0) | (cellY > 0 ? 4 : 0) | (cellY < high - 1 ? 8 : 0);
    }

    public BlockPos mainPos() {
        return worldPosition.relative(right(), -cellX).below(cellY);
    }

    private boolean first() {
        return cellX == 0 && cellY == 0;
    }

    /** The block that keeps the links and draws the picture; this one while the screen is being divided anew. */
    public MonitorBlockEntity main() {
        BlockPos main = mainPos();
        return level != null && level.isLoaded(main) && level.getBlockEntity(main) instanceof MonitorBlockEntity monitor ? monitor : this;
    }

    public void cell(int x, int y, int wide, int high) {
        cellX = x;
        cellY = y;
        this.wide = wide;
        this.high = high;
    }

    void unsettle() {
        unsettled = true;
    }

    /** A tilted one stands alone, and so does one moved apart from the rest. */
    boolean alignedWith(MonitorBlockEntity other) {
        return facing() == other.facing() && upright() && other.upright()
                && offsetX() == other.offsetX() && offsetY() == other.offsetY() && offsetZ() == other.offsetZ();
    }

    private boolean upright() {
        return Math.abs(turn().w) > 0.9999f;
    }

    /** Makes one screen of these, row by row from the lower left; what any of them kept goes to the first. */
    static void join(List<MonitorBlockEntity> members, int wide, int high) {
        MonitorBlockEntity main = members.getFirst();
        for (int i = 0; i < members.size(); i++) {
            MonitorBlockEntity m = members.get(i);
            boolean moved = m.cellX != i % wide || m.cellY != i / wide || m.wide != wide || m.high != high;
            m.unsettled = false;
            m.cell(i % wide, i / wide, wide, high);
            if (m != main) moved |= main.take(m);
            if (moved) m.changed();
        }
    }

    /** True when the other one had something to give. */
    boolean take(MonitorBlockEntity other) {
        boolean set = other.zoom != FITTED || other.filters != Filter.ALL || other.auto;
        if (!set && other.sensors.isEmpty() && other.guns.isEmpty() && other.stations().isEmpty() && other.friends.isEmpty()) return false;
        other.follow();
        follow();
        sensors.addAll(other.sensors);
        guns.addAll(other.guns);
        if (!other.stations().isEmpty()) adopt(other);
        friends.addAll(other.friends);
        if (set && zoom == FITTED && filters == Filter.ALL && !auto) {
            zoom = other.zoom;
            filters = other.filters;
            auto = other.auto;
        }
        other.sensors.clear();
        other.guns.clear();
        other.friends.clear();
        other.zoom = FITTED;
        other.filters = Filter.ALL;
        other.auto = false;
        laying |= other.laying;
        other.laying = false;
        changed();
        return true;
    }

    /** Taken away: the rest of the screen keeps the links. */
    void leave() {
        for (Direction side : new Direction[]{right(), right().getOpposite(), Direction.UP, Direction.DOWN}) {
            BlockPos pos = worldPosition.relative(side);
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof MonitorBlockEntity next)) continue;
            next.unsettle();
            if (next.mainPos().equals(mainPos())) next.take(this);
        }
    }

    // --- links ---

    public Collection<BlockPos> sensors() {
        return sensors;
    }

    public Collection<BlockPos> guns() {
        return guns;
    }

    /** True when it is linked now, false when it was and is not. */
    public boolean toggleSensor(BlockPos pos) {
        return toggle(sensors, pos);
    }

    public boolean toggleGun(BlockPos pos) {
        if (guns.contains(pos)) release(pos);
        return toggle(guns, pos);
    }

    private boolean toggle(Set<BlockPos> links, BlockPos pos) {
        boolean linked = !links.remove(pos) && links.size() < MOST_LINKS && links.add(pos.immutable());
        changed();
        return linked;
    }

    /** Who holds the machine guns of its channels. */
    private UUID operator() {
        return new UUID(0x6d6f6e69746f72L, worldPosition.asLong());
    }

    @Override
    public void clear() {
        release();
        sensors.clear();
        guns.clear();
        super.clear();
    }

    /** A vehicle put together or taken apart carries its blocks elsewhere: links to those carried along go with the monitor. */
    private void follow() {
        BlockPos from = linkedAt;
        linkedAt = worldPosition;
        if (from == null || from.equals(worldPosition)) return;
        BlockPos way = worldPosition.subtract(from);
        carry(sensors, way, Sensor.class);
        carry(guns, way, OpticsModuleBlockEntity.class);
        carryLinks(pos -> level.getBlockEntity(pos.offset(way)) != null
                || level.getBlockState(pos).isAir() && !level.getBlockState(pos.offset(way)).isAir() ? pos.offset(way) : pos);
        changed();
    }

    private void carry(Set<BlockPos> links, BlockPos way, Class<?> kind) {
        List<BlockPos> moved = links.stream().map(pos -> kind.isInstance(level.getBlockEntity(pos.offset(way))) ? pos.offset(way) : pos).toList();
        links.clear();
        links.addAll(moved);
    }

    /** The linked ones that are there. */
    private List<Sensor> find(ServerLevel level) {
        if (sensors.removeIf(pos -> level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof Sensor))
                | guns.removeIf(pos -> level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity))) changed();
        return sensors.stream().filter(level::isLoaded).map(pos -> level.getBlockEntity(pos) instanceof Sensor s ? s : null)
                .filter(Objects::nonNull).toList();
    }

    List<Sensor> shown() {
        return shown;
    }

    // --- the picture ---

    @Override
    protected void serverTick() {
        ServerLevel level = (ServerLevel) this.level;
        int pose = pose();
        if (unsettled || pose != poseSeen) {
            if (pose != poseSeen) leaveNeighbours();
            poseSeen = pose;
            MonitorPanel.refresh(level, this);
        }
        if (!first()) {
            port.remove(level);
            return;
        }
        follow();
        if ((level.getGameTime() + worldPosition.asLong()) % PICTURE == 0) {
            shown = find(level);
            gather(level.getGameTime());
            choose(level.getGameTime());
            lay();
            show(level);
        }
        Sensor.Fix target = stations().isEmpty() || looking(level.getGameTime()) ? null : aimed();
        order = target == null ? null : new Order(target.at(), target.velocity(), target.tracked(), triggerHeld || level.getGameTime() < triggerUntil);
        super.serverTick();
        port.tick(level, new MonitorPort(this, port.endpoint()));
    }

    /** It has a port of its own; the channels have theirs. */
    @Override
    protected void tickPort(ServerLevel level) {}

    private int pose() {
        Quaternionf turn = turn();
        return Arrays.hashCode(new int[]{offsetX(), offsetY(), offsetZ(), Math.round(turn.x * 1000), Math.round(turn.y * 1000), Math.round(turn.z * 1000)});
    }

    private void leaveNeighbours() {
        for (Direction side : Direction.values()) {
            BlockPos pos = worldPosition.relative(side);
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof MonitorBlockEntity next) next.unsettle();
        }
    }

    /** What directions and distances are counted from: a station that keeps to the hull, not one on a turret. */
    private Sensor base() {
        return shown.stream().filter(s -> !(s instanceof RadarBlockEntity radar && radar.tracks())).findFirst()
                .orElse(shown.isEmpty() ? null : shown.getFirst());
    }

    /** Where the bow is on the picture, degrees clockwise from north; without a station, where its viewer looks. */
    double heading() {
        Sensor base = base();
        if (base != null) return base.heading();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        Vec3 way = Vec3.atLowerCornerOf(facing().getNormal());
        return Sensor.bearing(body == null ? way : body.logicalPose().transformNormal(way));
    }

    Vec3 centre() {
        Sensor base = base();
        return base == null ? Vec3.atCenterOf(worldPosition) : base.inWorld();
    }

    double azimuth(Contact c) {
        return Math.IEEEremainder(Sensor.bearing(c.at == null ? c.way : c.at.subtract(centre())) - heading(), 360);
    }

    /** One without a key here hides nothing. */
    private int filters() {
        List<MonitorView.Station> sorts = shown.stream().map(Sensor::sort).toList();
        int on = filters;
        for (Filter f : Filter.values()) if (!f.useful(sorts)) on |= 1 << f.ordinal();
        return on;
    }

    /** The largest scale: only radars see far. */
    private int widest() {
        return shown.stream().anyMatch(s -> s instanceof RadarBlockEntity) ? RANGES.length - 1 : SONAR;
    }

    /** One contact for each vehicle, from the station that knows the most of it. */
    private void gather(long now) {
        Map<UUID, Contact> found = new LinkedHashMap<>();
        List<Contact> all = new ArrayList<>();
        shown.forEach(s -> s.report(all::add, now));
        all.sort(Comparator.comparingInt(c -> c.at == null ? 2 : c.velocity == null ? 1 : 0));
        int filters = filters();
        for (Contact c : all) if (c.kind.shown(filters)) found.putIfAbsent(c.source, c);
        contacts = found;
        ids.keySet().retainAll(found.keySet());
        found.keySet().forEach(source -> ids.computeIfAbsent(source, s -> counter = counter % 99 + 1));
        double farthest = found.values().stream().filter(c -> c.at != null).mapToDouble(c -> c.at.distanceTo(centre())).max().orElse(-1);
        if (farthest < 0) {
            fitted = shown.stream().anyMatch(s -> s instanceof RadarBlockEntity) ? USUAL : SONAR;
            return;
        }
        while (fitted < RANGES.length - 1 && farthest > RANGES[fitted]) fitted++;
        while (fitted > 0 && farthest < 0.4 * RANGES[fitted]) fitted--;
    }

    private void show(ServerLevel level) {
        MonitorView view = null;
        for (ServerPlayer player : level.players()) {
            if (!LoaderPacket.near(player, worldPosition)) continue;
            if (view == null) view = view();
            PacketDistributor.sendToPlayer(player, view);
        }
    }

    private MonitorView view() {
        double heading = heading();
        Vec3 centre = centre();
        List<MonitorView.Mark> marks = contacts.values().stream()
                .sorted(Comparator.<Contact>comparingInt(c -> c.source.equals(chosen) ? 0 : 1).thenComparing(Contact::kind)
                        .thenComparingDouble(c -> c.at == null ? 1e9 : c.at.distanceToSqr(centre)))
                .limit(MonitorView.MOST).map(c -> new MonitorView.Mark(ids.get(c.source), c.kind, friends.contains(c.source), (float) azimuth(c),
                        c.at == null ? -1 : (float) c.at.distanceTo(centre), c.velocity == null ? 0 : (float) (c.at.y - centre.y),
                        c.velocity == null ? -1 : (float) c.velocity.length(), (float) c.depth, (float) c.strength, c.age)).toList();
        List<MonitorView.Source> sources = shown.stream().map(s -> s.source(heading)).toList();
        return new MonitorView(worldPosition, (float) heading, RANGES[range()], zoom == FITTED, filters, auto, guns.size() + stations().size(), stations().size(), ready(),
                chosen == null ? 0 : ids.getOrDefault(chosen, 0), sources, marks);
    }

    private int range() {
        return Math.min(zoom == FITTED ? fitted : zoom, widest());
    }

    // --- the target ---

    Contact target() {
        return chosen == null ? null : contacts.get(chosen);
    }

    Collection<Contact> contacts() {
        return contacts.values();
    }

    void auto(boolean on) {
        if (auto == on) return;
        auto = on;
        changed();
    }

    private void choose(long now) {
        if (contacts.containsKey(chosen)) chosenSeen = now;
        else if (chosen != null && now - chosenSeen > FORGET) pick(null);
        if (!auto || contacts.containsKey(chosen)) return;
        Vec3 centre = centre();
        contacts.values().stream().filter(c -> c.at != null && c.kind.target() && !friends.contains(c.source))
                .min(Comparator.comparingDouble(c -> c.at.distanceToSqr(centre))).ifPresent(c -> pick(c.source));
    }

    private void pick(UUID source) {
        chosen = source;
        chosenSeen = level.getGameTime();
        for (Sensor s : shown) if (s instanceof RadarBlockEntity radar) radar.choose(source);
    }

    /** Lays the linked channels on the target; one somebody looks through is theirs. */
    private void lay() {
        Contact target = target();
        if (chosen == null) {
            if (laying) release();
            return;
        }
        if (target == null || target.at == null || friends.contains(chosen)) return;
        laying = true;
        for (BlockPos pos : guns) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity channel) || channel.manned()) continue;
            if (!channel.lockOn(target.at)) channel.aimAtWorld(target.at);
        }
    }

    // --- as a sight ---

    @Override
    public Order order(BlockPos module) {
        return order;
    }

    /** Every channel looks at the target from where it stands. */
    @Override
    public Optional<Gaze> gaze(BlockPos module, long gameTime) {
        if (order == null || looking(gameTime)) return super.gaze(module, gameTime);
        return station(module).flatMap(s -> s.settings(level)).flatMap(m -> m.orderedLook((ServerLevel) level))
                .map(look -> new Gaze(module, look, new float[GazePacket.AXES], 0));
    }

    @Override
    public Optional<Gaze> freshGaze(long gameTime) {
        if (order == null || looking(gameTime)) return super.freshGaze(gameTime);
        return stations().stream().flatMap(s -> gaze(s.module(), gameTime).stream()).findFirst();
    }

    @Override
    public boolean together(OpticsModuleBlockEntity looked, OpticsModuleBlockEntity other) {
        return order != null || super.together(looked, other);
    }

    @Override
    protected boolean designatedByBus(long gameTime) {
        return order == null && super.designatedByBus(gameTime);
    }

    @Override
    public UUID gazePlayer() {
        return order == null ? super.gazePlayer() : operator();
    }

    /** The target as a tracking radar has it, else where it was last found: then the guns only turn there. */
    private Sensor.Fix aimed() {
        Contact c = target();
        if (c == null || c.at == null || friends.contains(chosen)) return null;
        Sensor.Fix known = null;
        for (Sensor s : shown) {
            Sensor.Fix held = s.isRemoved() ? null : s.held(chosen);
            if (held != null && held.tracked()) return held;
            if (held != null) known = held;
        }
        return known != null ? known : new Sensor.Fix(c.at, Vec3.ZERO, false);
    }

    int ready() {
        return (int) stations().stream().filter(s -> s.settings(level).filter(OpticsModuleBlockEntity::onOrder).isPresent()).count();
    }

    /** From the bus. */
    void trigger(boolean held) {
        triggerHeld = held;
    }

    private void release() {
        guns.forEach(this::release);
        laying = false;
    }

    private void release(BlockPos gun) {
        if (laying && level.isLoaded(gun) && level.getBlockEntity(gun) instanceof OpticsModuleBlockEntity channel && !channel.manned()) channel.unlock();
    }

    /** A touch of the screen. */
    void act(MonitorAsk.Act act, int arg) {
        switch (act) {
            case ZOOM -> zoom = arg == 0 ? FITTED : Math.clamp(range() + arg, 0, widest());
            case FILTER -> filters ^= 1 << Math.clamp(arg, 0, Filter.values().length - 1);
            case AUTO -> auto = !auto;
            case CHOOSE -> {
                UUID source = ids.entrySet().stream().filter(e -> e.getValue() == arg).map(Map.Entry::getKey).findFirst().orElse(null);
                Contact c = source == null ? null : contacts.get(source);
                if (c != null && c.kind.target()) pick(source.equals(chosen) ? null : source);
            }
            case FRIEND -> {
                if (chosen == null) return;
                if (!friends.remove(chosen)) {
                    friends.add(chosen);
                    pick(null);
                }
            }
            case STATION -> {
                if (arg < 0 || arg >= shown.size()) return;
                if (shown.get(arg) instanceof RadarBlockEntity radar) radar.turnOn(!radar.on());
                if (shown.get(arg) instanceof SonarBlockEntity sonar) sonar.ping();
                return;
            }
            case FIRE -> {
                triggerUntil = level.getGameTime() + PULL;
                return;
            }
            case PINGING -> {
                if (arg >= 0 && arg < shown.size() && shown.get(arg) instanceof SonarBlockEntity sonar) sonar.auto(!sonar.auto());
                return;
            }
        }
        changed();
        show((ServerLevel) level);
    }

    @Override
    public void remove() {
        release();
        port.remove(level);
        super.remove();
    }

    @Override
    public void invalidate() {
        port.remove(level);
        super.invalidate();
    }

    // --- saved ---

    private static long[] packed(Collection<BlockPos> links) {
        return links.stream().mapToLong(BlockPos::asLong).toArray();
    }

    private static void unpack(Set<BlockPos> links, CompoundTag tag, String name) {
        links.clear();
        for (long pos : tag.getLongArray(name)) links.add(BlockPos.of(pos));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putLongArray("sensors", packed(sensors));
        tag.putLongArray("guns", packed(guns));
        tag.putIntArray("screen", new int[]{cellX, cellY, wide, high});
        if (clientPacket) return;
        ListTag list = new ListTag();
        friends.forEach(f -> list.add(NbtUtils.createUUID(f)));
        tag.put("friends", list);
        if (!sensors.isEmpty() || !guns.isEmpty() || !stations().isEmpty()) tag.putLong("linkedAt", (linkedAt == null ? worldPosition : linkedAt).asLong());
        tag.putInt("zoom", zoom);
        tag.putInt("filters", filters);
        tag.putBoolean("auto", auto);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // before channels were linked to it as to a sight these were the stations
        unpack(sensors, tag, tag.contains("sensors") ? "sensors" : "stations");
        unpack(guns, tag, "guns");
        int[] screen = tag.getIntArray("screen");
        if (screen.length == 4) cell(screen[0], screen[1], Math.max(1, screen[2]), Math.max(1, screen[3]));
        if (clientPacket) return;
        friends.clear();
        for (Tag friend : tag.getList("friends", Tag.TAG_INT_ARRAY)) friends.add(NbtUtils.loadUUID(friend));
        linkedAt = tag.contains("linkedAt") ? BlockPos.of(tag.getLong("linkedAt")) : null;
        zoom = tag.contains("zoom") ? Math.clamp(tag.getInt("zoom"), FITTED, RANGES.length - 1) : FITTED;
        filters = tag.contains("filters") ? tag.getInt("filters") : Filter.ALL;
        auto = tag.getBoolean("auto");
    }

    /** For a schematic: the positions after placing. */
    public static void remapLinks(CompoundTag tag, LinkRemap map) {
        tag.remove("linkedAt");
        if (!tag.contains("sensors")) {
            tag.putLongArray("sensors", tag.getLongArray("stations"));
            tag.remove("stations");
        }
        SightBlockEntity.remapLinks(tag, map);
        for (String name : new String[]{"sensors", "guns"}) {
            tag.putLongArray(name, Arrays.stream(tag.getLongArray(name)).mapToObj(map::map).filter(Objects::nonNull).mapToLong(Long::longValue).toArray());
        }
    }
}
