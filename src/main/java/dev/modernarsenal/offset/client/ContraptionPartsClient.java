package dev.modernarsenal.offset.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ContraptionHandlerClient;
import dev.modernarsenal.offset.ContraptionPartPacket;
import dev.modernarsenal.offset.ContraptionParts;
import dev.modernarsenal.offset.OffsetBlock;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.createmod.catnip.data.Couple;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import java.util.Optional;

/**
 * Right-click a contraption with an offset part (a machine gun) to put it on the face you aim at; an outline shows
 * where it will stand. Right-click such a part with a Create wrench to take it off; the outline shows which one.
 */
public final class ContraptionPartsClient {

    private static final int PLACE = 0x60E060;
    private static final int BLOCKED = 0xE84848;
    private static final int TAKE = 0xFFA030;
    private static final float THICK = 1 / 48F;

    public static void init() {
        // Before Create, which hands every right-click on a contraption to the contraption itself
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ContraptionPartsClient::onInteraction);
        NeoForge.EVENT_BUS.addListener(ContraptionPartsClient::onRender);
    }

    /** A block of a contraption under the crosshair. */
    public record Hit(AbstractContraptionEntity entity, BlockPos pos, Direction face) {}

    /** Where the held part would go: its cell, its shape there, and whether the cell is free. */
    private record Placement(AbstractContraptionEntity entity, BlockPos pos, VoxelShape shape, boolean free) {}

    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!event.isUseItem() || player == null || player.isSpectator() || mc.level == null) return;
        ItemStack stack = player.getItemInHand(event.getHand());
        if (AllItems.WRENCH.isIn(stack)) {
            Hit part = aimedPart(player);
            if (part == null) return;
            send(part, event.getHand(), true);
        } else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof OffsetBlock) {
            Hit hit = aimed(player);
            if (hit == null) return;
            send(hit, event.getHand(), false);
        } else {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    private static void send(Hit hit, InteractionHand hand, boolean remove) {
        PacketDistributor.sendToServer(new ContraptionPartPacket(hit.entity.getId(), hit.pos, hit.face, hand, remove));
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator()) return;
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        AbstractContraptionEntity entity;
        VoxelShape shape;
        int color;
        if (AllItems.WRENCH.isIn(player.getMainHandItem()) || AllItems.WRENCH.isIn(player.getOffhandItem())) {
            Hit part = aimedPart(player);
            if (part == null) return;
            entity = part.entity;
            shape = partShape(part.entity, part.pos);
            color = TAKE;
        } else {
            Optional<Placement> placement = placement(player);
            if (placement.isEmpty()) return;
            entity = placement.get().entity;
            shape = placement.get().shape;
            color = placement.get().free ? PLACE : BLOCKED;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        BufferBuilder quads = Lines.begin();
        for (AABB box : shape.toAabbs()) Lines.box(m, quads, box, local -> world(entity, local, pt), THICK, color);
        ps.popPose();
        Lines.draw(quads);
    }

    /** The held part's cell next to the aimed contraption block, facing as the server will set it. */
    private static Optional<Placement> placement(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (!(player.getItemInHand(hand).getItem() instanceof BlockItem item)
                    || !(item.getBlock() instanceof OffsetBlock block)) continue;
            Hit hit = aimed(player);
            if (hit == null) return Optional.empty();
            BlockPos pos = hit.pos.relative(hit.face);
            BlockState state = block.defaultBlockState()
                    .setValue(OffsetBlock.FACING, ContraptionParts.facing(hit.entity, player.getLookAngle()));
            boolean free = !hit.entity.getContraption().getBlocks().containsKey(pos);
            return Optional.of(new Placement(hit.entity, pos, block.partShape(state).move(pos.getX(), pos.getY(), pos.getZ()), free));
        }
        return Optional.empty();
    }

    /** The contraption block under the crosshair, nearest first, within reach. */
    private static Hit aimed(LocalPlayer player) {
        Couple<Vec3> ray = ContraptionHandlerClient.getRayInputs(player);
        Vec3 eye = player.getEyePosition();
        Hit best = null;
        double nearest = ContraptionParts.REACH;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof AbstractContraptionEntity carrier) || carrier.getContraption() == null) continue;
            BlockHitResult hit = ContraptionHandlerClient.rayTraceContraption(ray.getFirst(), ray.getSecond(), carrier);
            if (hit == null || hit.getType() == HitResult.Type.MISS) continue;
            double distance = ContraptionParts.toWorld(carrier, hit.getLocation(), 1F).distanceTo(eye);
            if (distance < nearest) {
                nearest = distance;
                best = new Hit(carrier, hit.getBlockPos(), hit.getDirection());
            }
        }
        return best;
    }

    /** The carried part whose hitbox (at its offset) the crosshair meets first. */
    /** The carried part the player's view ray hits, by its real shape, or null. */
    public static Hit aimedPart(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(ContraptionParts.REACH));
        Hit best = null;
        double nearest = Double.MAX_VALUE;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof AbstractContraptionEntity carrier) || carrier.getContraption() == null) continue;
            Vec3 from = ContraptionParts.toLocal(carrier, eye, 1F);
            Vec3 to = ContraptionParts.toLocal(carrier, end, 1F);
            for (BlockPos pos : carrier.getContraption().getBlocks().keySet()) {
                VoxelShape shape = partShape(carrier, pos);
                if (shape.isEmpty()) continue;
                for (AABB box : shape.toAabbs()) {
                    Optional<Vec3> at = box.clip(from, to);
                    if (at.isPresent() && at.get().distanceToSqr(from) < nearest) {
                        nearest = at.get().distanceToSqr(from);
                        best = new Hit(carrier, pos, Direction.UP);
                    }
                }
            }
        }
        return best;
    }

    /** A carried part's hitbox at its offset, in the contraption's block space; empty for other blocks. */
    private static VoxelShape partShape(AbstractContraptionEntity carrier, BlockPos pos) {
        var info = carrier.getContraption().getBlocks().get(pos);
        if (info == null || !(info.state().getBlock() instanceof OffsetBlock block)) return Shapes.empty();
        OffsetBlockEntity part = carrier.getContraption().getBlockEntityClientSide(pos) instanceof OffsetBlockEntity p ? p : null;
        Vec3 offset = part == null ? Vec3.ZERO : part.offset();
        VoxelShape shape = block.partShape(info.state());
        return (part == null ? shape : OffsetBlock.turned(shape, part.turn())).move(pos.getX() + offset.x, pos.getY() + offset.y, pos.getZ() + offset.z);
    }

    /** A point of the contraption, in its block space, where it is drawn this frame. */
    private static Vec3 world(AbstractContraptionEntity entity, Vec3 local, float pt) {
        Vec3 plot = entity.toGlobalVector(local, pt);
        SubLevel body = Sable.HELPER.getContaining(entity.level(), plot);
        return body instanceof ClientSubLevel client ? client.renderPose(pt).transformPosition(plot) : plot;
    }

    private ContraptionPartsClient() {}
}
