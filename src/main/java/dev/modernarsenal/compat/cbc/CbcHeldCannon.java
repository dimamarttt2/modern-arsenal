package dev.modernarsenal.compat.cbc;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.content.contraptions.AssemblyException;
import dev.modernarsenal.mount.HeldCannon;
import dev.modernarsenal.mount.Mount;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.mount.Seat;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;

import java.util.stream.Collectors;

/**
 * CBC's assembled cannon held by our mount: the mount's block entity is its controller through
 * {@code MountControllerMixin}, and what a cannon mount does for it is done here.
 */
public final class CbcHeldCannon implements HeldCannon {

    static final Kind KIND = new Kind() {

        @Override
        public boolean is(BlockState state) {
            return state.getBlock() instanceof CannonContraptionProviderBlock;
        }

        @Override
        public Shape survey(Level level, BlockPos at) throws AssemblyException {
            AbstractMountedCannonContraption cannon = gather(level, at);
            return new Shape(cannon.initialOrientation(), cannon.getBlocks().keySet().stream().map(at::offset).collect(Collectors.toSet()));
        }

        @Override
        public HeldCannon create(Mount mount) {
            return new CbcHeldCannon(mount);
        }
    };

    private final Mount mount;
    private PitchOrientedContraptionEntity entity;

    private CbcHeldCannon(Mount mount) {
        this.mount = mount;
    }

    /** The cannon the block belongs to; its blocks stay in the world. */
    private static AbstractMountedCannonContraption gather(Level level, BlockPos at) throws AssemblyException {
        AbstractMountedCannonContraption cannon = level.getBlockState(at).getBlock() instanceof CannonContraptionProviderBlock block
                ? block.getCannonContraption() : null;
        if (cannon == null || !cannon.assemble(level, at)) {
            throw new AssemblyException(Component.translatable("mount.modernarsenal.no_cannon"));
        }
        return cannon;
    }

    @Override
    public PitchOrientedContraptionEntity entity() {
        if (entity != null && !entity.isAlive()) entity = null;
        return entity;
    }

    /** CBC's entity finds its controller by itself, after a load too. */
    public void attach(PitchOrientedContraptionEntity entity) {
        this.entity = entity;
    }

    @Override
    public void assemble(BlockPos at) throws AssemblyException {
        Level level = mount.level();
        if (entity() != null || !(level.getBlockEntity(mount.pos()) instanceof ControlPitchContraption.Block controller)) return;
        AbstractMountedCannonContraption cannon = gather(level, at);
        cannon.removeBlocksFromWorld(level, BlockPos.ZERO);
        entity = PitchOrientedContraptionEntity.create(level, cannon, cannon.initialOrientation(), controller);
        rest();
        level.addFreshEntity(entity);
        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(level, mount.pos());
    }

    /** Back where its blocks stood, before they are put into the world. */
    public void rest() {
        BlockPos at = mount.part(MountPart.Slot.WEAPON);
        if (entity == null || at == null) return;
        entity.pitch = entity.prevPitch = 0;
        entity.yaw = entity.prevYaw = entity.getInitialOrientation().toYRot();
        ((RolledCannon) entity).modernarsenal$roll(0);
        entity.setXRot(entity.pitch);
        entity.setYRot(entity.yaw);
        entity.xRotO = entity.pitch;
        entity.yRotO = entity.yaw;
        entity.setPos(Vec3.atBottomCenterOf(at));
    }

    @Override
    public void takeApart() {
        PitchOrientedContraptionEntity cannon = entity();
        if (cannon == null || cannon.level().isClientSide) return;
        cannon.save(new CompoundTag());
        cannon.disassemble();
        entity = null;
        AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(mount.level(), mount.pos());
    }

    @Override
    public void carry(Seat seat) {
        MountedCannon.hold(entity(), seat, seat.of().getCenter());
    }

    @Override
    public void signal(int power, boolean toggled) {
        PitchOrientedContraptionEntity cannon = entity();
        if (cannon != null && cannon.level() instanceof ServerLevel level && cannon.getContraption() instanceof AbstractMountedCannonContraption gun) {
            gun.onRedstoneUpdate(level, cannon, toggled, power, cannon.getController());
        }
    }

    @Override
    public ItemStack insert(ItemStack stack, boolean simulate) {
        PitchOrientedContraptionEntity cannon = entity();
        if (cannon == null || !(cannon.getContraption() instanceof AbstractMountedCannonContraption gun)) return stack;
        Level level = mount.level();
        return new CannonMountPoint(CreateBuiltInRegistries.ARM_INTERACTION_POINT_TYPE.get(CreateBigCannons.resource("cannon_mount")),
                level, mount.pos(), level.getBlockState(mount.pos())).getInsertedResultAndDoSomething(stack, simulate, gun, cannon);
    }
}
