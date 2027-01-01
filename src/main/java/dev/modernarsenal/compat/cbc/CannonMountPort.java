package dev.modernarsenal.compat.cbc;

import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Bool;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Real;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import com.simibubi.create.content.contraptions.AssemblyException;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.ChairViews;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.modernarsenal.optics.block.FireControl;
import dev.modernarsenal.optics.laser.Lasers;
import dev.modernarsenal.synaxis.BlockPlantPort;
import dev.modernarsenal.weapons.CoaxFire;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.concurrent.CompletableFuture;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

final class CannonMountPort extends BlockPlantPort<BlockEntity> {
   private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/cbc_cannon_mount");
   private static final ComponentSchema SCHEMA = ComponentSchema.of(
      List.of(
         PortDef.input("coax", SignalType.BOOLEAN),
         PortDef.input("assemble", SignalType.BOOLEAN),
         PortDef.input("disassemble", SignalType.BOOLEAN),
         PortDef.input("lase", SignalType.BOOLEAN),
         PortDef.input("clear", SignalType.BOOLEAN),
         PortDef.input("target", SignalType.VEC3)
      ),
      List.of(
         PortDef.output("gunner", SignalType.BOOLEAN),
         PortDef.output("look_from", SignalType.VEC3),
         PortDef.output("look_dir", SignalType.VEC3),
         PortDef.output("lased", SignalType.BOOLEAN),
         PortDef.output("point", SignalType.VEC3),
         PortDef.output("range", SignalType.REAL),
         PortDef.output("aim", SignalType.VEC3),
         PortDef.output("muzzle", SignalType.VEC3),
         PortDef.output("axis", SignalType.VEC3),
         PortDef.output("known", SignalType.BOOLEAN),
         PortDef.output("error", SignalType.REAL),
         PortDef.output("ready", SignalType.BOOLEAN),
         PortDef.output("t_aim", SignalType.VEC3),
         PortDef.output("t_time", SignalType.REAL),
         PortDef.output("t_ok", SignalType.BOOLEAN),
         PortDef.output("time", SignalType.REAL),
         PortDef.output("speed", SignalType.REAL),
         PortDef.output("pivot", SignalType.VEC3),
         PortDef.output("fall", SignalType.VEC3),
         PortDef.output("fall_time", SignalType.REAL)
      )
   );
   private static final double READY_DEGREES = 0.15;
   private final CannonMountPort.Mount m = this.memory(CannonMountPort.Mount::new);

   CannonMountPort(BlockEntity mount, EndpointId endpointId, String name) {
      super(mount, endpointId, name);
   }

   public ComponentTypeId componentType() {
      return TYPE;
   }

   public ComponentSchema schema() {
      return SCHEMA;
   }

   public void applyInput(String name, SignalValue value) {
      switch (name) {
         case "assemble":
            if (bool(value) && !this.m.assembling && this.blockEntity.getLevel() instanceof ServerLevel level) {
               this.m.assembling = true;
               level.getServer().execute(this::assemble);
            }
            break;
         case "disassemble":
            if (bool(value) && this.blockEntity.getLevel() instanceof ServerLevel level) {
               level.getServer().execute(() -> MountNetwork.disassemble(this.blockEntity));
            }
            break;
         case "coax":
            if (bool(value)) {
               CoaxFire.hold(this.blockEntity);
            }
            break;
         case "lase":
            boolean down = bool(value);
            if (down && !this.m.laseWas) {
               this.lase();
            }

            this.m.laseWas = down;
            break;
         case "clear":
            // clear = forget the lased point AND the fire-control target
            if (bool(value)) {
               this.m.lased = null;
               if (this.m.target != null) {
                  ModernArsenal.LOGGER.debug("[fcs] mount {} target cleared", new Object[]{this.blockEntity.getBlockPos()});
               }

               this.m.target = null;
               this.m.stateTick = Long.MIN_VALUE;
            }
            break;
         case "target":
            // FIX: (0,0,0) is the default of an unwired "target" input. A Cimulink node of this mount writes it
            // every step, while Luacuit writes bus ports only when they change, so the zero wiped the Luacuit's
            // target in the same tick. A zero no longer clears the target: use the "clear" input for that.
            if (value instanceof com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Vec3 v && (v.x() != 0.0 || v.y() != 0.0 || v.z() != 0.0)) {
               Vec3 target = new Vec3(v.x(), v.y(), v.z());
               if (!Objects.equals(target, this.m.target)) {
                  this.m.stateTick = Long.MIN_VALUE;
               }

               if (this.m.target == null) {
                  ModernArsenal.LOGGER.debug("[fcs] mount {} target {} (value {})", new Object[]{this.blockEntity.getBlockPos(), target, value});
               }

               this.m.target = target;
            }
      }
   }

   // the cannon stays assembled as long as the input holds, with no redstone on the mount's assembly face
   private void assemble() {
      this.m.assembling = false;
      try {
         MountNetwork.assemble(this.blockEntity);
      } catch (AssemblyException e) {
         if (!this.m.assemblyFailed) {
            ModernArsenal.LOGGER.warn("[fcs] mount {} cannot assemble: {}", this.blockEntity.getBlockPos(), e.getMessage());
         }
         this.m.assemblyFailed = true;
      }
   }

   private void lase() {
      if (this.blockEntity.getLevel() instanceof ServerLevel level) {
         ChairViews.onVehicle(level, this.blockEntity.getBlockPos()).ifPresent(view -> {
            SubLevel own = Sable.HELPER.getContaining(level, this.blockEntity.getBlockPos());
            List<SubLevel> crew = own == null ? List.of() : List.copyOf(SubLevelHelper.getConnectedChain(own));
            this.lase(level, view.from(), view.direction(), crew);
         });
      }
   }

   private void lase(ServerLevel level, Vec3 from, Vec3 direction, List<SubLevel> crew) {
      FireControl.takeReading();
      this.m.lased = Lasers.cast(level, from, direction, crew, Lasers.Kind.RANGEFINDER);
      this.m.stateTick = Long.MIN_VALUE;
      CompletableFuture<?> far = FireControl.takeReading();
      if (far != null) {
         far.thenRunAsync(() -> this.lase(level, from, direction, crew), level.getServer());
      }
   }

   public SignalValue readOutput(String name) {
      try {
         return this.output(name);
      } catch (RuntimeException var3) {
         ModernArsenal.LOGGER.error("[fcs] mount output {} failed", name, var3);
         throw var3;
      }
   }

   private SignalValue output(String name) {
      CannonMountPort.State s = this.state();
      if (s == null) {
         return (SignalValue)(switch (name) {
            case "range", "error", "time", "t_time", "fall_time" -> new Real(-1.0);
            default -> zero(name);
         });
      } else {
         return (SignalValue)(switch (name) {
            case "gunner" -> new Bool(s.view.isPresent());
            case "look_from" -> vec(s.view.map(ChairViews.View::from).orElse(null));
            case "look_dir" -> vec(s.view.map(ChairViews.View::direction).orElse(null));
            case "lased" -> new Bool(s.point != null);
            case "point" -> vec(s.point);
            case "range" -> new Real(s.range);
            case "aim" -> vec(s.aim);
            case "muzzle" -> vec(s.muzzle);
            case "axis" -> vec(s.axis);
            case "known" -> new Bool(s.known);
            case "error" -> new Real(s.error);
            case "ready" -> new Bool(s.ready);
            case "t_aim" -> vec(s.target == null ? null : s.target.dir());
            case "t_time" -> new Real(s.target != null && s.target.reaches() ? s.target.ticks() : -1.0);
            case "t_ok" -> new Bool(s.target != null && s.target.reaches());
            case "time" -> new Real(s.time);
            case "speed" -> new Real(s.speed);
            case "pivot" -> vec(s.pivot);
            case "fall" -> vec(this.fall() == null ? null : this.m.fall.at());
            case "fall_time" -> new Real(this.fall() == null ? -1.0 : this.m.fall.ticks());
            default -> new Real(0.0);
         });
      }
   }

   // The flight to the ground is stepped tick by tick with a block ray each, up to a thousand of them, and sync()
   // reads every output of the port every tick whether anyone wants it or not: with the barrel laid on the sky that
   // alone was a thousand rays a tick. It is kept while the barrel and the muzzle have not moved, and for a while
   // when the shell finds nothing (so the sky costs one flight every few ticks, not every one).
   private static final double FALL_AXIS_EPS = 1.0e-4;
   private static final double FALL_MUZZLE_EPS = 0.02;
   private static final long FALL_KEEP_HIT = 5L;
   private static final long FALL_KEEP_MISS = 10L;

   private Ballistics.Crossing fall() {
      if (this.blockEntity.getLevel() instanceof ServerLevel level) {
         long now = level.getGameTime();
         if (now != this.m.fallTick) {
            this.m.fallTick = now;
            GunLayer layer = GunLayer.of(level, this.blockEntity.getBlockPos());
            Vec3 axis = layer.axis(level);
            Vec3 pivot = layer.pivot(level);
            long keep = this.m.fall == null ? FALL_KEEP_MISS : FALL_KEEP_HIT;
            boolean same = this.m.fallAxis != null && axis != null && pivot != null && this.m.fallPivot != null
               && now - this.m.fallAt < keep
               && axis.distanceToSqr(this.m.fallAxis) < FALL_AXIS_EPS * FALL_AXIS_EPS
               && pivot.distanceToSqr(this.m.fallPivot) < FALL_MUZZLE_EPS * FALL_MUZZLE_EPS;
            if (!same) {
               this.m.fall = layer.fall(level);
               this.m.fallAxis = axis;
               this.m.fallPivot = pivot;
               this.m.fallAt = now;
            }
         }

         return this.m.fall;
      } else {
         return null;
      }
   }

   private CannonMountPort.State state() {
      if (!(this.blockEntity.getLevel() instanceof ServerLevel level)) {
         return null;
      } else {
         long now = level.getGameTime();
         if (now == this.m.stateTick) {
            return this.m.state;
         } else {
            this.m.stateTick = now;
            GunLayer layer = GunLayer.of(level, this.blockEntity.getBlockPos());
            layer.readLoaded(level);
            Optional<ChairViews.View> view = ChairViews.onVehicle(level, this.blockEntity.getBlockPos());
            Vec3 point = this.m.lased == null ? null : this.m.lased.at(level);
            if (point == null) {
               this.m.lased = null;
            }

            Vec3 muzzle = layer.muzzle(level);
            Vec3 axis = layer.axis(level);
            if (this.m.lasedSolver == null) {
               this.m.lasedSolver = layer.solver();
               this.m.targetSolver = layer.solver();
               this.m.viewSolver = layer.solver();
            }

            GunLayer.Aim lasedAim = point == null ? null : this.m.lasedSolver.solve(level, point);
            GunLayer.Aim targetAim = this.m.target == null ? null : this.m.targetSolver.solve(level, this.m.target);
            if (this.m.target != null && now % 40L == 0L) {
               ModernArsenal.LOGGER
                  .info(
                     "[fcs] mount {} target {} shot {} known {} -> {}",
                     new Object[]{
                        this.blockEntity.getBlockPos(), this.m.target, layer.shot() == null ? null : layer.shot().type(), layer.model(level) != null, targetAim
                     }
                  );
            }

            Vec3 solved = lasedAim == null ? null : lasedAim.dir();
            if (solved == null && view.isPresent()) solved = this.viewAim(level, layer, view.get(), now);
            Vec3 aim = solved != null ? solved : view.map(ChairViews.View::direction).orElse(null);
            Shot shot = layer.shot();
            double error = aim != null && axis != null ? Math.toDegrees(Math.acos(Math.clamp(aim.normalize().dot(axis.normalize()), -1.0, 1.0))) : -1.0;
            double range = point == null ? -1.0 : point.distanceTo(muzzle != null ? muzzle : Vec3.atCenterOf(this.blockEntity.getBlockPos()));
            this.m.state = new CannonMountPort.State(
               view,
               point,
               range,
               aim,
               muzzle,
               axis,
               layer.model(level) != null,
               error,
               error >= 0.0 && error < 0.15 && !layer.settling(),
               targetAim,
               lasedAim != null && lasedAim.reaches() ? lasedAim.ticks() : -1.0,
               shot == null ? 0.0 : shot.speed(),
               layer.pivot(level)
            );
            return this.m.state;
         }
      }
   }

   private static final long VIEW_CAST_TICKS = 4L;

   // the gun lays on what the gunner looks at, not parallel to the look: the sight sits apart from the barrel, and
   // a parallel barrel misses by that offset plus the drop
   private Vec3 viewAim(ServerLevel level, GunLayer layer, ChairViews.View view, long now) {
      if (this.m.viewPoint == null || now - this.m.viewCast >= VIEW_CAST_TICKS) {
         SubLevel own = Sable.HELPER.getContaining(level, this.blockEntity.getBlockPos());
         List<SubLevel> crew = own == null ? List.of() : List.copyOf(SubLevelHelper.getConnectedChain(own));
         FireControl.Hit hit = FireControl.cast(level, view.from(), view.direction(), crew);
         Vec3 at = hit == null ? null : hit.at(level);
         this.m.viewPoint = at != null ? at : view.from().add(view.direction().scale(FireControl.DEFAULT_RANGE));
         this.m.viewCast = now;
      }
      GunLayer.Aim aim = this.m.viewSolver.solve(level, this.m.viewPoint);
      Vec3 pivot = layer.pivot(level);
      return aim != null ? aim.dir() : pivot == null ? null : this.m.viewPoint.subtract(pivot).normalize();
   }

   private static SignalValue vec(Vec3 v) {
      return v == null
         ? new com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Vec3(0.0, 0.0, 0.0)
         : new com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Vec3(v.x, v.y, v.z);
   }

   private static SignalValue zero(String name) {
      return (SignalValue)(switch (name) {
         case "gunner", "lased", "known", "ready", "t_ok" -> new Bool(false);
         case "look_from", "look_dir", "point", "aim", "muzzle", "axis", "t_aim", "pivot", "fall" -> new com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue.Vec3(
            0.0, 0.0, 0.0
         );
         default -> new Real(0.0);
      });
   }

   private static final class Mount {
      FireControl.Hit lased;
      boolean laseWas;
      boolean assemblyFailed;
      boolean assembling;
      Vec3 target;
      GunLayer.Solver lasedSolver;
      GunLayer.Solver targetSolver;
      GunLayer.Solver viewSolver;
      Vec3 viewPoint;
      long viewCast = Long.MIN_VALUE;
      long fallTick = Long.MIN_VALUE;
      Ballistics.Crossing fall;
      Vec3 fallAxis;
      Vec3 fallPivot;
      long fallAt = Long.MIN_VALUE;
      long stateTick = Long.MIN_VALUE;
      CannonMountPort.State state;
   }

   private record State(
      Optional<ChairViews.View> view,
      Vec3 point,
      double range,
      Vec3 aim,
      Vec3 muzzle,
      Vec3 axis,
      boolean known,
      double error,
      boolean ready,
      GunLayer.Aim target,
      double time,
      double speed,
      Vec3 pivot
   ) {
   }
}
