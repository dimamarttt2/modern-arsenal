package dev.modernarsenal.mixin.sable;

import dev.modernarsenal.synaxis.cable.LuacuitCables;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/** Blocks moved into a Sable body take their Luacuit cable ends with them. */
@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public abstract class SubLevelAssemblyHelperMixin {

    @Inject(method = "moveBlocks", at = @At("RETURN"))
    private static void modernarsenal$moveCables(ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform,
                                                 Iterable<BlockPos> blocks, CallbackInfo ci) {
        if (!LuacuitCables.enabled()) return;
        LuacuitCables cables = LuacuitCables.get(level);
        Map<BlockPos, BlockPos> moved = new HashMap<>();
        for (BlockPos pos : blocks) {
            if (cables.touches(pos)) moved.put(pos.immutable(), transform.apply(pos).immutable());
        }
        if (moved.isEmpty()) return;
        ServerLevel to = transform.getLevel();
        if (to == level) {
            cables.move(level, moved, transform.getRotation());
        } else {
            cables.removeIf(level, c -> moved.containsKey(c.luacuit()) || moved.containsKey(c.pos()));
        }
    }
}
