package dev.modernarsenal.compat.cbc.mixin;

import dev.modernarsenal.compat.cbc.BreakingBullet;
import dev.modernarsenal.compat.cbc.BulletChips;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.weapons.Bullets;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.ProjectileDamageHooks;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.network.ClientboundPlayBlockHitEffectPacket;
import rbasamoyai.createbigcannons.utils.CBCUtils;

import java.util.List;

/**
 * Our bullets judge a block by its CBC armour toughness alone, CBC's own pressure against armour aside: glass and
 * leaves shatter and let them on, the rest is worn a hit at a time up to the round's limit and left whole past it (see
 * {@link Bullets.Breaking}). The toughness counts along the bullet's path, so sloped armour stands more; a copycat or a
 * framed block has its material's toughness times its shape's, as CBC's armour properties give it. An offset part (a module, a machine gun)
 * takes the bullet's damage against its own integrity instead.
 */
@Mixin(AbstractAutocannonProjectile.class)
public abstract class AutocannonBreakingMixin extends AbstractCannonProjectile implements BreakingBullet {

    /** Blocks this soft (glass, leaves) shatter at once and do not stop a bullet. */
    @Unique
    private static final float SHOOT_THROUGH = 0.3F;
    /** A hit this glancing (about 78° off the normal) counts as no worse than this. */
    @Unique
    private static final double MIN_FACING = 0.2;

    @Unique
    private Bullets.Breaking modernarsenal$breaking;
    @Unique
    private BlockPos modernarsenal$source;

    protected AutocannonBreakingMixin(EntityType<? extends AbstractCannonProjectile> type, Level level) {
        super(type, level);
    }

    @Override
    public void modernarsenal$setBreaking(Bullets.Breaking breaking, @Nullable BlockPos source) {
        modernarsenal$breaking = breaking;
        modernarsenal$source = source;
    }

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$breakByHardness(ProjectileContext context, BlockState state, BlockHitResult hit,
                                               CallbackInfoReturnable<ImpactResult> result) {
        Bullets.Breaking breaking = modernarsenal$breaking;
        if (breaking == null || !(level() instanceof ServerLevel level)) return;
        BlockPos pos = hit.getBlockPos().immutable();
        if (pos.equals(modernarsenal$source)) {
            result.setReturnValue(new ImpactResult(ImpactResult.KinematicOutcome.PENETRATE, false));
            return;
        }
        // CBC's armour toughness, the number the pack's armour rules use; a copycat or framed block has its material's
        // times its shape's. Sloped armour is thicker along the bullet's path.
        BlockArmorPropertiesProvider armour = BlockArmorPropertiesHandler.getProperties(state);
        List<BlockState> held = armour.containedBlockStates(level, state, pos, true);
        float toughness = (float) armour.toughness(level, state, pos, true);
        double facing = getDeltaMovement().normalize().reverse().dot(CBCUtils.getSurfaceNormalVector(level, hit));
        float along = toughness / (float) Math.max(facing, MIN_FACING);
        boolean grief = context.griefState() != CBCCfgMunitions.GriefState.NO_DAMAGE && toughness >= 0
                && state.getDestroySpeed(level, pos) >= 0 && ProjectileDamageHooks.canDamageTerrain(level, pos);
        boolean through = false;
        if (grief) {
            if (level.getBlockEntity(pos) instanceof OffsetBlockEntity part) {
                part.wear(((CannonProjectileAccessor) this).modernarsenal$getDamage());
            } else if (toughness <= SHOOT_THROUGH) {
                level.destroyBlock(pos, false);
                through = true;
            } else if (along <= breaking.limit()) {
                BulletChips.chip(level, pos, state, breaking.chip(along));
            }
        }
        Vec3 at = hit.getLocation();
        Vec3 back = getDeltaMovement().normalize().reverse();
        for (BlockState part : held) {
            context.addPlayedEffect(new ClientboundPlayBlockHitEffectPacket(part, getType(), false, true, at.x, at.y, at.z,
                    (float) back.x, (float) back.y, (float) back.z));
        }
        ImpactResult outcome = new ImpactResult(through ? ImpactResult.KinematicOutcome.PENETRATE
                : ImpactResult.KinematicOutcome.STOP, !through);
        onImpact(hit, outcome, context);
        result.setReturnValue(outcome);
    }
}
