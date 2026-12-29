package dev.modernarsenal.compat.computercraft;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.modernarsenal.compat.computercraft.computer.SynaxisPeripheral;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Any cannon a mod's mount can turn ({@link Ballistics#axis}), as a peripheral ({@code modernarsenal_gun}) on the
 * Luacuit cable: the mod's own laying computer for it, the same one the sights use. A mount with a Synaxis face keeps
 * that face's type and ports, and is a {@code modernarsenal_gun} besides. Points and directions are in the
 * world, times in ticks, speeds in blocks per tick. Until the gun is loaded or has fired once every call gives
 * {@code nil} and the reason.
 */
public final class GunPeripheral implements IPeripheral {

    public static final String TYPE = "modernarsenal_gun";
    private static final String UNKNOWN = "gun not known: load it or fire once";

    private final ServerLevel level;
    private final BlockPos cannon;
    private final GunLayer layer;
    private final GunLayer.Solver solver;
    /** The mount's Synaxis face, null without one. */
    private final SynaxisPeripheral ports;

    private GunPeripheral(ServerLevel level, BlockPos cannon, SynaxisPeripheral ports) {
        this.ports = ports;
        this.level = level;
        this.cannon = cannon.immutable();
        this.layer = GunLayer.of(level, cannon);
        this.solver = layer.solver();
    }

    /** The peripheral of a mounted cannon at {@code pos}, null when there is none. */
    public static GunPeripheral at(ServerLevel level, BlockPos pos, SynaxisPeripheral ports) {
        return Ballistics.axis(level, pos) == null ? null : new GunPeripheral(level, pos, ports);
    }

    @Override
    public String getType() {
        return ports == null ? TYPE : ports.getType();
    }

    @Override
    public Set<String> getAdditionalTypes() {
        return ports == null ? Set.of() : Set.of(TYPE);
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof GunPeripheral p && p.level == level && p.cannon.equals(cannon) && p.getType().equals(getType());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, List<String>> getPorts() {
        return ports == null ? Map.of() : ports.getPorts();
    }

    @LuaFunction(mainThread = true)
    public final Object read(String port) {
        return ports == null ? null : ports.read(port);
    }

    @LuaFunction(mainThread = true)
    public final boolean write(String port, Object value) throws LuaException {
        return ports != null && ports.write(port, value);
    }

    /** What the gun fires: {@code type, speed, reach} (muzzle from the pivot), {@code pivot, muzzle, axis}. */
    @LuaFunction(mainThread = true)
    public final MethodResult getShot() {
        layer.readLoaded(level);
        Shot shot = layer.shot();
        if (shot == null) return MethodResult.of(null, UNKNOWN);
        Map<String, Object> t = new HashMap<>();
        t.put("type", shot.type().toString());
        t.put("speed", shot.speed());
        t.put("reach", shot.reach());
        t.put("pivot", vec(layer.pivot(level)));
        t.put("muzzle", vec(layer.muzzle(level)));
        t.put("axis", vec(layer.axis(level)));
        return MethodResult.of(t);
    }

    /**
     * Where the barrel must point for the shell to land on {@code x, y, z}: {@code dir}, flight {@code ticks},
     * {@code ok} (false: out of reach, dir is the line to the point), {@code speed} and {@code pivot}.
     */
    @LuaFunction(mainThread = true)
    public final MethodResult solve(double x, double y, double z) {
        layer.readLoaded(level);
        Shot shot = layer.shot();
        GunLayer.Aim aim = solver.solve(level, new Vec3(x, y, z));
        if (shot == null || aim == null) return MethodResult.of(null, UNKNOWN);
        Map<String, Object> t = new HashMap<>();
        t.put("dir", vec(aim.dir()));
        t.put("ticks", aim.ticks());
        t.put("ok", aim.reaches());
        t.put("speed", shot.speed());
        t.put("pivot", vec(layer.pivot(level)));
        return MethodResult.of(t);
    }

    /** Where a shell fired now along the barrel strikes: {@code p} (nil when nowhere), {@code ticks, speed, pivot}. */
    @LuaFunction(mainThread = true)
    public final MethodResult fall() {
        layer.readLoaded(level);
        Shot shot = layer.shot();
        Ballistics.Crossing fall = shot == null ? null : layer.fall(level);
        if (shot == null) return MethodResult.of(null, UNKNOWN);
        Map<String, Object> t = new HashMap<>();
        if (fall != null) {
            t.put("p", vec(fall.at()));
            t.put("ticks", fall.ticks());
        }
        t.put("speed", shot.speed());
        t.put("pivot", vec(layer.pivot(level)));
        return MethodResult.of(t);
    }

    private static Map<String, Object> vec(Vec3 v) {
        return v == null ? null : Map.of("x", v.x, "y", v.y, "z", v.z);
    }
}
