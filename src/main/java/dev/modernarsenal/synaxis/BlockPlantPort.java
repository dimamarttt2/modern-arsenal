package dev.modernarsenal.synaxis;

import com.verr1.synaxis.foundation.cimulink.core.component.ExecutionDomain;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Bool;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Real;
import com.verr1.synaxis.foundation.cimulink.game.body.GameThreadPlantPort;
import com.verr1.synaxis.foundation.cimulink.game.body.PhysicsSafePlantPort;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointAddress;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * FIX: ports created through Synaxis PlantPortProviders (CBC cannon mount / fixed mount)
 * were only sync()'ed when the provider rebuilt them. In the physics / Luacuit domain
 * readPhysicsOutput() returned a stale (usually empty -> default) output map and queued
 * bus writes were applied in bursts. Now every live port is synced once per level tick.
 */
public abstract class BlockPlantPort<T extends BlockEntity> implements GameThreadPlantPort, PhysicsSafePlantPort {
   private static final Map<BlockEntity, BlockPlantPort.Live> LIVE = Collections.synchronizedMap(new WeakHashMap<>());
   private static volatile boolean tickerRegistered;

   protected final T blockEntity;
   private final EndpointId endpointId;
   private final String name;
   private final BlockPlantPort.Live live;

   protected BlockPlantPort(T blockEntity, EndpointId endpointId, String name) {
      this.blockEntity = blockEntity;
      this.endpointId = endpointId;
      this.name = name;
      this.live = LIVE.computeIfAbsent(blockEntity, be -> new BlockPlantPort.Live());
      this.live.port = new WeakReference<>(this);
      ensureTicker();
   }

   private static void ensureTicker() {
      if (!tickerRegistered) {
         synchronized (BlockPlantPort.class) {
            if (!tickerRegistered) {
               tickerRegistered = true;
               NeoForge.EVENT_BUS.<LevelTickEvent.Post>addListener(BlockPlantPort::onLevelTick);
            }
         }
      }
   }

   private static void onLevelTick(LevelTickEvent.Post event) {
      Level level = event.getLevel();
      if (!(level instanceof ServerLevel)) {
         return;
      }

      List<BlockPlantPort<?>> due = new ArrayList<>();
      synchronized (LIVE) {
         LIVE.entrySet().removeIf(e -> e.getKey() == null || e.getKey().isRemoved());
         for (Entry<BlockEntity, BlockPlantPort.Live> e : LIVE.entrySet()) {
            if (e.getKey().getLevel() != level) {
               continue;
            }

            WeakReference<BlockPlantPort<?>> ref = e.getValue().port;
            BlockPlantPort<?> port = ref == null ? null : ref.get();
            if (port != null) {
               due.add(port);
            }
         }
      }

      for (BlockPlantPort<?> port : due) {
         try {
            port.sync();
         } catch (RuntimeException ex) {
            // one broken mount must not stop the others; CannonMountPort already logs details
         }
      }
   }

   public EndpointId endpointId() {
      return this.endpointId;
   }

   public String deviceName() {
      return this.name;
   }

   public EndpointAddress address() {
      Level level = this.blockEntity.getLevel();
      BlockPos pos = this.blockEntity.getBlockPos();
      return level == null ? EndpointAddress.of(Level.OVERWORLD, pos) : EndpointAddress.of(level, pos).withBody(SynaxisPhysics.bodyAt(level, pos));
   }

   public boolean supportsDomain(ExecutionDomain domain) {
      return true;
   }

   @SuppressWarnings("unchecked")
   protected final <S> S memory(Supplier<S> make) {
      if (this.live.memory == null) {
         this.live.memory = make.get();
      }

      return (S)this.live.memory;
   }

   public final void sync() {
      if (this.blockEntity.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()) {
         long now = level.getGameTime();
         if (this.live.synced != now) {
            this.live.synced = now;

            Entry<String, SignalValue> in;
            while ((in = this.live.inputs.poll()) != null) {
               this.applyInput(in.getKey(), in.getValue());
            }

            Map<String, SignalValue> outputs = new HashMap<>();

            for (PortDef def : this.schema().outputs()) {
               outputs.put(def.name(), this.readOutput(def.name()));
            }

            this.live.outputs = outputs;
         }
      }
   }

   public void writePhysicsInput(String name, SignalValue value, long tick) {
      this.live.inputs.add(Map.entry(name, value));
   }

   public SignalValue readPhysicsOutput(String name) {
      // on the server thread we can refresh right away (no-op if already synced this tick)
      this.sync();
      SignalValue value = this.live.outputs.get(name);
      if (value != null) {
         return value;
      } else {
         for (PortDef def : this.schema().outputs()) {
            if (def.name().equals(name)) {
               return def.defaultValue();
            }
         }

         return new Real(0.0);
      }
   }

   protected static double real(SignalValue value) {
      return value instanceof Real r ? r.value() : 0.0;
   }

   protected static boolean bool(SignalValue value) {
      return value instanceof Bool b && b.value();
   }

   private static final class Live {
      final ConcurrentLinkedQueue<Entry<String, SignalValue>> inputs = new ConcurrentLinkedQueue<>();
      volatile Map<String, SignalValue> outputs = Map.of();
      volatile WeakReference<BlockPlantPort<?>> port;
      long synced = Long.MIN_VALUE;
      Object memory;
   }
}
