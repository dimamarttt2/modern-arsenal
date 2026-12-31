package dev.modernarsenal.offset.client;

import com.simibubi.create.AllItems;
import dev.modernarsenal.offset.Assembly;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

/**
 * The crosshair on offset parts. The vanilla pick only tests the shapes of the cells the ray crosses, so a part
 * moved a block or more away from its cell is missed. After the vanilla pick every loaded part is tested by its real
 * shape (on a Sable body, in that body's space); a part nearer than the vanilla hit takes the crosshair.
 */
public final class OffsetPick {

    public static void init() {
        // before Create, which takes right-clicks for a contraption (a CBC barrel) along the view ray
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, OffsetPick::onUse);
    }

    /** Right-click on a part under the crosshair is used on the part, not on a contraption in front of it. */
    private static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        if (!(mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof OffsetBlock)) return;
        ItemStack stack = mc.player.getItemInHand(event.getHand());
        // the wrench and held parts do as with any other block
        boolean bundle = mc.level.getBlockEntity(hit.getBlockPos()) instanceof Assembly assembly && assembly.count() > 0;
        if (!bundle && (AllItems.WRENCH.isIn(stack) || stack.getItem() instanceof BlockItem item && item.getBlock() instanceof OffsetBlock)) {
            return;
        }
        InteractionResult result = mc.gameMode.useItemOn(mc.player, event.getHand(), hit);
        if (result == InteractionResult.PASS) return;
        if (result.shouldSwing()) mc.player.swing(event.getHand());
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    public static void afterPick(float pt) {
        Minecraft mc = Minecraft.getInstance();
        Entity viewer = mc.getCameraEntity();
        if (viewer == null || mc.level == null || mc.player == null) return;
        Level level = mc.level;
        Vec3 eye = viewer.getEyePosition(pt);
        Vec3 look = viewer.getViewVector(pt);
        double reach = mc.player.blockInteractionRange();
        HitResult current = mc.hitResult;
        double best = current == null || current.getType() == HitResult.Type.MISS
                ? reach : Math.min(reach, inWorld(level, current.getLocation(), pt).distanceTo(eye));

        BlockHitResult picked = null;
        for (OffsetBlockEntity part : List.copyOf(OffsetBlockEntity.clientLoaded())) {
            if (part.getLevel() != level || part.isRemoved()) continue;
            BlockPos pos = part.getBlockPos();
            SubLevel body = Sable.HELPER.getContaining(level, Vec3.atCenterOf(pos));
            Pose3dc pose = body instanceof ClientSubLevel client ? client.renderPose(pt) : null;
            Vec3 from = pose == null ? eye : pose.transformPositionInverse(eye);
            Vec3 to = pose == null ? eye.add(look.scale(best)) : pose.transformPositionInverse(eye.add(look.scale(best)));
            VoxelShape shape = part.getBlockState().getShape(level, pos, CollisionContext.empty());
            BlockHitResult hit = shape.clip(from, to, pos);
            if (hit == null) continue;
            Vec3 world = pose == null ? hit.getLocation() : pose.transformPosition(hit.getLocation());
            double d = world.distanceTo(eye);
            if (d >= best) continue;
            best = d;
            // the server only accepts a hit point within a block of the clicked cell
            Vec3 at = hit.getLocation();
            Vec3 inCell = new Vec3(clamp(at.x, pos.getX()), clamp(at.y, pos.getY()), clamp(at.z, pos.getZ()));
            picked = new BlockHitResult(inCell, hit.getDirection(), pos, false);
        }
        if (picked != null) {
            mc.hitResult = picked;
            mc.crosshairPickEntity = null;
        }
    }

    /** A hit on a Sable body comes in the body's own block space, far from the eye. */
    private static Vec3 inWorld(Level level, Vec3 at, float pt) {
        return Sable.HELPER.getContaining(level, at) instanceof ClientSubLevel body ? body.renderPose(pt).transformPosition(at) : at;
    }

    private static double clamp(double v, int cell) {
        return Math.max(cell, Math.min(cell + 1, v));
    }

    private OffsetPick() {}
}
