package dev.modernarsenal.compat.qmodeling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.modernarsenal.compat.qmodeling.MountBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qwxon.qmodeling.block.entity.WorkspacePartData;
import qwxon.qmodeling.client.WorkspaceClientSelection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The blocks of the mount open in the editor. Each part has a {@link Picture} of its own, so moving one leaves the
 * others as they are; what plays or turns to the camera is drawn anew every frame.
 */
final class EditedModel {

    /** Draws parts of the mount into the buffers. */
    @FunctionalInterface
    interface Blocks {
        void draw(List<WorkspacePartData> parts, PoseStack pose, MultiBufferSource buffers, int light);
    }

    /** All that changes how a part looks; {@code data} covers its state and block data. */
    private record Look(WorkspacePartData part, long data, BlockState state, Vec3 position, Vec3 rotation, Vec3 scale, boolean visible) {
        static Look of(WorkspacePartData p) {
            return new Look(p, p.getRenderDataRevision(), p.getBlockState(), p.getPosition(), p.getRotation(), p.getScale(), p.isVisible());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Look l && part == l.part && data == l.data && state == l.state && visible == l.visible
                    && position.equals(l.position) && rotation.equals(l.rotation) && scale.equals(l.scale);
        }

        @Override
        public int hashCode() {
            return part.getId().hashCode();
        }
    }

    private record Shot(Look look, UUID bone, long taken, Picture picture) {}

    /** A part that drew nothing may still wait for its block's data: looked at again this often, ticks. */
    private static final int RETRY = 20;

    private MountBlockEntity mount;
    private Map<UUID, Shot> shots = new HashMap<>();
    private List<Look> bones = List.of();
    private boolean scaleMode;

    void clear(MountBlockEntity closed) {
        if (mount != closed) return;
        mount = null;
        shots.clear();
    }

    void draw(MountBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light, Blocks blocks) {
        boolean preview = WorkspaceClientSelection.hasAnimationPreview(be.getBlockPos());
        boolean otherModel = !preview && be.isRedstoneMode() && be.getActiveRenderedModelIndex() != be.getRedstoneEditingModelIndex();
        List<WorkspacePartData> parts = otherModel ? be.getRenderedPartsView() : be.getPartsView();
        if (preview || be.getRenderableAnimationSlot() >= 0) {
            blocks.draw(parts, pose, buffers, light);
        } else {
            still(be, parts, pose, buffers, light, blocks);
        }
        // the arrows and outlines come over the blocks
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(RenderType.cutout());
            source.endBatch(RenderType.translucent());
        }
    }

    private void still(MountBlockEntity be, List<WorkspacePartData> parts, PoseStack pose, MultiBufferSource buffers, int light, Blocks blocks) {
        List<WorkspacePartData> boneParts = parts.stream().filter(WorkspacePartData::isBonePart).toList();
        List<Look> boneLooks = boneParts.stream().map(Look::of).toList();
        if (mount != be || scaleMode != be.isYuushyaScaleMode() || !bones.equals(boneLooks)) shots.clear();
        mount = be;
        scaleMode = be.isYuushyaScaleMode();
        bones = boneLooks;
        long now = be.getLevel().getGameTime();
        Map<UUID, Shot> kept = new HashMap<>();
        for (WorkspacePartData part : parts) {
            if (part.isBonePart()) continue;
            if (part.isBillboard()) {
                blocks.draw(with(boneParts, part), pose, buffers, light);
                continue;
            }
            Look look = Look.of(part);
            UUID bone = part.getParentBoneId();
            Shot shot = shots.get(part.getId());
            if (shot == null || !shot.look.equals(look) || !Objects.equals(shot.bone, bone)
                    || shot.picture.empty() && now - shot.taken >= RETRY) {
                Picture picture = new Picture();
                blocks.draw(with(boneParts, part), new PoseStack(), picture, LightTexture.FULL_BRIGHT);
                picture.close();
                shot = new Shot(look, bone, now, picture);
            }
            kept.put(part.getId(), shot);
            shot.picture.draw(pose.last(), buffers, light, be.getLevel(), false);
        }
        shots = kept;
    }

    private static List<WorkspacePartData> with(List<WorkspacePartData> bones, WorkspacePartData part) {
        List<WorkspacePartData> all = new ArrayList<>(bones);
        all.add(part);
        return all;
    }
}
