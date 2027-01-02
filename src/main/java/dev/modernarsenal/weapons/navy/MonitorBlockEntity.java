package dev.modernarsenal.weapons.navy;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.optics.SightSystem;
import dev.modernarsenal.optics.block.LinkRemap;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.Readiness;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.SightKeys;
import dev.modernarsenal.optics.bus.PortRegistration;
import dev.modernarsenal.optics.laser.LaserReceiverBlockEntity;
import dev.modernarsenal.optics.laser.Lasers;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import java.util.OptionalInt;
import dev.modernarsenal.MAConfig;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * One picture of everything the stations of a vehicle see. Monitors side by side are one screen: its lower left block
 * is the main one and does all the work. It shows what the linked stations see, and it is a sight: channels are linked to it
 * with their bearings and weapons as to one, and the target chosen on it is the point they are laid on. A channel
 * that has a sight of its own can be linked besides, and follows the target while nobody looks through it.
 */
public final class MonitorBlockEntity extends SightBlockEntity {

    /** What a mark is, in the order of danger. */
    public enum Kind {
        HELD(Filter.SIGNALS), TORPEDO(Filter.UNDERWATER), BEAM(Filter.SIGNALS), LASER(Filter.SIGNALS), PING(Filter.UNDERWATER), TRACK(Filter.SIGNALS), SUBMARINE(Filter.UNDERWATER),
        AIR(Filter.AIR), SHIP(Filter.UNDERWATER), GROUND(Filter.SURFACE), FOUND(Filter.SURFACE), SEARCH(Filter.SIGNALS), OWN_TORPEDO(Filter.UNDERWATER);

        final Filter filter;

        Kind(Filter filter) {
            this.filter = filter;
        }

        /** A threat to this very vehicle is never hidden. */
        private boolean shown(int filters) {
            return this == HELD || this == TORPEDO || this == BEAM || this == LASER || filter.in(filters) || this == FOUND && Filter.AIR.in(filters);
        }

        public boolean target() {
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
                case AIR, SURFACE -> radar(stations);
                // ships and what is under them
                case UNDERWATER -> radar(stations) || stations.contains(MonitorView.Station.SONAR);
                case SIGNALS -> stations.contains(MonitorView.Station.WARNER);
            };
        }

        private static boolean radar(Collection<MonitorView.Station> stations) {
            return stations.contains(MonitorView.Station.SEARCH) || stations.contains(MonitorView.Station.TRACK);
        }
    }

    /** {@code at} is null for a direction alone. */
    record Contact(UUID source, Kind kind, Vec3 way, Vec3 at, Vec3 velocity, double depth, double strength, int age) {}

    /** The pauses of a battery a touch goes round, ticks. */
    private static final int[] PAUSES = {0, 5, 10, 20, 40};
    /** Blocks to the edge of the scope. */
    private static final int[] RANGES = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    /** The widest scale of the map alone, and how many warm things are shown. */
    private static final int MAP_WIDEST = 6, MOST_HOT = 64, MOST_CELLS = 4096, PANNED = 500;
    private static final int USUAL = 5, SONAR = 4, CLOSEST_FIT = 2, FITTED = -1;
    private static final int PICTURE = 5, FORGET = 200, PULL = 8;
    /** Chunks of land painted a tick, while someone looks at the picture and while nobody does; pieces of the map sent at once. */
    private static final int CHUNKS = 48, CHUNKS_UNSEEN = 12, TILES = 1024;
    public static final int MOST_LINKS = 16;
    /** What lases from closer than this to another is the same one, seen by two receivers. */
    private static final double SAME_LASER = Math.cos(Math.toRadians(15));
    private static final long LASER_IDS = 0x6c61736572L;

    private final PortRegistration port = new PortRegistration();

    // kept by the main block
    private final Set<BlockPos> sensors = new LinkedHashSet<>();
    private final Set<UUID> friends = new LinkedHashSet<>();
    private int zoom = FITTED, filters = Filter.ALL;
    private boolean auto, mapped = true;
    /** Where this block stood when its links were saved. */
    private BlockPos linkedAt;

    // this block's place on the screen
    private int cellX, cellY, wide = 1, high = 1;
    private boolean unsettled = true;
    private int poseSeen;

    private final Map<UUID, Integer> ids = new HashMap<>();
    private List<Sensor> shown = List.of();
    private List<LaserReceiverBlockEntity> receivers = List.of();
    private Map<UUID, Contact> contacts = new LinkedHashMap<>();
    private int counter, fitted = USUAL;
    private UUID chosen;
    private long chosenSeen;
    private boolean triggerHeld;
    private long triggerUntil = Long.MIN_VALUE;
    /** The map's own file, and what is in it; taken up when first wanted. */
    private UUID map = UUID.randomUUID();
    private Terrain terrain;
    /** Those who look through binoculars linked here, and when they last said so. */
    private final Map<ServerPlayer, Scout> scouts = new HashMap<>();

    private record Scout(Vec3 look, long at) {}

    private static final int SCOUT_TICKS = 15;

    public void scout(ServerPlayer player, Vec3 look) {
        scouts.put(player, new Scout(look, player.level().getGameTime()));
    }
    /** The guns are laid on what binoculars linked here range to, as on a point touched; null lets it go. */
    public void mark(Vec3 at) {
        if (at != null) {
            pick(null);
            channels().filter(channel -> !channel.manned()).forEach(OpticsModuleBlockEntity::clearDesignation);
        }
        point = at;
    }

    /** A point of the land the guns are laid on, null for none. */
    private Vec3 point;
    /** Up to which change of the map each viewer has it. */
    private final Map<ServerPlayer, Integer> told = new HashMap<>();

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

    /** One screen is of monitors turned and moved alike. */
    boolean alignedWith(MonitorBlockEntity other) {
        return facing() == other.facing() && Math.abs(turn().dot(other.turn())) > 0.9999f
                && offsetX() == other.offsetX() && offsetY() == other.offsetY() && offsetZ() == other.offsetZ();
    }

    /** Whether the next one that way lies in the same plane: a screen leant back grows sideways, one swung aside grows up. */
    boolean flatTowards(Direction side) {
        Vector3f way = side.step();
        return turn().transform(new Vector3f(way)).dot(way) > 0.9999f;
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
        boolean set = other.zoom != FITTED || other.filters != Filter.ALL || other.auto || !other.mapped;
        if (!set && other.sensors.isEmpty() && other.stations().isEmpty() && other.friends.isEmpty()) return false;
        other.follow();
        follow();
        sensors.addAll(other.sensors);
        if (!other.stations().isEmpty()) adopt(other);
        friends.addAll(other.friends);
        if (set && zoom == FITTED && filters == Filter.ALL && !auto && mapped) {
            zoom = other.zoom;
            filters = other.filters;
            auto = other.auto;
            mapped = other.mapped;
        }
        other.sensors.clear();
        other.friends.clear();
        other.zoom = FITTED;
        other.filters = Filter.ALL;
        other.auto = false;
        other.mapped = true;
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

    /** True when it is linked now, false when it was and is not. */
    public boolean toggleSensor(BlockPos pos) {
        boolean linked = !sensors.remove(pos) && sensors.size() < MOST_LINKS && sensors.add(pos.immutable());
        changed();
        return linked;
    }

    @Override
    public void clear() {
        sensors.clear();
        super.clear();
    }

    /** A vehicle put together or taken apart carries its blocks elsewhere: links to those carried along go with the monitor. */
    private void follow() {
        BlockPos from = linkedAt;
        linkedAt = worldPosition;
        if (from == null || from.equals(worldPosition)) return;
        BlockPos way = worldPosition.subtract(from);
        List<BlockPos> moved = sensors.stream().map(pos -> level.getBlockEntity(pos.offset(way)) instanceof Sensor ? pos.offset(way) : pos).toList();
        sensors.clear();
        sensors.addAll(moved);
        carryLinks(pos -> level.getBlockEntity(pos.offset(way)) != null
                || level.getBlockState(pos).isAir() && !level.getBlockState(pos.offset(way)).isAir() ? pos.offset(way) : pos);
        changed();
    }

    /** The linked ones that are there. */
    private List<Sensor> find(ServerLevel level) {
        handOver();
        if (sensors.removeIf(pos -> level.isLoaded(pos) && !(level.getBlockEntity(pos) instanceof Sensor))) changed();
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
            receivers = stations().stream().flatMap(s -> linked(s, LinkType.LASER_RECEIVER).stream()).distinct().filter(level::isLoaded)
                    .map(pos -> level.getBlockEntity(pos) instanceof LaserReceiverBlockEntity r ? r : null).filter(Objects::nonNull).toList();
            gather(level.getGameTime());
            choose(level.getGameTime());
            show(level);
        }
        Sensor.Fix target = aimed();
        if (target != null) {
            Order order = new Order(target.at(), target.velocity(), target.tracked(), triggerHeld || level.getGameTime() < triggerUntil);
            channels().forEach(channel -> channel.order(worldPosition, order));
        }
        survey(level);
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
        if (base != null) return base.inWorld();
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        Vec3 at = Vec3.atCenterOf(worldPosition);
        return body == null ? at : body.logicalPose().transformPosition(at);
    }

    /** The channels are its cameras: the land in front of their lenses goes on the map. */
    private void survey(ServerLevel level) {
        if (!mapped || stations().isEmpty()) return;
        scouts.entrySet().removeIf(s -> s.getKey().isRemoved() || level.getGameTime() - s.getValue().at() > SCOUT_TICKS);
        // binoculars go first: the map grows around whoever looks
        List<Lens> cameras = new ArrayList<>();
        scouts.forEach((player, scout) -> cameras.add(new Lens(player.getEyePosition(), scout.look(), Terrain.DAY, "", "", false)));
        cameras.addAll(cameras());
        boolean watched = !told.isEmpty() || !scouts.isEmpty();
        if (!cameras.isEmpty()) terrain(level).look(level, cameras, watched ? CHUNKS : CHUNKS_UNSEEN, MAConfig.MAP_RANGE.get(), watched);
    }

    private Terrain terrain(ServerLevel level) {
        if (terrain == null) {
            terrain = Terrain.of(level, map);
            // a monitor that never had a map is saved with its new one
            setChanged();
        }
        return terrain;
    }

    private List<Lens> cameras() {
        return channels().map(c -> new Lens(c.eyeInWorld(), c.lookInWorld(),
                (c.thermalOnly() ? 0 : Terrain.DAY) | (c.hasThermal() ? Terrain.THERMAL : 0),
                c.thermalOnly() ? "" : SightKeys.of(c, false), c.hasThermal() ? SightKeys.of(c, true) : "",
                !c.thermalOnly() && c.reticle(false).television())).toList();
    }

    /** Living things and vehicles before the thermal channels. */
    private List<MonitorView.Ground.Hot> warm(ServerLevel level, Vec3 centre) {
        List<Lens> thermal = cameras().stream().filter(c -> (c.sight() & Terrain.THERMAL) != 0).toList();
        List<MonitorView.Ground.Hot> warm = new ArrayList<>();
        if (!mapped || thermal.isEmpty()) return warm;
        // past the scale: the picture may be dragged off the own vehicle
        double range = Math.min(Math.max(2 * RANGES[range()], PANNED), MAConfig.MAP_RANGE.get());
        SubLevel body = Sable.HELPER.getContaining(level, worldPosition);
        UUID own = body == null ? null : body.getUniqueId();
        int cells = MOST_CELLS;
        for (RadarTargets.Target target : RadarTargets.all(level)) {
            Lens by = Hulls.joined(target.body(), own) ? null : seenBy(warm, thermal, centre, target.at(), range);
            if (by == null) continue;
            Silhouette shape = Silhouette.of(target.body(), target.at(), level.getGameTime(), Math.min(cells, MOST_CELLS / 4));
            cells -= shape.cells().length / 2;
            warm.add(hot(by, centre, target.at(), (float) Math.max(target.box().getXsize(), target.box().getZsize()), shape.dot(), shape.cells()));
        }
        level.getEntitiesOfClass(LivingEntity.class, new AABB(centre, centre).inflate(range, level.getHeight(), range), LivingEntity::isAlive)
                // the nearest first, should there be more than are told
                .stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(centre)))
                .forEach(e -> {
                    Lens by = seenBy(warm, thermal, centre, e.position(), range);
                    if (by != null) warm.add(hot(by, centre, e.position(), e.getBbWidth(), 0, new short[0]));
                });
        return warm;
    }

    /** The thermal channel a warm thing is shown by, null when it is not shown. */
    private static Lens seenBy(List<MonitorView.Ground.Hot> out, List<Lens> thermal, Vec3 centre, Vec3 at, double range) {
        boolean near = out.size() < MOST_HOT && Math.hypot(at.x - centre.x, at.z - centre.z) <= range;
        return near ? Lens.best(thermal, Terrain.THERMAL, at.x, at.z) : null;
    }

    private static MonitorView.Ground.Hot hot(Lens by, Vec3 centre, Vec3 at, float size, int dot, short[] shape) {
        return new MonitorView.Ground.Hot((float) (at.x - centre.x), (float) (at.z - centre.z), size, by.heat(), dot, shape);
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
        return shown.stream().anyMatch(s -> s instanceof RadarBlockEntity) ? RANGES.length - 1 : mapped && level instanceof ServerLevel server && (!stations().isEmpty() || !terrain(server).empty()) ? MAP_WIDEST : SONAR;
    }

    /** One contact for each vehicle, from the station that knows the most of it. */
    private void gather(long now) {
        Map<UUID, Contact> found = new LinkedHashMap<>();
        List<Contact> all = new ArrayList<>();
        shown.forEach(s -> s.report(all::add, now));
        lasers(all, now);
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
        while (fitted > CLOSEST_FIT && farthest < 0.4 * RANGES[fitted]) fitted--;
    }

    /** A direction to whatever lases the vehicle, a missile's beam first. */
    private void lasers(List<Contact> out, long now) {
        List<Vec3> known = new ArrayList<>();
        receivers.stream().flatMap(r -> r.contact().stream())
                .sorted(Comparator.comparing(LaserReceiverBlockEntity.Contact::kind).reversed().thenComparingInt(LaserReceiverBlockEntity.Contact::id)).forEach(c -> {
                    Vec3 way = c.source().subtract(centre()).normalize();
                    if (known.stream().anyMatch(k -> k.dot(way) > SAME_LASER)) return;
                    known.add(way);
                    int age = (int) (now - c.tick());
                    out.add(new Contact(new UUID(LASER_IDS, c.id()), c.kind() == Lasers.Kind.MISSILE ? Kind.BEAM : Kind.LASER, way, null, null, -1,
                            1 - 0.7 * age / LaserReceiverBlockEntity.HOLD, age));
                });
    }

    /** The channels with laser receivers; each turns onto a laser or not. */
    private Stream<OpticsModuleBlockEntity> warned() {
        return channels().filter(c -> !c.parts(LinkType.LASER_RECEIVER).isEmpty());
    }

    private boolean aligns() {
        return warned().anyMatch(c -> c.system(SightSystem.AUTOALIGN));
    }

    private void show(ServerLevel level) {
        MonitorView view = null;
        told.keySet().retainAll(level.players());
        for (ServerPlayer player : level.players()) {
            if (!seenBy(player)) {
                told.remove(player);
                continue;
            }
            if (view == null) {
                view = view();
                channels().filter(OpticsModuleBlockEntity::hasLoaders).forEach(OpticsModuleBlockEntity::watchLoader);
            }
            PacketDistributor.sendToPlayer(player, view);
            told.putIfAbsent(player, 0);
            MonitorTerrain news = mapped ? terrain((ServerLevel) level).since(worldPosition, told.get(player), TILES) : null;
            if (news == null) continue;
            PacketDistributor.sendToPlayer(player, news);
            told.put(player, news.change());
        }
    }

    /** To someone with a tablet, who may have been out of sight until now. */
    void show(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, view());
    }

    /** Whoever is near, and the holders of its tablets. */
    boolean seenBy(Player player) {
        return LoaderPacket.near(player, worldPosition) || TabletItem.shows(player, this);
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
        List<MonitorView.Source> sources = new ArrayList<>(shown.stream().map(s -> s.source(heading)).toList());
        if (!receivers.isEmpty()) sources.add(new MonitorView.Source(MonitorView.Station.LASER, true, 0, 0, aligns(), null));
        return new MonitorView(worldPosition, (float) heading, RANGES[range()], zoom == FITTED, filters, auto, (int) channels().filter(OpticsModuleBlockEntity::busy).count(), ready(),
                channels().filter(OpticsModuleBlockEntity::armed).map(OpticsModuleBlockEntity::awaits).filter(Objects::nonNull).findFirst().orElse(null),
                chosen == null ? 0 : ids.getOrDefault(chosen, 0), new MonitorView.Ground(centre.x, centre.z, !stations().isEmpty() || !terrain((ServerLevel) level).empty(), mapped,
                        point != null,
                        point == null ? 0 : Mth.floor(point.x), point == null ? 0 : Mth.floor(point.z), mapped ? Lens.channels(cameras()) : List.of(), warm((ServerLevel) level, centre)), arms(), sources, marks);
    }

    private List<MonitorView.Arms> arms() {
        List<MonitorView.Arms> all = new ArrayList<>();
        for (int i = 0; i < stations().size(); i++) {
            OpticsModuleBlockEntity channel = stations().get(i).settings(level).orElse(null);
            if (channel == null) continue;
            List<BlockPos> weapons = channel.weapons();
            List<MonitorView.Weapon> shown = new ArrayList<>();
            int cannons = 0;
            for (int w = 0; w < weapons.size(); w++) {
                boolean cannon = channel.cannon(w) >= 0;
                if (cannon) cannons++;
                String block = level.isLoaded(weapons.get(w)) ? level.getBlockState(weapons.get(w)).getBlock().getDescriptionId() : "";
                boolean along = channel.firesAlong(w);
                shown.add(new MonitorView.Weapon(channel.weaponName(w), block, channel.launcherRounds(w), along || channel.fires(w),
                        cannon ? MonitorView.Role.CANNON : along ? MonitorView.Role.ALONG : MonitorView.Role.OTHER, channel.readiness(w), channel.reach(w)));
            }
            if (channel.ownGun().isPresent()) {
                shown.add(new MonitorView.Weapon("", channel.getBlockState().getBlock().getDescriptionId(), -1, true, MonitorView.Role.BUILT_IN, channel.ownReadiness(), 0));
            }
            all.add(new MonitorView.Arms(i, channel.getBlockPos(), channel.title(), channel.armed(), channel.battery(), cannons > 1, channel.busy(), channel.drives(), channel.batteryInterval(), shown));
        }
        return all;
    }

    /** The channel in this place, null while a gunner has it: then its weapons are his. */
    private OpticsModuleBlockEntity free(int place) {
        return place < 0 || place >= stations().size() ? null : stations().get(place).settings(level).filter(c -> !c.busy()).orElse(null);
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
        if (!auto || point != null || contacts.containsKey(chosen)) return;
        Vec3 centre = centre();
        contacts.values().stream().filter(c -> c.at != null && c.kind.target() && !friends.contains(c.source))
                .min(Comparator.comparingDouble(c -> c.at.distanceToSqr(centre))).ifPresent(c -> pick(c.source));
    }

    private void pick(UUID source) {
        chosen = source;
        if (source != null) point = null;
        chosenSeen = level.getGameTime();
        for (Sensor s : shown) if (s instanceof RadarBlockEntity radar) radar.choose(source);
        // the latest word counts: a point set with binoculars before it is let go
        if (source != null) channels().filter(channel -> !channel.manned()).forEach(OpticsModuleBlockEntity::clearDesignation);
    }

    /** The channels that follow its target; those that have a sight as well get it through the sight. */
    private Stream<OpticsModuleBlockEntity> channels() {
        return stations().stream().flatMap(s -> s.settings(level).stream());
    }

    @Override
    protected boolean standsIn() {
        return true;
    }

    /** The target as a tracking radar has it, else where it was last found: then the guns only turn there. */
    private Sensor.Fix aimed() {
        // a point of the land stands still and is known as it is
        if (point != null) return new Sensor.Fix(point, Vec3.ZERO, true);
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

    /** How many weapons can fire now. */
    int ready() {
        return channels().filter(OpticsModuleBlockEntity::armed)
                .mapToInt(c -> (int) IntStream.range(0, c.weapons().size()).filter(w -> c.readiness(w) == Readiness.READY).count()
                        + (c.ownReadiness() == Readiness.READY ? 1 : 0)).sum();
    }

    /** From the bus. */
    void trigger(boolean held) {
        triggerHeld = held;
    }

    /**
     * What stands highest at a point of the map: a ray from the sky, as binoculars range, so a vehicle or a roof is hit
     * and not the land drawn under it. The map's own height where the ray finds nothing; null where neither knows.
     */
    private Vec3 ground(ServerLevel level, double x, double z) {
        SubLevel own = Sable.HELPER.getContaining(level, worldPosition);
        FireControl.takeReading();
        FireControl.Hit hit = FireControl.cast(level, new Vec3(x, level.getMaxBuildHeight() + 64, z), new Vec3(0, -1, 0),
                own == null ? List.of() : SubLevelHelper.getConnectedChain(own));
        FireControl.takeReading();
        Vec3 at = hit == null ? null : hit.at(level);
        if (at != null) return at;
        OptionalInt height = terrain(level).height(Mth.floor(x), Mth.floor(z));
        return height.isEmpty() ? null : new Vec3(x, height.getAsInt() + 1, z);
    }

    /** A touch of the screen. */
    void act(MonitorAsk.Act act, int arg, int far) {
        switch (act) {
            case ZOOM -> zoom = arg == 0 ? FITTED : Math.clamp(range() + arg, 0, widest());
            case FILTER -> filters ^= 1 << Math.clamp(arg, 0, Filter.values().length - 1);
            case AUTO -> auto = !auto;
            case MAP -> mapped = !mapped;
            case WIPE -> terrain((ServerLevel) level).wipe();
            case MARK -> {
                Vec3 found = ground((ServerLevel) level, arg + 0.5, far + 0.5);
                if (found == null) return;
                mark(found);
            }
            case UNMARK -> point = null;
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
                if (arg == shown.size()) {
                    boolean on = !aligns();
                    warned().forEach(c -> c.switchGroup(SightSystem.AUTOALIGN, on));
                    break;
                }
                if (arg < 0 || arg > shown.size()) return;
                if (shown.get(arg) instanceof RadarBlockEntity radar) radar.turnOn(!radar.switched());
                if (shown.get(arg) instanceof SonarBlockEntity sonar) sonar.ping();
                return;
            }
            case FIRE -> {
                triggerUntil = level.getGameTime() + PULL;
                return;
            }
            case WEAPON -> {
                OpticsModuleBlockEntity channel = free(arg / MonitorAsk.WEAPONS);
                int weapon = arg % MonitorAsk.WEAPONS;
                if (channel == null || weapon < 0 || weapon > channel.weapons().size()) return;
                // past the list comes the gun the channel is built into
                if (weapon == channel.weapons().size()) channel.setArmed(!channel.armed());
                else if (channel.battery() && channel.cannon(weapon) >= 0) channel.toggleInBattery(weapon);
                else if (channel.fires(weapon)) channel.setArmed(!channel.armed());
                else {
                    channel.setWeapon(weapon);
                    channel.setArmed(true);
                }
            }
            case BATTERY -> {
                OpticsModuleBlockEntity channel = free(arg);
                if (channel == null) return;
                channel.setBattery(!channel.battery());
            }
            case ARM -> {
                OpticsModuleBlockEntity channel = free(arg);
                if (channel == null) return;
                channel.setArmed(!channel.armed());
            }
            case DRIVE -> {
                OpticsModuleBlockEntity channel = free(arg);
                if (channel == null) return;
                channel.setDrives(!channel.drives());
            }
            case INTERVAL -> {
                OpticsModuleBlockEntity channel = free(arg);
                if (channel == null) return;
                channel.setBatteryInterval(IntStream.of(PAUSES).filter(ticks -> ticks > channel.batteryInterval()).findFirst().orElse(0));
            }
            case ROUND -> {
                OpticsModuleBlockEntity channel = free(arg / MonitorAsk.WEAPONS);
                if (channel != null) channel.askRound(arg % MonitorAsk.WEAPONS);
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
        tag.putIntArray("screen", new int[]{cellX, cellY, wide, high});
        if (clientPacket) return;
        ListTag list = new ListTag();
        friends.forEach(f -> list.add(NbtUtils.createUUID(f)));
        tag.put("friends", list);
        if (!sensors.isEmpty() || !stations().isEmpty()) tag.putLong("linkedAt", (linkedAt == null ? worldPosition : linkedAt).asLong());
        tag.putInt("reach", zoom == FITTED ? 0 : RANGES[zoom]);
        tag.putInt("filters", filters);
        tag.putBoolean("auto", auto);
        tag.putBoolean("mapped", mapped);
        tag.putUUID("map", map);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // before channels were linked to it as to a sight these were the stations
        unpack(sensors, tag, tag.contains("sensors") ? "sensors" : "stations");
        // 0.55.0 to 0.60.1: channels of other sights, linked apart
        for (long pos : tag.getLongArray("guns")) restore(BlockPos.of(pos));
        int[] screen = tag.getIntArray("screen");
        if (screen.length == 4) cell(screen[0], screen[1], Math.max(1, screen[2]), Math.max(1, screen[3]));
        if (clientPacket) return;
        friends.clear();
        for (Tag friend : tag.getList("friends", Tag.TAG_INT_ARRAY)) friends.add(NbtUtils.loadUUID(friend));
        linkedAt = tag.contains("linkedAt") ? BlockPos.of(tag.getLong("linkedAt")) : null;
        zoom = Math.max(FITTED, Arrays.binarySearch(RANGES, tag.getInt("reach")));
        filters = tag.contains("filters") ? tag.getInt("filters") : Filter.ALL;
        auto = tag.getBoolean("auto");
        mapped = !tag.contains("mapped") || tag.getBoolean("mapped");
        if (tag.hasUUID("map")) map = tag.getUUID("map");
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
