package dev.modernarsenal.compat.computercraft.computer;

import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

/** The Luacuit {@code bus} on a CC computer: Synaxis devices by Device Name, on its body and the bodies joined to it. */
public final class BusAPI implements ILuaAPI {

    private final ComputerBody body;

    public BusAPI(IComputerSystem computer) {
        this.body = new ComputerBody(computer);
    }

    @Override
    public String[] getNames() {
        return new String[]{"bus"};
    }

    /** {@code bus.read(device, port [, default])}: the port's value, or the default if no device has it. */
    @LuaFunction(mainThread = true)
    public final Object read(IArguments args) throws LuaException {
        return body.read(args.getString(0), args.getString(1), args.get(2));
    }

    /** {@code bus.write(device, port, value)}: the number of devices written. */
    @LuaFunction(mainThread = true)
    public final int write(IArguments args) throws LuaException {
        return body.write(args.getString(0), args.getString(1), args.get(2));
    }

    /** A computer reads the bus on demand, so this is only here for Luacuit scripts. */
    @LuaFunction
    public final void subscribe(IArguments args) {}
}
