package dev.modernarsenal.compat.qmodeling.client;

import dev.modernarsenal.compat.qmodeling.MountAxisPacket;
import dev.modernarsenal.compat.qmodeling.MountBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import qwxon.qmodeling.client.WorkspaceClientSelection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** In a mount's editor: puts one of its axes where the gizmo of the selected part stands. */
public final class AxisButton extends Button {

    private static final int WIDTH = 116, HEIGHT = 16, GAP = 4, TOP = 4;

    private final BooleanSupplier selected;

    private AxisButton(int x, boolean turret, BlockPos pos, BooleanSupplier selected) {
        super(x, TOP, WIDTH, HEIGHT, Component.translatable(key(turret)).withColor(turret ? AxisLines.YAW : AxisLines.PITCH),
                b -> PacketDistributor.sendToServer(new MountAxisPacket(pos, turret, WorkspaceClientSelection.getGizmoPivot(pos).toVector3f())),
                DEFAULT_NARRATION);
        this.selected = selected;
        setTooltip(Tooltip.create(Component.translatable(key(turret) + ".tooltip")));
    }

    private static String key(boolean turret) {
        return "mount.modernarsenal.editor." + (turret ? "yaw_axis" : "pitch_axis");
    }

    /** None unless the workspace is a mount's; a vertical one has no yaw axis. */
    public static List<AxisButton> of(BlockPos pos, int screenWidth, BooleanSupplier selected) {
        if (Minecraft.getInstance().level == null || !(Minecraft.getInstance().level.getBlockEntity(pos) instanceof MountBlockEntity be)) return List.of();
        List<AxisButton> buttons = new ArrayList<>();
        int middle = screenWidth / 2;
        if (be.mount().full) buttons.add(new AxisButton(middle - WIDTH - GAP / 2, true, pos, selected));
        buttons.add(new AxisButton(be.mount().full ? middle + GAP / 2 : middle - WIDTH / 2, false, pos, selected));
        return buttons;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        active = selected.getAsBoolean();
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
    }
}
