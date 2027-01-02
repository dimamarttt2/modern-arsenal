package com.verr1.synaxis.foundation.cimulink.game.lua.extension;

import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;

/**
 * Compile-only stand-in for what Synaxis 1.9.0 hands a Luacuit extension. The mod is built against 1.7.0 and runs on
 * both, so its extensions have the methods of each; this class is never packaged.
 */
public final class LuacuitExtensionContext {

    public CimulinkExecutionOwner owner() {
        throw new UnsupportedOperationException();
    }
}
