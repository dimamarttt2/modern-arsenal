package dev.modernarsenal.synaxis.mixin;

import com.sun.management.ThreadMXBean;
import com.verr1.synaxis.foundation.cimulink.game.lua.LuacuitWatcherLib;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Luacuit's memory budget counted per step for every thread that runs it. Synaxis takes the baseline on the thread
 * the step starts on but checks the thread running now, and a LuaJ coroutine is its own Java thread: inside a
 * coroutine (CC mode's {@code main}, {@code parallel}) it compared everything the coroutine ever allocated, so any
 * long program died at the limit. Here each thread is measured from the first check it makes in this step.
 */
@Mixin(value = LuacuitWatcherLib.class, remap = false)
public abstract class LuacuitWatcherLibMixin {

    @Shadow
    private long startAllocatedBytes;

    @Unique
    private final Map<Long, Long> modernarsenal$baselines = new ConcurrentHashMap<>();

    @Inject(method = "startMonitor", at = @At("TAIL"))
    private void modernarsenal$resetBaselines(CallbackInfo ci) {
        modernarsenal$baselines.clear();
        modernarsenal$baselines.put(Thread.currentThread().getId(), startAllocatedBytes);
    }

    @Redirect(method = "onInstruction", at = @At(value = "INVOKE",
            target = "Lcom/sun/management/ThreadMXBean;getThreadAllocatedBytes(J)J"))
    private long modernarsenal$allocatedThisStep(ThreadMXBean bean, long threadId) {
        long now = bean.getThreadAllocatedBytes(threadId);
        long baseline = modernarsenal$baselines.computeIfAbsent(threadId, id -> now);
        return startAllocatedBytes + (now - baseline);
    }
}
