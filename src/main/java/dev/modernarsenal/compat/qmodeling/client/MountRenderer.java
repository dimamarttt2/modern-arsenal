package dev.modernarsenal.compat.qmodeling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.compat.qmodeling.MountBlockEntity;
import dev.modernarsenal.compat.qmodeling.MountFolders;
import dev.modernarsenal.compat.qmodeling.QModelingMounts;
import dev.modernarsenal.compat.qmodeling.mixin.WorkspaceRendererAccessor;
import dev.modernarsenal.mount.Mount;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import qwxon.qmodeling.block.entity.WorkspaceBlockEntity;
import qwxon.qmodeling.block.entity.WorkspacePartData;
import qwxon.qmodeling.client.WorkspaceClientSelection;
import qwxon.qmodeling.client.render.WorkspaceBlockEntityRenderer;
import qwxon.qmodeling.client.render.WorkspaceBlueprintPreviewScope;
import qwxon.qmodeling.registry.ModBlocks;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A mount's workspace in three groups: what stands, what turns, and what lifts too. qModeling draws a workspace whole, so
 * its renderer draws each group into a {@link Picture}, taken anew when the model is edited, and the pictures are what
 * moves. In the editor the model stands at zero: its blocks are an {@link EditedModel}, the rest is qModeling's. While an animation plays the groups are
 * drawn by its renderer every frame.
 */
public final class MountRenderer implements BlockEntityRenderer<MountBlockEntity> {

    enum Group {
        STAND, TURN, LIFT;

        static Group of(String folder, boolean full) {
            return folder.equals(MountFolders.PITCH) ? LIFT : full && folder.equals(MountFolders.YAW) ? TURN : STAND;
        }
    }

    /** Some of the mount's parts, for a renderer that takes a workspace. */
    private static final class Cut extends WorkspaceBlockEntity {
        private final MountBlockEntity mount;
        private final List<WorkspacePartData> parts;

        Cut(MountBlockEntity mount, Group group) {
            this(mount, mount.getRenderedPartsView().stream().filter(p -> Group.of(p.getFolder(), mount.mount().full) == group).toList());
        }

        Cut(MountBlockEntity mount, List<WorkspacePartData> parts) {
            super(mount.getBlockPos(), ModBlocks.WORKSPACE.get().defaultBlockState());
            this.mount = mount;
            this.parts = parts;
            setLevel(mount.getLevel());
        }

        @Override
        public List<WorkspacePartData> getRenderedPartsView() {
            return parts;
        }

        @Override
        public long getFlywheelRenderRevision() {
            return mount.getFlywheelRenderRevision();
        }

        @Override
        public int getRenderableAnimationSlot() {
            return mount.getRenderableAnimationSlot();
        }

        @Override
        public float getActiveAnimationTime(float partialTick) {
            return mount.getActiveAnimationTime(partialTick);
        }

        @Override
        public boolean isYuushyaScaleMode() {
            return mount.isYuushyaScaleMode();
        }
    }

    record Pictures(long revision, long taken, Picture[] groups) {

        private boolean empty() {
            for (Picture group : groups) if (!group.empty()) return false;
            return true;
        }
    }

    private static final ModelResourceLocation BASE = part("base"), FEET = part("feet"), TURRET = part("turret"), CRADLE = part("cradle");
    /** A model that drew nothing may still wait for its blocks' data: looked at again this often, ticks. */
    private static final int RETRY = 20;

    private static final Map<MountBlockEntity, Pictures> PICTURES = Collections.synchronizedMap(new WeakHashMap<>());

    private final WorkspaceBlockEntityRenderer workspaces;
    private final EditedModel edited = new EditedModel();

    private MountRenderer(BlockEntityRendererProvider.Context context) {
        workspaces = new WorkspaceBlockEntityRenderer(context);
    }

    private static ModelResourceLocation part(String name) {
        return ModelResourceLocation.standalone(ModernArsenal.id("block/mount_" + name));
    }

    public static void init(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) ->
                e.registerBlockEntityRenderer(QModelingMounts.MOUNT_BE.get(), MountRenderer::new));
        modBus.addListener((ModelEvent.RegisterAdditional e) -> List.of(BASE, FEET, TURRET, CRADLE).forEach(e::register));
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() ->
                SimpleBlockEntityVisualizer.builder(QModelingMounts.MOUNT_BE.get()).factory(MountVisual::new)
                        .skipVanillaRender(mount -> false).apply()));
        modBus.addListener((RegisterClientReloadListenersEvent e) ->
                e.registerReloadListener((ResourceManagerReloadListener) manager -> PICTURES.clear()));
    }

    /** Null while nothing of the mount is shown as pictures. */
    static Pictures pictures(MountBlockEntity mount) {
        return WorkspaceClientSelection.isWorkspaceActive(mount.getBlockPos()) || mount.getRenderableAnimationSlot() >= 0 ? null : PICTURES.get(mount);
    }

    @Override
    public void render(MountBlockEntity mount, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        boolean editing = WorkspaceClientSelection.isWorkspaceActive(mount.getBlockPos());
        mount.mount().rest(editing);
        if (editing) {
            edited.draw(mount, pose, buffers, light, (parts, at, out, lit) -> diagram(() ->
                    ((WorkspaceRendererAccessor) workspaces).modernarsenal$blocks(new Cut(mount, parts), partialTick, at, out, lit, overlay)));
            workspaces.render(mount, partialTick, pose, buffers, light, overlay);
            AxisLines.draw(mount.mount(), pose, buffers);
            return;
        }
        edited.clear(mount);
        if (mount.getRenderedPartsView().isEmpty()) {
            PICTURES.remove(mount);
            stock(mount, partialTick, pose, buffers, light, overlay);
            return;
        }
        boolean animated = mount.getRenderableAnimationSlot() >= 0;
        Pictures pictures = animated ? null : take(mount, partialTick);
        for (Group group : Group.values()) {
            pose.pushPose();
            place(pose, mount.mount(), group, partialTick);
            if (animated) direct(new Cut(mount, group), partialTick, pose, buffers, light, overlay);
            else pictures.groups[group.ordinal()].draw(pose.last(), buffers, light, mount.getLevel(), BackendManager.isBackendOn());
            pose.popPose();
        }
    }

    private Pictures take(MountBlockEntity mount, float partialTick) {
        Pictures last = PICTURES.get(mount);
        long revision = mount.getFlywheelRenderRevision(), now = mount.getLevel().getGameTime();
        if (last != null && last.revision == revision && (!last.empty() || now - last.taken < RETRY)) return last;
        Picture[] groups = new Picture[Group.values().length];
        for (Group group : Group.values()) {
            Picture picture = groups[group.ordinal()] = new Picture();
            direct(new Cut(mount, group), partialTick, new PoseStack(), picture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            picture.close();
        }
        Pictures pictures = new Pictures(revision, now, groups);
        PICTURES.put(mount, pictures);
        return pictures;
    }

    /** With qModeling's own geometry, which it otherwise leaves to Flywheel. */
    private void direct(Cut cut, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        diagram(() -> workspaces.render(cut, partialTick, pose, buffers, light, overlay));
    }

    private static void diagram(Runnable draw) {
        WorkspaceBlueprintPreviewScope.enterDiagram();
        try {
            draw.run();
        } finally {
            WorkspaceBlueprintPreviewScope.exitDiagram();
        }
    }

    /** From the mount's cell to the same cell turned with the group. */
    static void place(PoseStack pose, Mount mount, Group group, float partialTick) {
        if (group == Group.STAND) return;
        Quaternionf frame = mount.frame();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(frame);
        about(pose, mount.yawAxis(), mount.yawed(partialTick));
        if (group == Group.LIFT) about(pose, mount.pitchAxis(), mount.lifted(partialTick));
        Vector3f off = mount.carriedOff();
        pose.translate(off.x, off.y, off.z);
        pose.mulPose(new Quaternionf(frame).conjugate());
        pose.translate(-0.5, -0.5, -0.5);
    }

    private static void about(PoseStack pose, Vector3f axis, Quaternionf turn) {
        pose.translate(axis.x, axis.y, axis.z);
        pose.mulPose(turn);
        pose.translate(-axis.x, -axis.y, -axis.z);
    }

    /** The plain mount, shown until something is built in its workspace. */
    private static void stock(MountBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Mount mount = be.mount();
        for (Group group : Group.values()) {
            pose.pushPose();
            place(pose, mount, group, partialTick);
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(mount.frame());
            if (group != Group.STAND) pose.mulPose(mount.headed());
            pose.translate(-0.5, -0.5, -0.5);
            Minecraft mc = Minecraft.getInstance();
            mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), be.getBlockState(),
                    mc.getModelManager().getModel(group == Group.STAND ? mount.full ? BASE : FEET : group == Group.TURN ? TURRET : CRADLE), 1F, 1F, 1F, light, overlay);
            pose.popPose();
        }
    }

    /** The model at zero, and anywhere it can turn to. */
    @Override
    public AABB getRenderBoundingBox(MountBlockEntity mount) {
        AABB box = mount.getRenderBoundingBox();
        double reach = Math.max(Math.max(box.getXsize(), box.getYsize()), box.getZsize()) + mount.mount().pitchAxis().length() + mount.mount().carriedOff().length();
        return AABB.ofSize(mount.getBlockPos().getCenter(), 2 * reach, 2 * reach, 2 * reach);
    }

    @Override
    public boolean shouldRenderOffScreen(MountBlockEntity mount) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return workspaces.getViewDistance();
    }
}
