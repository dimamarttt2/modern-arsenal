package dev.modernarsenal.ponder;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.offset.client.Lines;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.createmod.ponder.api.element.PonderOverlayElement;
import net.createmod.ponder.api.element.PonderSceneElement;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;

/** The adjusting wrench at work on a part of a scene: its handles, frames and the lines over the hotbar. */
final class AdjusterMarks extends PonderElementBase implements PonderSceneElement, PonderOverlayElement {

    private BlockPos selected;
    private int axis = -1;
    private boolean ring;

    /** Nothing selected when {@code pos} is null. */
    void select(BlockPos pos) {
        selected = pos;
        hold(-1, false);
    }

    /** The arrow or the ring of this axis is held; none when the axis is -1. */
    void hold(int axis, boolean ring) {
        this.axis = axis;
        this.ring = ring;
    }

    private OffsetBlockEntity part(PonderLevel world) {
        return selected != null && world.getBlockEntity(selected) instanceof OffsetBlockEntity part ? part : null;
    }

    @Override
    public void renderFirst(PonderLevel world, MultiBufferSource buffers, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLayer(PonderLevel world, MultiBufferSource buffers, RenderType type, GuiGraphics graphics, float pt) {}

    @Override
    public void renderLast(PonderLevel world, MultiBufferSource buffers, GuiGraphics graphics, float pt) {
        OffsetBlockEntity part = part(world);
        if (part == null) return;
        // the blocks first: the handles are drawn over everything there is by now
        if (buffers instanceof SuperRenderTypeBuffer batched) batched.draw();
        BufferBuilder quads = Lines.begin();
        AdjusterClient.show(graphics.pose().last().pose(), quads, part, axis, ring);
        Lines.draw(quads);
    }

    @Override
    public void render(PonderScene scene, PonderUI screen, GuiGraphics graphics, float pt) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        AdjusterClient.hud(graphics, part(scene.getWorld()));
        graphics.pose().popPose();
    }
}
