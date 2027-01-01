package dev.modernarsenal.compat.cbc;

import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.settings.SettingsPacket;
import dev.modernarsenal.weapons.CoaxMount;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;
import rbasamoyai.createbigcannons.munitions.autocannon.ammo_container.AutocannonAmmoContainerItem;
import dev.modernarsenal.weapons.atgm.Atgm;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import dev.modernarsenal.armor.era.EraShots;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.modernarsenal.optics.ballistics.Ballistics;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;
import rbasamoyai.createbigcannons.index.CBCBlockEntities;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.GunLimits;
import dev.modernarsenal.optics.WeaponInfo;
import dev.modernarsenal.optics.loader.LoaderOrder;
import dev.modernarsenal.optics.loader.Fits;
import dev.modernarsenal.optics.loader.LoadProgress;
import dev.modernarsenal.optics.loader.Propellant;
import dev.modernarsenal.optics.loader.RoundStats;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import net.minecraft.world.item.BlockItem;
import dev.modernarsenal.compat.CompatModule;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.synaxis.PlantPorts;
import dev.modernarsenal.weapons.Bullets;
import dev.modernarsenal.weapons.CoaxFire;
import dev.modernarsenal.weapons.GunTrigger;
import dev.modernarsenal.compat.cbc.client.CbcShellsClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;

public final class CbcCompat implements CompatModule {

    @Override
    public void init(IEventBus modBus) {
        Bullets.set(CbcBullets::fire);
        Bullets.setProbe(CbcBullets::probe);
        CoaxFire.registerMount(be -> be instanceof CannonMountBlockEntity m ? m.getContraption()
                : be instanceof FixedCannonMountBlockEntity f ? f.getContraption()
                : be instanceof ControlPitchContraption.Block b ? attached(be, b) : null);
        Ballistics.registerAxis(CbcLoaded::axis);
        GunLimits.registerCannon(be -> be instanceof CannonMountBlockEntity m && m.getContraption() != null
                ? new GunLimits.Range(-m.getContraption().maximumDepression(), m.getContraption().maximumElevation()) : null);
        RoundStats.registerType(CbcCompat::projectile);
        // as calculateBlockPenetration weighs it against a block's toughness, square on
        RoundStats.pierce((mass, speed) -> {
            CBCCfgMunitions config = CBCConfigs.server().munitions;
            return mass * speed * (1 + Math.max(0, (speed - config.minVelocityForPenetrationBonus.getF()) * config.penetrationBonusScale.getF()));
        });
        Propellant.set(new CbcPropellant());
        Fits.register(CbcCompat::fits);
        LoadProgress.chambers(CbcPropellant::chamber);
        LoaderOrder.registerSupply(Propellant.get()::is);
        WeaponInfo.register(CbcWeaponInfo::read);
        EraShots.ownHook(AbstractCannonProjectile.class);
        CbcShots.init();
        GunMissiles.init(modBus);
        Atgm.toughness((level, state, pos) -> BlockArmorPropertiesHandler.getProperties(state).toughness(level, state, pos, true));
        if (FMLEnvironment.dist.isClient()) CbcShellsClient.init();
        ContraptionParts.registerLive(c -> c instanceof AbstractMountedCannonContraption cannon ? cannon.presentBlockEntities : null);
        CoaxMount.registerCannons(AbstractMountedCannonContraption.class::isInstance);
        MountPart.KINDS.add(new MountedCannon());
        Mount.registerCannons(CbcHeldCannon.KIND);
        GunTrigger.KNOWN.add((level, pos, on) -> {
            if (!(CoaxFire.contraptionAt(level, pos) instanceof PitchOrientedContraptionEntity entity)
                    || !(entity.getContraption() instanceof AbstractMountedCannonContraption cannon)) return false;
            cannon.onRedstoneUpdate(level, entity, true, on ? 15 : 0, entity.getController());
            return true;
        });
        PlantPorts.register(CBCBlockEntities.CANNON_MOUNT, CannonMountBlockEntity.class, CannonMountPort::new);
        PlantPorts.register(CBCBlockEntities.FIXED_CANNON_MOUNT, FixedCannonMountBlockEntity.class, CannonMountPort::new);
        NeoForge.EVENT_BUS.addListener(CbcCompat::openSettings);
        ModernArsenal.LOGGER.info("Create Big Cannons integration on ({})", CreateBigCannons.MOD_ID);
    }

    /** CBC's own cannons; a contraption with machine guns only takes no rounds from an arm. */
    private static Boolean fits(ServerLevel level, BlockPos weapon, ItemStack stack) {
        AbstractContraptionEntity entity = CoaxFire.contraptionAt(level, weapon);
        if (entity == null) return null;
        if (entity.getContraption() instanceof MountedBigCannonContraption) {
            return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BigCannonMunitionBlock;
        }
        if (entity.getContraption() instanceof MountedAutocannonContraption) {
            return stack.getItem() instanceof AutocannonAmmoItem || stack.getItem() instanceof AutocannonAmmoContainerItem;
        }
        return !(entity.getContraption() instanceof AbstractMountedCannonContraption) && CoaxFire.carriesGuns(level, weapon) ? false : null;
    }

    private static ResourceLocation projectile(ItemStack stack) {
        EntityType<?> type = stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ProjectileBlock<?> block
                ? block.getAssociatedEntityType()
                : stack.getItem() instanceof AutocannonAmmoItem ammo ? ammo.getEntityType(stack) : null;
        return type == null ? null : EntityType.getKey(type);
    }

    /** Shift + right click with an empty hand opens a mount's settings: CBC does nothing on it. */
    private static void openSettings(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()) return;
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!(be instanceof CannonMountBlockEntity) && !(be instanceof FixedCannonMountBlockEntity)) return;
        if (player instanceof ServerPlayer server) SettingsPacket.open(server, event.getPos());
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /** The cannon of a mount from another mod (a compact mount): the contraption next to it that it turns. */
    private static AbstractContraptionEntity attached(BlockEntity be, ControlPitchContraption.Block mount) {
        return be.getLevel() == null ? null : be.getLevel().getEntitiesOfClass(PitchOrientedContraptionEntity.class,
                new AABB(be.getBlockPos()).inflate(3), mount::isAttachedTo).stream().findFirst().orElse(null);
    }
}
