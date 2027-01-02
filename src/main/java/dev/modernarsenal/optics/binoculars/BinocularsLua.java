package dev.modernarsenal.optics.binoculars;

import com.verr1.synaxis.foundation.cimulink.core.component.EvalContext;
import com.verr1.synaxis.foundation.cimulink.game.lua.api.runtime.LuacuitRuntimeSession;
import com.verr1.synaxis.foundation.cimulink.game.lua.api.runtime.LuacuitRuntimeSessionRef;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtension;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtensionContext;
import com.verr1.synaxis.foundation.cimulink.game.lua.extension.LuacuitExtensions;
import com.verr1.synaxis.foundation.cimulink.game.runtime.CimulinkExecutionOwner;
import com.verr1.synaxis.shadow.org.luaj.vm2.Globals;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaTable;
import com.verr1.synaxis.shadow.org.luaj.vm2.LuaValue;
import com.verr1.synaxis.shadow.org.luaj.vm2.Varargs;
import com.verr1.synaxis.shadow.org.luaj.vm2.lib.VarArgFunction;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.core.GlobalPos;

import java.util.function.Function;

/**
 * {@code binoculars} in Luacuit scripts, for the Luacuit binoculars are linked to:
 * {@code binoculars.target()} → x, y, z, range, seq, player of the last lased point (nil, seq once cleared);
 * {@code binoculars.data()} → the menu's numbers {1..8}, seq, player. {@code seq} steps on every send.
 */
public final class BinocularsLua implements LuacuitExtension {

    public static void register() {
        LuacuitExtensions.register(ModernArsenal.id("binoculars"), new BinocularsLua());
    }

    @Override
    public void installRuntime(Globals globals, LuacuitRuntimeSessionRef ref) {
        LuaTable lib = new LuaTable();
        lib.set("target", fn(args -> {
            BinocularsInbox.Mail m = mail(ref);
            if (m.target() == null) return LuaValue.varargsOf(LuaValue.NIL, LuaValue.valueOf((double) m.targetSeq()));
            return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(m.target().x), LuaValue.valueOf(m.target().y),
                    LuaValue.valueOf(m.target().z), LuaValue.valueOf(m.range()), LuaValue.valueOf((double) m.targetSeq()),
                    LuaValue.valueOf(m.targetBy())});
        }));
        lib.set("data", fn(args -> {
            BinocularsInbox.Mail m = mail(ref);
            LuaTable data = new LuaTable();
            for (int i = 0; i < m.data().size(); i++) data.set(i + 1, LuaValue.valueOf(m.data().get(i)));
            return LuaValue.varargsOf(data, LuaValue.valueOf((double) m.dataSeq()), LuaValue.valueOf(m.dataBy()));
        }));
        globals.set("binoculars", lib);
    }

    /** Synaxis 1.9.0's form of {@code capture}. */
    public Object capture(LuacuitExtensionContext context) {
        return capture((EvalContext) null, context.owner());
    }

    @Override
    public Object capture(EvalContext context, CimulinkExecutionOwner owner) {
        if (owner == null || !owner.present()) return BinocularsInbox.Mail.EMPTY;
        return BinocularsInbox.at(GlobalPos.of(owner.address().dimension(), owner.address().pos()));
    }

    private BinocularsInbox.Mail mail(LuacuitRuntimeSessionRef ref) {
        LuacuitRuntimeSession session = ref.current();
        return session != null && session.extensionData(this) instanceof BinocularsInbox.Mail m ? m : BinocularsInbox.Mail.EMPTY;
    }

    private static LuaValue fn(Function<Varargs, Varargs> body) {
        return new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return body.apply(args);
            }
        };
    }
}
