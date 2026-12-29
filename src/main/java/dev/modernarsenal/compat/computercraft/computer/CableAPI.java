package dev.modernarsenal.compat.computercraft.computer;

import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.WorkMonitor;
import dan200.computercraft.core.computer.ComputerSide;
import dan200.computercraft.core.methods.PeripheralMethod;
import dan200.computercraft.shared.computer.blocks.AbstractComputerBlockEntity;
import dan200.computercraft.shared.computer.core.ServerComputer;
import dan200.computercraft.shared.peripheral.modem.wired.WiredModemElement;
import dan200.computercraft.shared.peripheral.modem.wired.WiredModemPeripheral;
import dev.modernarsenal.compat.computercraft.luacuit.CcPeripherals;
import dev.modernarsenal.synaxis.cable.LuacuitCables;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The peripherals on a CC computer's Luacuit cables, attached to it as a wired modem attaches remote ones. The
 * {@code rom/autorun} script of this mod adds them to {@code peripheral}, so {@code peripheral.wrap} and
 * {@code peripheral.find} see them next to the sides. A cabled peripheral finds the computer's own ones by name too
 * (sides, wired modems), so {@code pushFluid}/{@code pushItems} work between a cable and plain CC.
 */
public final class CableAPI implements ILuaAPI {

    private record Attached(IPeripheral peripheral, Map<String, PeripheralMethod> methods, Access access) {}

    private static final int REFRESH = 20;

    private final IComputerSystem computer;
    private final Map<String, Attached> attached = new LinkedHashMap<>();
    private volatile Map<String, Attached> live = Map.of();
    private volatile boolean ready;
    private int cablesVersion = -1;
    private long refreshed;

    public CableAPI(IComputerSystem computer) {
        this.computer = computer;
    }

    @Override
    public String[] getNames() {
        return new String[]{"cable"};
    }

    @Override
    public void update() {
        if (!LuacuitCables.enabled()) {
            markReady();
            return;
        }
        ServerLevel level = computer.getLevel();
        LuacuitCables cables = LuacuitCables.get(level);
        long now = level.getGameTime();
        if (cables.version() == cablesVersion && now - refreshed < REFRESH) return;
        cablesVersion = cables.version();
        refreshed = now;

        Map<String, IPeripheral> found = new LinkedHashMap<>();
        for (LuacuitCables.Cable c : cables.of(computer.getPosition())) {
            if (!level.isLoaded(c.pos())) continue;
            IPeripheral p = CcPeripherals.end(level, computer.getPosition(), c);
            if (p != null) found.put(c.name(), p);
        }
        for (Iterator<Map.Entry<String, Attached>> it = attached.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Attached> e = it.next();
            IPeripheral current = found.get(e.getKey());
            if (current != null && current.equals(e.getValue().peripheral())) continue;
            detach(e.getKey(), e.getValue());
            it.remove();
        }
        found.forEach((name, p) -> {
            if (attached.containsKey(name)) return;
            Attached a = new Attached(p, CcPeripherals.methods(level, p), new Access(name));
            attached.put(name, a);
            p.attach(a.access());
            computer.queueEvent("peripheral", name);
        });
        live = Collections.unmodifiableMap(new LinkedHashMap<>(attached));
        markReady();
    }

    /** The computer boots before the first server tick attaches its cables: autorun waits for this. */
    private void markReady() {
        if (ready) return;
        ready = true;
        computer.queueEvent("cable_ready");
    }

    @Override
    public void shutdown() {
        attached.forEach(this::detach);
        attached.clear();
        live = Map.of();
        cablesVersion = -1;
        ready = false;
    }

    private void detach(String name, Attached a) {
        a.peripheral().detach(a.access());
        computer.queueEvent("peripheral_detach", name);
    }

    @LuaFunction
    public final boolean ready() {
        return ready;
    }

    @LuaFunction("getNames")
    public final List<String> names() {
        return new ArrayList<>(live.keySet());
    }

    @LuaFunction
    public final boolean isPresent(String name) {
        return live.containsKey(name);
    }

    @LuaFunction
    public final Object[] getType(String name) {
        Attached a = live.get(name);
        if (a == null) return null;
        List<Object> types = new ArrayList<>();
        types.add(a.peripheral().getType());
        types.addAll(a.peripheral().getAdditionalTypes());
        return types.toArray();
    }

    @LuaFunction
    public final Object hasType(String name, String type) {
        Attached a = live.get(name);
        if (a == null) return null;
        return a.peripheral().getType().equals(type) || a.peripheral().getAdditionalTypes().contains(type);
    }

    @LuaFunction
    public final List<String> getMethods(String name) {
        Attached a = live.get(name);
        return a == null ? null : a.methods().keySet().stream().sorted().toList();
    }

    @LuaFunction
    public final MethodResult call(ILuaContext context, IArguments args) throws LuaException {
        String name = args.getString(0);
        String method = args.getString(1);
        Attached a = live.get(name);
        if (a == null) throw new LuaException("No such peripheral: " + name);
        PeripheralMethod m = a.methods().get(method);
        if (m == null) throw new LuaException("No such method " + method);
        return m.apply(a.peripheral(), context, a.access(), args.drop(2));
    }

    /** The computer's own peripheral: on a side or on a wired modem there. Server thread only, as the world is read. */
    private IPeripheral own(String name) {
        ServerLevel level = computer.getLevel();
        if (!level.getServer().isSameThread()
                || !(level.getBlockEntity(computer.getPosition()) instanceof AbstractComputerBlockEntity be)) return null;
        ServerComputer server = be.getServerComputer();
        if (server == null) return null;
        ComputerSide named = ComputerSide.valueOfInsensitive(name);
        if (named != null) return server.getPeripheral(named);
        for (ComputerSide side : ComputerSide.values()) {
            if (server.getPeripheral(side) instanceof WiredModemPeripheral modem
                    && modem.getNode().getElement() instanceof WiredModemElement element) {
                IPeripheral remote = element.getRemotePeripherals().get(name);
                if (remote != null) return remote;
            }
        }
        return null;
    }

    /** What a cabled peripheral sees as its computer: this one, under the cable's name. */
    private final class Access implements IComputerAccess {

        private final String name;

        Access(String name) {
            this.name = name;
        }

        @Override
        public String mount(String desiredLocation, Mount mount, String driveName) {
            return computer.mount(desiredLocation, mount, driveName);
        }

        @Override
        public String mountWritable(String desiredLocation, WritableMount mount, String driveName) {
            return computer.mountWritable(desiredLocation, mount, driveName);
        }

        @Override
        public void unmount(String location) {
            computer.unmount(location);
        }

        @Override
        public int getID() {
            return computer.getID();
        }

        @Override
        public void queueEvent(String event, Object... arguments) {
            computer.queueEvent(event, arguments);
        }

        @Override
        public String getAttachmentName() {
            return name;
        }

        @Override
        public Map<String, IPeripheral> getAvailablePeripherals() {
            Map<String, IPeripheral> map = new LinkedHashMap<>();
            live.forEach((n, a) -> map.put(n, a.peripheral()));
            return map;
        }

        @Override
        public IPeripheral getAvailablePeripheral(String name) {
            Attached a = live.get(name);
            return a != null ? a.peripheral() : own(name);
        }

        @Override
        public WorkMonitor getMainThreadMonitor() {
            return computer.getMainThreadMonitor();
        }
    }
}
