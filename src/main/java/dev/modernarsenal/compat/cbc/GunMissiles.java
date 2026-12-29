package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.fcs.Guidance;
import dev.modernarsenal.registry.MARegistries;
import dev.modernarsenal.registry.TabSection;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rbasamoyai.createbigcannons.index.CBCBlockEntities;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlockItem;
import rbasamoyai.createbigcannons.munitions.config.MunitionPropertiesHandler;

import java.util.Optional;

/**
 * Missiles fired through a big cannon's barrel (9M119M): the round is a CBC projectile block, and the shell CBC fires
 * for it is swapped, as it leaves, for our guided missile, led by the channel the cannon belongs to.
 */
final class GunMissiles {

    /** Blocks ahead of where CBC puts its shell, which is still inside the barrel. */
    private static final double CLEAR = 3;
    /** The longest barrel searched back along for the channel's weapon, blocks. */
    private static final double BARREL = 24;
    /** A round thrown out by an explosion moves slower than this and is left to CBC, blocks a tick. */
    private static final double FIRED = 1;

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ModernArsenal.MOD_ID);
    static final DeferredHolder<EntityType<?>, EntityType<GunMissileProjectile>> PROJECTILE = ENTITIES.register("gun_missile",
            () -> EntityType.Builder.<GunMissileProjectile>of(GunMissileProjectile::new, MobCategory.MISC).sized(0.8f, 0.8f)
                    .clientTrackingRange(16).updateInterval(1).build("gun_missile"));
    private static final DeferredBlock<GunMissileBlock> BLOCK = MARegistries.BLOCKS.register("atgm_9m119m",
            () -> new GunMissileBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2, 3)
                    .sound(SoundType.METAL).noOcclusion()));
    private static final DeferredItem<Item> ROUND = MARegistries.ITEMS.register("atgm_9m119m",
            () -> new ProjectileBlockItem(BLOCK.get(), new Item.Properties().stacksTo(16)));

    private GunMissiles() {}

    static void init(IEventBus modBus) {
        ENTITIES.register(modBus);
        TabSection.ATGM.items.add(ROUND);
        modBus.addListener((BlockEntityTypeAddBlocksEvent e) -> e.modify(CBCBlockEntities.PROJECTILE_BLOCK.get(), BLOCK.get()));
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() -> MunitionPropertiesHandler.registerProjectileHandler(
                PROJECTILE.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE)));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, GunMissiles::onJoin);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()
                || !(event.getEntity() instanceof GunMissileProjectile shell)) return;
        Vec3 at = shell.position();
        Vec3 motion = shell.getDeltaMovement();
        SubLevel body = Sable.HELPER.getContaining(level, at);
        if (body != null) {
            at = body.logicalPose().transformPosition(at);
            motion = body.logicalPose().transformNormal(motion);
        }
        if (motion.length() < FIRED) return;
        Vec3 dir = motion.normalize();
        Vec3 muzzle = at.add(dir.scale(CLEAR));
        Optional<BlockPos> channel = Optional.empty();
        for (double back = 0; back <= BARREL && channel.isEmpty(); back += 3) channel = Guidance.claim(level, at.subtract(dir.scale(back)));
        if (Atgm.launch(level, muzzle, dir, new ItemStack(ROUND.get()), channel.orElse(null), muzzle).isPresent()) {
            event.setCanceled(true);
        }
    }
}
