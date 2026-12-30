package dev.modernarsenal.compat.computercraft;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;

/** An ATGM mount as a CC peripheral ({@code modernarsenal_atgm}): the cable that lets a script fly its missiles. */
public final class AtgmLauncherPeripheral implements IPeripheral {

    private final AtgmLauncherBlockEntity mount;

    AtgmLauncherPeripheral(AtgmLauncherBlockEntity mount) {
        this.mount = mount;
    }

    @Override
    public String getType() {
        return "modernarsenal_atgm";
    }

    @Override
    public Object getTarget() {
        return mount;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof AtgmLauncherPeripheral p && p.mount == mount;
    }

    @LuaFunction(mainThread = true)
    public final boolean fire() {
        return mount.fire();
    }

    @LuaFunction(mainThread = true)
    public final int getLoaded() {
        return mount.loaded();
    }

    @LuaFunction(mainThread = true)
    public final int getTubes() {
        return mount.tubes();
    }
}
