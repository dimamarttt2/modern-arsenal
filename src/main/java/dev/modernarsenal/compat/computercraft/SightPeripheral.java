package dev.modernarsenal.compat.computercraft;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.loader.ArmJob;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.loader.Loaders;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The sight as a CC peripheral ({@code modernarsenal_sight}): everything about every station, so a script can turn
 * the bearings itself from what the sight wants (stations with {@code drives = false} turn nothing).
 * Directions and points are in the world, angles in degrees.
 */
public final class SightPeripheral implements IPeripheral {

    private final SightBlockEntity sight;

    SightPeripheral(SightBlockEntity sight) {
        this.sight = sight;
    }

    @Override
    public String getType() {
        return "modernarsenal_sight";
    }

    @Override
    public Object getTarget() {
        return sight;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof SightPeripheral p && p.sight == sight;
    }

    /** Every station, in order: see {@link #station}. */
    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getStations() {
        List<Map<String, Object>> all = new ArrayList<>();
        List<SightBlockEntity.Station> stations = sight.stations();
        for (int i = 0; i < stations.size(); i++) all.add(station(i + 1, stations.get(i)));
        return all;
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStation(int number) throws LuaException {
        return station(number, at(number));
    }

    /** Number of the station looked through, 0 when nobody looks. */
    @LuaFunction(mainThread = true)
    public final int getActive() {
        List<SightBlockEntity.Station> stations = sight.stations();
        for (int i = 0; i < stations.size(); i++) if (stations.get(i).aim().looked()) return i + 1;
        return 0;
    }

    /** Whether the station turns its bearings itself (true) or only reports its aim (false). */
    @LuaFunction(mainThread = true)
    public final void setDrives(int number, boolean drives) throws LuaException {
        module(at(number)).orElseThrow(() -> new LuaException("module of station " + number + " is not loaded"))
                .setDrives(drives);
    }

    /** The cannon of the station the ballistics is worked out for, by its number in {@code weapons} (1-based). */
    @LuaFunction(mainThread = true)
    public final void setWeapon(int number, int weapon) throws LuaException {
        OpticsModuleBlockEntity m = module(at(number))
                .orElseThrow(() -> new LuaException("module of station " + number + " is not loaded"));
        if (weapon < 1 || weapon > m.weapons().size()) throw new LuaException("no weapon " + weapon);
        m.setWeapon(weapon - 1);
    }

    /** A number the station's linked sight shows as {@code sensor('name')}; without a value the name is forgotten. */
    @LuaFunction(mainThread = true)
    public final void setSensor(int number, String name, Optional<Double> value) throws LuaException {
        module(at(number)).orElseThrow(() -> new LuaException("module of station " + number + " is not loaded"))
                .sensor(name, value.orElse(Double.NaN));
    }

    /** The next cannon of the station for the ballistics, round the list, as C in the sight. */
    @LuaFunction(mainThread = true)
    public final void nextWeapon(int number) throws LuaException {
        module(at(number)).orElseThrow(() -> new LuaException("module of station " + number + " is not loaded"))
                .cycleWeapon();
    }

    /** The loading arms of the station's chosen weapon: the rounds in reach, the chosen one, what the arm is doing. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getLoader(int number) throws LuaException {
        return Loaders.describe(arms(number));
    }

    /** Load this round (its number, item id or name) from now on, or one of it and stop. */
    @LuaFunction(mainThread = true)
    public final void loadRound(int number, String round, Optional<Boolean> single) throws LuaException {
        List<LoaderArm> arms = arms(number);
        try {
            Loaders.load(arms, Loaders.named(arms, round), single.orElse(false), -1);
        } catch (IllegalArgumentException e) {
            throw new LuaException(e.getMessage());
        }
    }

    @LuaFunction(mainThread = true)
    public final void holdLoader(int number, boolean hold) throws LuaException {
        Loaders.hold(arms(number), hold);
    }

    /** The arms work on their own again. */
    @LuaFunction(mainThread = true)
    public final void autoLoader(int number) throws LuaException {
        Loaders.auto(arms(number));
    }

    /** The first arm takes an item at one point of the world and puts it at another; see {@link ArmJob}. */
    @LuaFunction(mainThread = true)
    public final void moveItem(int number, Map<?, ?> from, Map<?, ?> to, Optional<String> item, Optional<Integer> count) throws LuaException {
        errand(number, point(from), point(to), item, count);
    }

    /** Takes an item and holds it. */
    @LuaFunction(mainThread = true)
    public final void takeItem(int number, Map<?, ?> from, Optional<String> item, Optional<Integer> count) throws LuaException {
        errand(number, point(from), null, item, count);
    }

    /** Puts what the arm holds at a point: into the block there, or drops it in the air. */
    @LuaFunction(mainThread = true)
    public final void putItem(int number, Map<?, ?> to) throws LuaException {
        errand(number, null, point(to), Optional.empty(), Optional.empty());
    }

    /** Ends the errand. */
    @LuaFunction(mainThread = true)
    public final void freeArm(int number) throws LuaException {
        arms(number).getFirst().modernarsenal$free();
    }

    private void errand(int number, Vec3 from, Vec3 to, Optional<String> item, Optional<Integer> count) throws LuaException {
        LoaderArm arm = arms(number).getFirst();
        if (!(sight.getLevel() instanceof ServerLevel level)) return;
        BlockPos at = ((BlockEntity) arm).getBlockPos();
        try {
            arm.modernarsenal$job(new ArmJob(from == null ? null : ArmJob.place(level, at, from), to == null ? null : ArmJob.place(level, at, to),
                    item.orElse(""), Math.clamp(count.orElse(64), 1, 64)));
        } catch (IllegalArgumentException e) {
            throw new LuaException(e.getMessage());
        }
    }

    private static Vec3 point(Map<?, ?> t) throws LuaException {
        if (t.get("x") instanceof Number x && t.get("y") instanceof Number y && t.get("z") instanceof Number z) {
            return new Vec3(x.doubleValue(), y.doubleValue(), z.doubleValue());
        }
        throw new LuaException("a point is a table {x=, y=, z=}");
    }

    private List<LoaderArm> arms(int number) throws LuaException {
        OpticsModuleBlockEntity m = module(at(number))
                .orElseThrow(() -> new LuaException("module of station " + number + " is not loaded"));
        List<LoaderArm> arms = m.loaders(m.weapon());
        if (arms.isEmpty()) throw new LuaException("station " + number + " has no loading arm");
        return arms;
    }

    private SightBlockEntity.Station at(int number) throws LuaException {
        return sight.station(number - 1).orElseThrow(() -> new LuaException("no station " + number));
    }

    private Optional<OpticsModuleBlockEntity> module(SightBlockEntity.Station station) {
        return station.settings(sight.getLevel());
    }

    private Map<String, Object> station(int number, SightBlockEntity.Station station) {
        Map<String, Object> t = new HashMap<>();
        SightBlockEntity.Aim aim = station.aim();
        t.put("number", number);
        t.put("module", pos(station.module()));
        t.put("aiming", aim.aiming());
        t.put("looked", aim.looked());
        put(t, "point", aim.point());
        put(t, "target", aim.target());
        put(t, "barrel", aim.barrel());
        t.put("turret", axis(station, LinkType.TURRET_BEARING, aim.turret()));
        t.put("gun", axis(station, LinkType.GUN_BEARING, aim.gun()));
        // the cannon the ballistics is worked out for; the first linked one while the module is not loaded
        module(station).flatMap(OpticsModuleBlockEntity::selectedCannon).or(() -> station.part(LinkType.CANNON))
                .ifPresent(p -> t.put("cannon", pos(p)));
        station.part(LinkType.RESISTOR_X).ifPresent(p -> t.put("resistorX", pos(p)));
        station.part(LinkType.RESISTOR_Y).ifPresent(p -> t.put("resistorY", pos(p)));
        module(station).ifPresent(m -> {
            t.put("name", m.deviceName());
            t.put("title", m.title());
            t.put("loaded", true);
            t.put("drives", m.drives());
            t.put("group", m.gazeGroup());
            t.put("range", m.shownRange());
            t.put("ready", aim.looked() && m.ready());
            t.put("round", m.round());
            t.put("yawRate", m.rate(LinkType.TURRET_BEARING));
            t.put("pitchRate", m.rate(LinkType.GUN_BEARING));
            m.gaze().ifPresent(g -> t.put("gaze", vec(g.direction())));
            List<Map<String, Object>> weapons = new ArrayList<>();
            List<BlockPos> cannons = m.weapons();
            for (int i = 0; i < cannons.size(); i++) {
                String name = m.weaponName(i);
                weapons.add(Map.of("pos", pos(cannons.get(i)), "name", name.isEmpty() ? "Gun " + (i + 1) : name));
            }
            t.put("weapons", weapons);
            if (!cannons.isEmpty()) t.put("weapon", m.weapon() + 1);
        });
        t.putIfAbsent("loaded", false);
        return t;
    }

    /** A bearing: where it is, the joint turn that lays it, whether that turn's sign is learned, its angle now. */
    private static Map<String, Object> axis(SightBlockEntity.Station station, LinkType type, SightBlockEntity.Axis axis) {
        Map<String, Object> t = new HashMap<>();
        station.part(type).ifPresent(p -> t.put("pos", pos(p)));
        if (!Double.isNaN(axis.turn())) t.put("turn", Math.toDegrees(axis.turn()));
        if (!Double.isNaN(axis.angle())) t.put("angle", Math.toDegrees(axis.angle()));
        t.put("known", axis.known());
        return t;
    }

    private static void put(Map<String, Object> t, String key, Object v) {
        if (v instanceof Vec3 p) t.put(key, Map.of("x", p.x, "y", p.y, "z", p.z));
        else if (v instanceof Vector3f d) t.put(key, vec(d));
    }

    private static Map<String, Object> vec(Vector3f d) {
        return Map.of("x", (double) d.x, "y", (double) d.y, "z", (double) d.z);
    }

    private static Map<String, Object> pos(BlockPos p) {
        return Map.of("x", p.getX(), "y", p.getY(), "z", p.getZ());
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "SightPeripheral[%s]", sight.getBlockPos());
    }
}
