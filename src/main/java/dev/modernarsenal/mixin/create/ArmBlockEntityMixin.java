package dev.modernarsenal.mixin.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmAngleTarget;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import dev.modernarsenal.optics.loader.ArmJob;
import dev.modernarsenal.optics.loader.FreePoint;
import dev.modernarsenal.optics.loader.LoaderArm;
import dev.modernarsenal.optics.loader.LoaderOrder;
import dev.modernarsenal.optics.loader.Loaders;
import dev.modernarsenal.optics.loader.Propellant;
import dev.modernarsenal.mount.MountPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * An arm with an order takes only the round it was told to, brings it only to the output it was told to, and carries a
 * round that is no longer wanted back to its source. It clears spent cartridges out of the breeches it feeds, into an
 * output that takes them or onto the ground, and runs errands ({@link ArmJob}) to places that are not its points.
 */
@Mixin(value = ArmBlockEntity.class, remap = false)
public abstract class ArmBlockEntityMixin implements LoaderArm {

    @Unique
    private static final String modernarsenal$TAG = "modernarsenal_loader", modernarsenal$FREE_TAG = "modernarsenal_free";
    /** A point index past any list of the arm's own: Create finds no point there, we give it ours. */
    @Unique
    private static final int modernarsenal$FREE = 10000;
    /** How often an idle arm looks for spent cartridges, ticks. */
    @Unique
    private static final int modernarsenal$SPENT_INTERVAL = 10;

    @Shadow
    List<ArmInteractionPoint> inputs;
    @Shadow
    List<ArmInteractionPoint> outputs;
    @Shadow
    float chasedPointProgress;
    @Shadow
    int chasedPointIndex;
    @Shadow
    ItemStack heldItem;
    @Shadow
    ArmBlockEntity.Phase phase;
    @Shadow
    ArmAngleTarget previousTarget;
    @Shadow
    float previousBaseAngle;
    @Shadow
    protected boolean redstoneLocked;

    @Unique
    private LoaderOrder modernarsenal$order;
    @Unique
    private ItemStack modernarsenal$lastRound = ItemStack.EMPTY;
    @Unique
    private ArmJob modernarsenal$job;
    @Unique
    private String modernarsenal$trouble = "";
    /** Where the arm reaches while its point index is {@link #modernarsenal$FREE}. */
    @Unique
    private FreePoint modernarsenal$free;
    @Unique
    private FreePoint modernarsenal$freeWas;
    @Unique
    private int modernarsenal$indexWas;
    @Unique
    private ArmBlockEntity.Phase modernarsenal$phaseWas;

    @Shadow
    protected abstract ArmInteractionPoint getTargetedInteractionPoint();

    @Shadow
    protected abstract boolean isOnCeiling();

    @Shadow
    protected abstract void selectIndex(boolean input, int index);

    @Override
    public LoaderOrder modernarsenal$order() {
        return modernarsenal$order;
    }

    @Override
    public void modernarsenal$order(LoaderOrder order) {
        if (LoaderOrder.same(order, modernarsenal$order)) return;
        boolean moved = order != null && modernarsenal$order != null && order.target() != modernarsenal$order.target();
        modernarsenal$order = order;
        if (modernarsenal$job != null) {
            modernarsenal$self().setChanged();
            return;
        }
        boolean wanted = order == null || order.wants(heldItem);
        boolean carrying = phase == ArmBlockEntity.Phase.MOVE_TO_OUTPUT && (!wanted || moved);
        boolean returning = phase == ArmBlockEntity.Phase.MOVE_TO_INPUT && wanted;
        if (!heldItem.isEmpty() && (carrying || returning)) modernarsenal$turnTo(ArmBlockEntity.Phase.SEARCH_OUTPUTS);
        else modernarsenal$self().setChanged();
    }

    @Override
    public List<ArmInteractionPoint> modernarsenal$inputs() {
        return inputs;
    }

    @Override
    public List<ArmInteractionPoint> modernarsenal$outputs() {
        return outputs;
    }

    @Override
    public ItemStack modernarsenal$held() {
        return heldItem;
    }

    @Override
    public ArmBlockEntity.Phase modernarsenal$phase() {
        return phase;
    }

    @Override
    public float modernarsenal$progress() {
        return chasedPointProgress;
    }

    @Override
    public ArmJob modernarsenal$job() {
        return modernarsenal$job;
    }

    @Override
    public String modernarsenal$trouble() {
        return modernarsenal$trouble;
    }

    @Override
    public void modernarsenal$free() {
        modernarsenal$trouble = "";
        if (modernarsenal$job == null) return;
        modernarsenal$job = null;
        modernarsenal$turnTo(heldItem.isEmpty() ? ArmBlockEntity.Phase.SEARCH_INPUTS : ArmBlockEntity.Phase.SEARCH_OUTPUTS);
    }

    @Override
    public void modernarsenal$job(ArmJob job) {
        ServerLevel level = (ServerLevel) modernarsenal$self().getLevel();
        BlockPos pos = modernarsenal$self().getBlockPos();
        if (modernarsenal$job != null && chasedPointIndex == modernarsenal$FREE && job.sameAs(modernarsenal$job)) return;
        if (job.from() != null && !heldItem.isEmpty()) throw new IllegalArgumentException("the arm holds " + Loaders.id(heldItem));
        if (job.from() == null && heldItem.isEmpty()) throw new IllegalArgumentException("the arm holds nothing");
        if (job.from() != null && !ArmJob.inReach(level, pos, job.from()) || job.to() != null && !ArmJob.inReach(level, pos, job.to())) {
            throw new IllegalArgumentException("out of the arm's reach");
        }
        modernarsenal$job = job;
        modernarsenal$trouble = "";
        modernarsenal$reach(level, job.from() != null);
    }

    @Unique
    private void modernarsenal$reach(ServerLevel level, boolean from) {
        ArmJob job = modernarsenal$job;
        modernarsenal$free = new FreePoint(level, ArmJob.forArm(level, modernarsenal$self().getBlockPos(), from ? job.from() : job.to()));
        phase = from ? ArmBlockEntity.Phase.MOVE_TO_INPUT : ArmBlockEntity.Phase.MOVE_TO_OUTPUT;
        chasedPointProgress = 0;
        chasedPointIndex = modernarsenal$FREE;
        modernarsenal$self().sendData();
        modernarsenal$self().setChanged();
    }

    /** At the job's place: the vehicle may have carried it out of reach meanwhile. */
    @Unique
    private void modernarsenal$arrive(boolean from) {
        ServerLevel level = (ServerLevel) modernarsenal$self().getLevel();
        ArmJob job = modernarsenal$job;
        boolean near = ArmJob.inReach(level, modernarsenal$self().getBlockPos(), from ? job.from() : job.to());
        if (from) {
            if (near) heldItem = job.take(level, modernarsenal$self());
            if (heldItem.isEmpty()) {
                modernarsenal$job = null;
                modernarsenal$trouble = near ? "nothing to take" : "out of the arm's reach";
                modernarsenal$turnTo(ArmBlockEntity.Phase.SEARCH_INPUTS);
            } else if (job.to() != null) {
                modernarsenal$reach(level, false);
            } else {
                modernarsenal$turnTo(ArmBlockEntity.Phase.SEARCH_OUTPUTS);
            }
            return;
        }
        boolean spentBefore = Propellant.get().isSpent(heldItem);
        if (near) heldItem = job.put(level, modernarsenal$self(), heldItem);
        if (!spentBefore && Propellant.get().isSpent(heldItem)) {
            // the breech took the round and gave its spent cartridge
            modernarsenal$job = null;
            modernarsenal$dispose();
            return;
        }
        if (heldItem.isEmpty()) {
            modernarsenal$job = null;
        } else {
            // held until told where else to put it
            modernarsenal$job = new ArmJob(null, null, "", 0);
            modernarsenal$trouble = near ? "no room there" : "out of the arm's reach";
        }
        modernarsenal$turnTo(heldItem.isEmpty() ? ArmBlockEntity.Phase.SEARCH_INPUTS : ArmBlockEntity.Phase.SEARCH_OUTPUTS);
    }

    @Inject(method = "getTargetedInteractionPoint", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$freePoint(CallbackInfoReturnable<ArmInteractionPoint> cir) {
        if (chasedPointIndex == modernarsenal$FREE) cir.setReturnValue(modernarsenal$free);
    }

    /** An idle arm under orders goes for the spent cartridges of the weapons it feeds. */
    @Inject(method = "searchForItem", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$clearBreech(CallbackInfo ci) {
        if (modernarsenal$job != null) {
            ci.cancel();
            return;
        }
        LoaderOrder order = modernarsenal$order;
        if (order == null || order.on() || redstoneLocked || !(modernarsenal$self().getLevel() instanceof ServerLevel level)
                || level.getGameTime() % modernarsenal$SPENT_INTERVAL != 0) return;
        for (int i = 0; i < outputs.size(); i++) {
            ArmInteractionPoint point = outputs.get(i);
            if (!point.isValid() || Propellant.get().takeSpent(level, MountPoint.weapon(point), true).isEmpty()) continue;
            selectIndex(false, i);
            ci.cancel();
            return;
        }
    }

    @Unique
    private ArmBlockEntity modernarsenal$self() {
        return (ArmBlockEntity) (Object) this;
    }

    @Unique
    private void modernarsenal$turnTo(ArmBlockEntity.Phase next) {
        phase = next;
        chasedPointProgress = 0;
        chasedPointIndex = -1;
        modernarsenal$self().sendData();
        modernarsenal$self().setChanged();
    }

    @WrapOperation(method = "getDistributableAmount", at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/mechanicalArm/ArmInteractionPoint;extract(Lcom/simibubi/create/content/kinetics/mechanicalArm/ArmBlockEntity;IZ)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack modernarsenal$take(ArmInteractionPoint point, ArmBlockEntity arm, int slot, boolean simulate, Operation<ItemStack> original) {
        ItemStack found = original.call(point, arm, slot, simulate);
        LoaderOrder order = modernarsenal$order;
        if (order == null) return found;
        if (!order.wants(found)) return ItemStack.EMPTY;
        return order.single() && LoaderOrder.isRound(found) ? found.copyWithCount(1) : found;
    }

    @WrapOperation(method = {"simulateInsertion", "searchForDestination"}, at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/mechanicalArm/ArmInteractionPoint;insert(Lcom/simibubi/create/content/kinetics/mechanicalArm/ArmBlockEntity;Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack modernarsenal$bring(ArmInteractionPoint point, ArmBlockEntity arm, ItemStack stack, boolean simulate, Operation<ItemStack> original) {
        LoaderOrder order = modernarsenal$order;
        if (order != null && outputs.indexOf(point) != order.target() - 1
                && (order.target() > 0 || Propellant.get().isBin(arm, point))) return stack;
        return original.call(point, arm, stack, simulate);
    }

    @Inject(method = "searchForDestination", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$giveBack(CallbackInfo ci) {
        if (modernarsenal$job != null) {
            ci.cancel();
            return;
        }
        if (modernarsenal$order == null || heldItem.isEmpty()) return;
        if (Propellant.get().isSpent(heldItem)) {
            ci.cancel();
            modernarsenal$dispose();
            return;
        }
        if (modernarsenal$order.wants(heldItem)) return;
        ci.cancel();
        for (int i = 0; i < inputs.size(); i++) {
            ArmInteractionPoint point = inputs.get(i);
            if (!point.isValid() || !point.insert(modernarsenal$self(), heldItem.copy(), true).isEmpty()) continue;
            selectIndex(true, i);
            return;
        }
    }

    @Unique
    private void modernarsenal$dispose() {
        for (int i = 0; i < outputs.size(); i++) {
            ArmInteractionPoint point = outputs.get(i);
            if (!point.isValid() || !point.insert(modernarsenal$self(), heldItem.copy(), true).isEmpty()) continue;
            selectIndex(false, i);
            return;
        }
        ServerLevel level = (ServerLevel) modernarsenal$self().getLevel();
        modernarsenal$job = ArmJob.toss(level, modernarsenal$self().getBlockPos(), outputs.isEmpty() ? null : outputs.getFirst().getPos());
        modernarsenal$reach(level, false);
    }

    /** Create's arm comes to a source empty-handed; ours may bring a round back. */
    @Inject(method = "collectItem", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$putBack(CallbackInfo ci) {
        if (modernarsenal$job != null) {
            ci.cancel();
            modernarsenal$arrive(true);
            return;
        }
        if (heldItem.isEmpty()) return;
        ci.cancel();
        ArmInteractionPoint point = getTargetedInteractionPoint();
        if (point != null && point.isValid()) heldItem = point.insert(modernarsenal$self(), heldItem.copy(), false);
        modernarsenal$turnTo(heldItem.isEmpty() ? ArmBlockEntity.Phase.SEARCH_INPUTS : ArmBlockEntity.Phase.SEARCH_OUTPUTS);
    }

    @Inject(method = "depositItem", at = @At("HEAD"), cancellable = true)
    private void modernarsenal$beforeDeposit(CallbackInfo ci) {
        modernarsenal$lastRound = ItemStack.EMPTY;
        if (modernarsenal$job != null) {
            ci.cancel();
            modernarsenal$arrive(false);
            return;
        }
        if (modernarsenal$order == null) return;
        if (heldItem.isEmpty()) {
            // sent empty-handed: for the spent cartridge
            ci.cancel();
            ArmInteractionPoint point = getTargetedInteractionPoint();
            if (point != null) heldItem = Propellant.get().takeSpent((ServerLevel) modernarsenal$self().getLevel(), MountPoint.weapon(point), false);
            modernarsenal$turnTo(heldItem.isEmpty() ? ArmBlockEntity.Phase.SEARCH_INPUTS : ArmBlockEntity.Phase.SEARCH_OUTPUTS);
            return;
        }
        if (modernarsenal$order.single() && LoaderOrder.isRound(heldItem)) modernarsenal$lastRound = heldItem.copy();
    }

    @Inject(method = "depositItem", at = @At("RETURN"))
    private void modernarsenal$afterDeposit(CallbackInfo ci) {
        // a breech with a spent cartridge gives it for the round, so the claw need not be empty
        if (!modernarsenal$lastRound.isEmpty() && modernarsenal$order != null
                && !ItemStack.isSameItemSameComponents(heldItem, modernarsenal$lastRound)) modernarsenal$order = modernarsenal$order.stopped();
        modernarsenal$lastRound = ItemStack.EMPTY;
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void modernarsenal$write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket) {
            if (modernarsenal$order != null) tag.put(modernarsenal$TAG, modernarsenal$order.save(registries));
        } else if (modernarsenal$free != null && chasedPointIndex == modernarsenal$FREE) {
            ListTag at = new ListTag();
            for (double v : new double[]{modernarsenal$free.at().x, modernarsenal$free.at().y, modernarsenal$free.at().z}) at.add(DoubleTag.valueOf(v));
            tag.put(modernarsenal$FREE_TAG, at);
        }
    }

    @Inject(method = "read", at = @At("HEAD"))
    private void modernarsenal$beforeRead(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket) return;
        modernarsenal$indexWas = chasedPointIndex;
        modernarsenal$phaseWas = phase;
        modernarsenal$freeWas = modernarsenal$free;
        ListTag at = tag.getList(modernarsenal$FREE_TAG, Tag.TAG_DOUBLE);
        modernarsenal$free = at.size() == 3 ? new FreePoint(modernarsenal$self().getLevel(), new Vec3(at.getDouble(0), at.getDouble(1), at.getDouble(2))) : null;
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void modernarsenal$read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) {
            // Create starts the next swing from the point it knows it was at; ours is not among them
            if (modernarsenal$indexWas == modernarsenal$FREE && modernarsenal$freeWas != null
                    && (chasedPointIndex != modernarsenal$indexWas || phase != modernarsenal$phaseWas)) {
                previousTarget = modernarsenal$freeWas.getTargetAngles(modernarsenal$self().getBlockPos(), isOnCeiling());
                previousBaseAngle = ((ArmAngleTargetAccessor) (Object) previousTarget).modernarsenal$baseAngle();
            }
            return;
        }
        modernarsenal$order = tag.contains(modernarsenal$TAG) ? LoaderOrder.load(tag.getCompound(modernarsenal$TAG), registries) : null;
    }
}
