package dev.modernarsenal.compat.computercraft.computer;

import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.Map;

/** The Luacuit {@code phys} on a CC computer: the Sable body it stands on. Vectors and quaternions are tables. */
public final class PhysAPI implements ILuaAPI {

    private final ComputerBody body;

    public PhysAPI(IComputerSystem computer) {
        this.body = new ComputerBody(computer);
    }

    @Override
    public String[] getNames() {
        return new String[]{"phys"};
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> position() {
        return ComputerBody.vector(body.phys().position());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> positionCenter() {
        return ComputerBody.vector(body.phys().positionCenter());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> positionCenterModel() {
        return ComputerBody.vector(body.phys().positionCenterModel());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> velocity() {
        return ComputerBody.vector(body.phys().velocity());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> angularVelocity() {
        return ComputerBody.vector(body.phys().angularVelocity());
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> quaternionToWorld() {
        return ComputerBody.quaternion(body.phys().quaternionToWorld());
    }

    @LuaFunction(mainThread = true)
    public final double mass() {
        return body.phys().mass();
    }

    @LuaFunction(mainThread = true)
    public final double inertia() {
        return body.phys().inertia();
    }
}
