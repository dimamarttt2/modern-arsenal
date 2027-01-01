package dev.modernarsenal.weapons.navy;

import com.verr1.synaxis.foundation.ui.SynaxisUiText;
import com.verr1.synaxis.foundation.ui.UiSchema;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.optics.block.LinkRemap;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.fcs.Guidance;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One picture of everything the stations of a vehicle see. Monitors side by side are one screen: its lower left block
 * is the main one and does all the work. It shows what the linked stations see; the target chosen on it is what the
 * linked optics channels are laid on, and guns without a channel.
 */
public final class MonitorBlockEntity extends OffsetBlockEntity {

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
    private final Set<BlockPos> stations = new LinkedHashSet<>(), guns = new LinkedHashSet<>();
    /** Guns it lays itself, by weapon. */
    private final Map<BlockPos, RadarGun> arms = new LinkedHashMap<>();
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
    private List<Station> shown = List.of();
    private Map<UUID, Contact> contacts = new LinkedHashMap<>();
    private int counter, fitted = USUAL;
    private UUID chosen;
    private long chosenSeen;
    private boolean laying;
    private boolean triggerHeld;
    private long triggerUntil = Long.MIN_VALUE;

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
        if (!set && other.stations.isEmpty() && other.guns.isEmpty() && other.arms.isEmpty() && other.friends.isEmpty()) return false;
        other.follow();
        follow();
        stations.addAll(other.stations);
        guns.addAll(other.guns);
        for (RadarGun gun : other.arms.values()) {
            RadarGun own = arms.computeIfAbsent(gun.weapon(), pos -> new RadarGun(pos, this::setChanged));
            own.bearings().addAll(gun.bearings());
        }
        other.releaseArms();
        friends.addAll(other.friends);
        if (set && zoom == FITTED && filters == Filter.ALL && !auto) {
            zoom = other.zoom;
            filters = other.filters;
            auto = other.auto;
        }
        other.stations.clear();
        other.guns.clear();
        other.arms.clear();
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

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel) sendData();
    }

    // --- links ---

    public Collection<BlockPos> stations() {
        return stations;
    }

    public Collection<BlockPos> guns() {
        return guns;
    }

    /** True when it is linked now, false when it was and is not. */
    public boolean toggleStation(BlockPos pos) {
        return toggle(stations, pos);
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

    public Collection<BlockPos> arms() {
        return arms.keySet();
    }

    public Collection<BlockPos> bearings(BlockPos weapon) {
        RadarGun gun = arms.get(weapon);
        return gun == null ? List.of() : gun.bearings();
    }

    /** Links a weapon to be laid without a channel, or unlinks it; true when it is linked now. */
    public boolean toggleArm(BlockPos weapon) {
        RadarGun gun = arms.remove(weapon);
        if (gun != null) gun.release((ServerLevel) level, operator());
        else if (arms.size() < MOST_LINKS) arms.put(weapon.immutable(), new RadarGun(weapon, this::setChanged));
        changed();
        return arms.containsKey(weapon);
    }

    /** True when the bearing turns the weapon now. */
    public boolean toggleBearing(BlockPos weapon, BlockPos bearing) {
        boolean linked = arms.get(weapon).toggle((ServerLevel) level, bearing);
        changed();
        return linked;
    }

    /** Whether the weapon turns without bearings. */
    public boolean selfLaid(BlockPos weapon) {
        return arms.get(weapon).selfLaid(level);
    }

    public static boolean isWeapon(ServerLevel level, BlockPos pos) {
        return RadarGun.accepts(level, pos);
    }

    private void releaseArms() {
        if (level instanceof ServerLevel server) arms.values().forEach(gun -> gun.release(server, operator()));
    }

    /** Who holds the machine guns it lays. */
    private UUID operator() {
        return new UUID(0x6d6f6e69746f72L, worldPosition.asLong());
    }

    public void clearLinks() {
        release();
        releaseArms();
        stations.clear();
        guns.clear();
        arms.clear();
        changed();
    }

    /** A vehicle put together or taken apart carries its blocks elsewhere: links to those carried along go with the monitor. */
    private void follow() {
        BlockPos from = linkedAt;
        linkedAt = worldPosition;
        if (from == null || from.equals(worldPosition)) return;
        BlockPos way = worldPosition.subtract(from);
        carry(stations, way, Station.class);
        carry(guns, way, OpticsModuleBlockEntity.class);
        List<RadarGun> carried = List.copyOf(arms.values());
        arms.clear();
        for (RadarGun gun : carried) {
            gun.carry(pos -> level.getBlockEntity(pos.offset(way)) != null ? pos.offset(way) : pos);
            arms.put(gun.weapon(), gun);
        }
        changed();
    }

    private void carry(Set<BlockPos> links, BlockPos way, Class<?> kind) {
        List<BlockPos> moved = links.stream().map(pos -> kind.isInstance(level.getBlockEntity(pos.offset(way))) ? pos.offset(way) : pos).toList();
        links.clear();
        links.addAll(moved);
    }

    /** The linked ones that are there. */
    private List<Station> find(ServerLevel level) {
        follow();
        if (stations.removeIf(pos -> level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof Station))
                | guns.removeIf(pos -> level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof OpticsModuleBlockEntity))
                | arms.values().removeIf(gun -> !gun.prune(level))) changed();
        return stations.stream().filter(level::isLoaded).map(pos -> level.getBlockEntity(pos) instanceof Station s ? s : null)
                .filter(Objects::nonNull).toList();
    }

    List<Station> shown() {
        return shown;
    }

    // --- the picture ---

    @Override
    protected void serverTick() {
        super.serverTick();
        ServerLevel level = (ServerLevel) this.level;
        int pose = pose();
        if (unsettled || pose != poseSeen) {
            if (pose != poseSeen) leaveNeighbours();
            poseSeen = pose;
            MonitorPanel.refresh(level, this);
        }
        if (!first()) {
            layArms(level);
            port.remove(level);
            return;
        }
        if ((level.getGameTime() + worldPosition.asLong()) % PICTURE == 0) {
            shown = find(level);
            gather(level.getGameTime());
            choose(level.getGameTime());
            lay();
            show(level);
        }
        layArms(level);
        port.tick(level, new MonitorPort(this, port.endpoint()));
    }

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
    private Station base() {
        return shown.stream().filter(s -> !(s instanceof RadarBlockEntity radar && radar.tracks())).findFirst()
                .orElse(shown.isEmpty() ? null : shown.getFirst());
    }

    /** Where the bow is on the picture, degrees clockwise from north; without a station, where its viewer looks. */
    double heading() {
        Station base = base();
        if (base != null) return base.heading();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        Vec3 way = Vec3.atLowerCornerOf(facing().getNormal());
        return Station.bearing(body == null ? way : body.logicalPose().transformNormal(way));
    }

    Vec3 centre() {
        Station base = base();
        return base == null ? Vec3.atCenterOf(worldPosition) : base.inWorld();
    }

    double azimuth(Contact c) {
        return Math.IEEEremainder(Station.bearing(c.at == null ? c.way : c.at.subtract(centre())) - heading(), 360);
    }

    /** One without a key here hides nothing. */
    private int filters() {
        List<MonitorView.Station> sorts = shown.stream().map(Station::sort).toList();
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
        return new MonitorView(worldPosition, (float) heading, RANGES[range()], zoom == FITTED, filters, auto, guns.size() + arms.size(), arms.size(), ready(),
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
        for (Station s : shown) if (s instanceof RadarBlockEntity radar) radar.choose(source);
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

    /** Every tick, for the lead: the guns without a channel. */
    private void layArms(ServerLevel level) {
        if (arms.isEmpty()) return;
        RadarGun.Target target = aimed();
        boolean trigger = triggerHeld || level.getGameTime() < triggerUntil;
        Set<BlockPos> driven = new HashSet<>();
        if (target != null && arms.values().stream().anyMatch(gun -> gun.launches(level))) {
            Guidance.publishTarget(level, worldPosition, target.at(), target.velocity().scale(1 / 20.0));
        }
        for (RadarGun gun : arms.values()) gun.tick(level, worldPosition, operator(), target, trigger, driven);
    }

    /** The target as a tracking radar has it, else where it was last found: then the guns only turn there. */
    private RadarGun.Target aimed() {
        Contact c = target();
        if (c == null || c.at == null || friends.contains(chosen)) return null;
        RadarGun.Target known = null;
        for (Station s : shown) {
            RadarGun.Target held = s.isRemoved() ? null : s.held(chosen);
            if (held != null && held.tracked()) return held;
            if (held != null) known = held;
        }
        return known != null ? known : new RadarGun.Target(c.at, Vec3.ZERO, false);
    }

    int ready() {
        return (int) arms.values().stream().filter(RadarGun::ready).count();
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
        releaseArms();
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
        tag.putLongArray("stations", packed(stations));
        tag.putLongArray("guns", packed(guns));
        ListTag own = new ListTag();
        arms.values().forEach(gun -> own.add(gun.save(clientPacket)));
        tag.put("arms", own);
        tag.putIntArray("screen", new int[]{cellX, cellY, wide, high});
        if (clientPacket) return;
        ListTag list = new ListTag();
        friends.forEach(f -> list.add(NbtUtils.createUUID(f)));
        tag.put("friends", list);
        if (!stations.isEmpty() || !guns.isEmpty() || !arms.isEmpty()) tag.putLong("linkedAt", (linkedAt == null ? worldPosition : linkedAt).asLong());
        tag.putInt("zoom", zoom);
        tag.putInt("filters", filters);
        tag.putBoolean("auto", auto);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        unpack(stations, tag, "stations");
        unpack(guns, tag, "guns");
        arms.clear();
        for (Tag raw : tag.getList("arms", Tag.TAG_COMPOUND)) {
            RadarGun gun = RadarGun.load((CompoundTag) raw, this::setChanged);
            arms.put(gun.weapon(), gun);
        }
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
        ListTag arms = tag.getList("arms", Tag.TAG_COMPOUND);
        for (int i = arms.size() - 1; i >= 0; i--) if (!RadarGun.remap(arms.getCompound(i), map)) arms.remove(i);
        for (String name : new String[]{"stations", "guns"}) {
            tag.putLongArray(name, Arrays.stream(tag.getLongArray(name)).mapToObj(map::map).filter(Objects::nonNull).mapToLong(Long::longValue).toArray());
        }
    }
}
