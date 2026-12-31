package dev.modernarsenal.ponder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.mount.client.MountClient;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.client.ConnectorOverlay;
import dev.modernarsenal.optics.item.ConnectorTool;
import net.createmod.ponder.api.element.PonderOverlayElement;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.createmod.ponder.api.element.PonderSceneElement;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** A sight and its links in a scene, marked as the connector in the hand marks them in the world. */
final class LinkMarks extends PonderElementBase implements PonderSceneElement, PonderOverlayElement {

    private static final int WHITE = 0xFFFFFF;
    private static final float TEXT = 0.025F;
    private static final int PLATE = 0x80000000;
    /** Height of one label line, blocks. */
    private static final double LINE = 0.27;

    private record Mark(LinkType type, BlockPos pos, int number) {}

    private record Label(Vec3 at, Component text, int color) {}

    /** From where the blocks are in the structure to where the scene shows them. */
    private final Vec3 shift;
    private final List<Mark> marks = new ArrayList<>();
    private BlockPos sight;
    private final List<BlockPos> launchers = new ArrayList<>();
    private final Map<MountPart.Slot, BlockPos> carried = new EnumMap<>(MountPart.Slot.class);
    private BlockPos mount, pivot;
    private AABB cannon, monitor;
    private final List<BlockPos> stations = new ArrayList<>();
    private int active;
    /** What the lines over the hotbar say; null when the scene goes without them. */
    private ConnectorTool tool;
    private LinkType mode;

    LinkMarks(Vec3 shift) {
        this.shift = shift;
    }

    void clear() {
        deselect();
        tool = null;
        mode = LinkType.MODULE;
    }

    void deselect() {
        marks.clear();
        launchers.clear();
        carried.clear();
        mount = null;
        cannon = null;
        monitor = null;
        stations.clear();
        sight = null;
        active = 1;
    }

    /** Shows the lines over the hotbar with the connector in this mode. */
    void tool(ConnectorTool tool) {
        this.tool = tool;
    }

    void mode(LinkType mode) {
        this.mode = mode;
    }

    void launcher(BlockPos pos) {
        launchers.add(pos);
    }

    void mount(BlockPos pos) {
        mount = pos;
    }

    /** A bare cannon on the mount, and in it the block it turns about. */
    void cannon(AABB whole, BlockPos pivot) {
        cannon = whole;
        this.pivot = pivot;
    }

    void carried(MountPart.Slot slot, BlockPos pos) {
        carried.put(slot, pos);
    }

    void monitor(AABB screen) {
        monitor = screen;
    }

    void station(BlockPos pos) {
        stations.add(pos);
    }

    void sight(BlockPos pos) {
        sight = pos;
    }

    void link(LinkType type, BlockPos pos, int number) {
        marks.add(new Mark(type, pos, number));
        if (type == LinkType.MODULE) active = number;
    }

    void activate(int number) {
        active = number;
    }

    @Override
    public void tick(PonderScene scene) {
        if (sight != null) outline(scene, sight, WHITE);
        for (Mark mark : marks) outline(scene, mark.pos, ConnectorOverlay.color(mark.type));
        for (BlockPos launcher : launchers) outline(scene, launcher, ConnectorTool.ATGM.color);
        for (BlockPos station : stations) outline(scene, station, ConnectorTool.RADAR.color);
        if (monitor != null) scene.getOutliner().showAABB(List.of(this, "monitor"), monitor).colored(WHITE).lineWidth(ConnectorOverlay.OUTLINE);
        if (mount != null) outline(scene, mount, WHITE);
        carried.forEach((slot, pos) -> outline(scene, pos, MountClient.color(slot)));
        if (cannon == null) return;
        scene.getOutliner().showAABB(List.of(this, "cannon"), cannon).colored(MountClient.WEAPON).lineWidth(ConnectorOverlay.OUTLINE);
        scene.getOutliner().showAABB(List.of(this, "pivot"), new AABB(pivot).inflate(1 / 32.0)).colored(MountClient.PIVOT).lineWidth(ConnectorOverlay.OUTLINE);
    }

    private void outline(PonderScene scene, BlockPos pos, int color) {
        AABB box = ConnectorOverlay.box(scene.getWorld(), pos).move(shift);
        scene.getOutliner().showAABB(List.of(this, pos), box).colored(color).lineWidth(ConnectorOverlay.OUTLINE);
    }

    @Override
    public void renderFirst(PonderLevel world, MultiBufferSource buffers, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLayer(PonderLevel world, MultiBufferSource buffers, RenderType type, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLast(PonderLevel world, MultiBufferSource buffers, GuiGraphics graphics, float pt) {
        if (sight == null) return;
        List<Label> labels = new ArrayList<>();
        labels.add(new Label(above(sight, 0.8), Component.translatable("optics.modernarsenal.hint.sight"), WHITE));
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        Vector3f barrel = new Vector3f(0, 0, -1);
        for (Mark mark : marks) {
            int color = ConnectorOverlay.color(mark.type);
            Component name = Component.translatable(mark.type.translationKey());
            if (mark.type == LinkType.MODULE && world.getBlockEntity(mark.pos) instanceof OpticsModuleBlockEntity module) {
                ConnectorOverlay.straightArrow(pose, quads, module.eyeLocal(pt).add(shift), module.forwardLocal(), 1.5F, color);
                boolean on = mark.number == active;
                labels.add(new Label(over(world, mark.pos), Component.translatable(on ? "optics.modernarsenal.hint.station_active"
                        : "optics.modernarsenal.hint.station", mark.number), on ? WHITE : color));
            } else if (world.getBlockEntity(mark.pos) instanceof AbstractDynamicMotorBlockEntity motor) {
                ConnectorOverlay.turnArrow(pose, quads, mark.type, above(mark.pos, 0),
                        motor.renderAxis().step(), barrel, new Vector3f(0, 1, 0), color);
                labels.add(new Label(above(mark.pos, 1.2), Component.translatable(mark.type == LinkType.TURRET_BEARING
                        ? "optics.modernarsenal.hint.turret" : "optics.modernarsenal.hint.gun", name, mark.number), color));
            } else {
                // a mount is linked as the bearings, but goes by its own name
                Component part = mark.type == LinkType.GUN_BEARING ? world.getBlockState(mark.pos).getBlock().getName() : name;
                labels.add(new Label(over(world, mark.pos), Component.translatable("optics.modernarsenal.hint.part", part, mark.number), color));
            }
        }
        stack(labels);
        // the plates of all the labels first: a plate drawn along with its text covers it
        for (Label label : labels) draw(graphics.pose(), buffers, label, PLATE);
        if (buffers instanceof SuperRenderTypeBuffer batched) batched.draw();
        for (Label label : labels) draw(graphics.pose(), buffers, label, 0);
    }

    @Override
    public void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float pt) {
        if (tool == null) return;
        int channels = (int) marks.stream().filter(mark -> mark.type == LinkType.MODULE).count();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        ConnectorOverlay.hud(graphics, tool, mode, sight != null || !launchers.isEmpty() || mount != null || monitor != null, active, channels);
        graphics.pose().popPose();
    }

    /** Over a part where it stands now: a mount carries it off its cell. */
    private Vec3 over(PonderLevel world, BlockPos pos) {
        return ConnectorOverlay.box(world, pos).getCenter().add(shift).add(0, 0.9, 0);
    }

    /** Raises the labels that would lie on one below them. */
    private static void stack(List<Label> labels) {
        labels.sort(Comparator.comparingDouble(label -> label.at.y));
        for (int i = 1; i < labels.size(); i++) {
            Label label = labels.get(i);
            for (Label below : labels.subList(0, i)) {
                Vec3 off = label.at.subtract(below.at);
                if (Math.hypot(off.x, off.z) < 0.5 && off.y < LINE) label = new Label(label.at.add(0, LINE - off.y, 0), label.text, label.color);
            }
            labels.set(i, label);
        }
    }

    private Vec3 above(BlockPos pos, double height) {
        return Vec3.atCenterOf(pos).add(shift).add(0, height, 0);
    }

    /** The text flat on the screen over its point of the scene, over everything. */
    private static void draw(PoseStack ps, MultiBufferSource buffers, Label label, int plate) {
        Matrix4f scene = ps.last().pose();
        Vector3f at = scene.transformPosition(label.at.toVector3f());
        float scale = scene.getScale(new Vector3f()).x * TEXT;
        Matrix4f flat = new Matrix4f().translation(at).scale(scale, scale, 1);
        Font font = Minecraft.getInstance().font;
        font.drawInBatch(label.text, -font.width(label.text) / 2F, 0, 0xFF000000 | label.color, false, flat, buffers,
                Font.DisplayMode.SEE_THROUGH, plate, LightTexture.FULL_BRIGHT);
    }
}
