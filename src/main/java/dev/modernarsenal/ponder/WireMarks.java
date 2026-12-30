package dev.modernarsenal.ponder;

import dev.modernarsenal.optics.client.ConnectorOverlay;
import net.createmod.ponder.api.element.PonderOverlayElement;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Synaxis's controller wires in a scene, drawn and coloured as its cable shows them in the hand. */
final class WireMarks extends PonderElementBase implements PonderOverlayElement {

    private static final int SOURCE = 0x2F9BFF, FACE = 0x44D17A, FACE_OTHER = 0x555555, WIRE = 0xFF3B30, WIRE_OTHER = 0x666666, TEXT = 0x55FFFF;

    private record Wire(BlockPos to, Direction face, String signal) {}

    private final List<Wire> wires = new ArrayList<>();
    private BlockPos source;
    private String signal;

    void clear() {
        wires.clear();
        source = null;
    }

    void source(BlockPos pos, String first) {
        source = pos;
        signal = first;
    }

    void signal(String name) {
        signal = name;
    }

    /** Runs the chosen signal to a face of a block. */
    void wire(BlockPos to, Direction face) {
        wires.add(new Wire(to, face, signal));
    }

    @Override
    public void tick(PonderScene scene) {
        if (source == null) return;
        var out = scene.getOutliner();
        out.showAABB(this, ConnectorOverlay.box(scene.getWorld(), source)).colored(SOURCE).lineWidth(1 / 16F);
        for (Wire wire : wires) {
            boolean chosen = wire.signal.equals(signal);
            Vec3 normal = Vec3.atLowerCornerOf(wire.face.getNormal()), end = Vec3.atCenterOf(wire.to).add(normal.scale(0.5));
            AABB plate = AABB.ofSize(end, 1 - Math.abs(normal.x), 1 - Math.abs(normal.y), 1 - Math.abs(normal.z));
            out.showAABB(List.of(this, wire), plate).colored(chosen ? FACE : FACE_OTHER).lineWidth(1 / 16F);
            out.showLine(List.of(this, wire, "line"), Vec3.atCenterOf(source), end).colored(chosen ? WIRE : WIRE_OTHER);
        }
    }

    @Override
    public void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float pt) {
        if (source == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        // Synaxis's own words, the same in every language
        graphics.drawCenteredString(Minecraft.getInstance().font, "Selected Channel: " + signal, graphics.guiWidth() / 2, graphics.guiHeight() - 100, TEXT);
        graphics.pose().popPose();
    }
}
