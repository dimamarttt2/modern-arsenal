package dev.modernarsenal.compat.mianbao;

import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.compat.mianbao.client.MianbaoShellsClient;
import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.optics.ballistics.Ballistics;
import dev.modernarsenal.optics.ballistics.FarShells;
import dev.modernarsenal.optics.ballistics.GunLayer;
import dev.modernarsenal.optics.ballistics.Shot;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.mcreator.myfirstmod.entity.LegacyProjectileArrow;
import net.mcreator.myfirstmod.entity.ProjectileFlightSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Mianbao's Modern Warfare guns for the fire control. Its gun blocks (grenade cannon, heavy machine gun, rotary
 * cannon...) fire along their {@code facing}, on redstone, rounds that are arrows ({@link LegacyProjectileArrow}):
 * each tick an arrow moves by its velocity, then slows and falls by its kind's measured flight
 * ({@link MianbaoFlights}). Nothing is read from the gun before it fires (its speed lives in each gun's procedure),
 * so the fire control learns each gun from its first shot. Bombs fly by their own rules and are left out of it; every round flies on past the loaded chunks and is
 * drawn far off ({@link FarShells}).
 */
public final class MianbaoCompat implements CompatModule {

    static final String MOD = "mianbaos_modernwarfare";

    @Override
    public void init(IEventBus modBus) {
        // last: mianbao adds the carrier's motion to its rounds as they join
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MianbaoCompat::onJoin);
        NeoForge.EVENT_BUS.addListener(MianbaoFlights::tick);
        NeoForge.EVENT_BUS.addListener(MianbaoGuidance::onJoin);
        NeoForge.EVENT_BUS.addListener(MianbaoGuidance::steer);
        Ballistics.registerModel(MianbaoCompat::model);
        Ballistics.registerAxis(MianbaoCompat::axis);
        WeaponInfo.register(MianbaoWeaponInfo::read);
        if (FMLEnvironment.dist.isClient()) MianbaoShellsClient.init();
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()
                || !(event.getEntity() instanceof LegacyProjectileArrow round)) return;
        FarShells.track(round);
        if (round.getType().is(ProjectileFlightSupport.BOMBS)) return;
        MianbaoFlights.watch(round);
        ResourceLocation type = EntityType.getKey(round.getType());
        GunLayer.record(level, round.position(), round.getDeltaMovement(),
                new Shot(Vec3.ZERO, Vec3.ZERO, 0, -1, type, new CompoundTag(), Shot.roundOf(type), 0));
    }

    private static final TagKey<EntityType<?>> MISSILES =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "missile"));

    /** An arrow's step with the kind's measured flight: it moves by its velocity, then keeps {@code k} and falls by {@code g}. */
    private static Ballistics.ShotModel model(ServerLevel level, Shot shot) {
        EntityType<?> type = EntityType.byString(shot.type().toString()).orElse(null);
        if (type == null || type.is(ProjectileFlightSupport.BOMBS)
                || !(type.create(level) instanceof LegacyProjectileArrow)) return null;
        ResourceLocation id = shot.type();
        // missiles and guided rockets steer themselves onto the point: the gun only has to look at it
        if (type.is(MISSILES) || id.getPath().contains("guided")) return (tick, position, velocity) -> Vec3.ZERO;
        return new Ballistics.ShotModel() {
            @Override
            public Vec3 accel(int tick, Vec3 position, Vec3 velocity) {
                MianbaoFlights.Physics physics = MianbaoFlights.of(id);
                return velocity.scale(physics.keep() - 1).add(0, -physics.fall(), 0);
            }

            @Override
            public Vec3 move(Vec3 velocity, Vec3 accel) {
                return velocity;
            }

            @Override
            public boolean alive(Vec3 velocity) {
                // only kinds that slow down are dropped when slow; rockets keep their speed across
                return MianbaoFlights.of(id).keep() >= 1
                        || velocity.lengthSqr() >= MianbaoFlights.MIN_SPEED * MianbaoFlights.MIN_SPEED;
            }
        };
    }

    /** The way a mianbao gun block faces, turned with the body it stands on. */
    private static Vec3 axis(ServerLevel level, BlockPos gun) {
        if (!level.isLoaded(gun)) return null;
        BlockState state = level.getBlockState(gun);
        if (!MOD.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())
                || !(state.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty facing))
            return null;
        Vec3 dir = Vec3.atLowerCornerOf(state.getValue(facing).getNormal());
        SubLevel at = Sable.HELPER.getContaining(level, gun);
        return at == null ? dir : at.logicalPose().transformNormal(dir);
    }
}
