package dev.modernarsenal.compat.qmodeling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.modernarsenal.compat.qmodeling.MountBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A mount's pictures as Flywheel instances: a frame only sets where they stand.
 * In the editor there are none.
 */
final class MountVisual extends AbstractBlockEntityVisual<MountBlockEntity> implements SimpleDynamicVisual {

    private record Shown(MountRenderer.Group group, TransformedInstance instance) {}

    private MountRenderer.Pictures pictures;
    private final List<Shown> shown = new ArrayList<>();

    MountVisual(VisualizationContext context, MountBlockEntity mount, float partialTick) {
        super(context, mount, partialTick);
    }

    @Override
    public void beginFrame(DynamicVisual.Context context) {
        MountRenderer.Pictures now = MountRenderer.pictures(blockEntity);
        if (now != pictures) {
            hide();
            pictures = now;
            if (now != null) {
                for (MountRenderer.Group group : MountRenderer.Group.values()) {
                    for (Model model : now.groups()[group.ordinal()].models()) {
                        shown.add(new Shown(group, instancerProvider().instancer(InstanceTypes.TRANSFORMED, model).createInstance()));
                    }
                }
            }
        }
        if (shown.isEmpty()) return;
        int light = LevelRenderer.getLightColor(level, pos);
        for (Shown s : shown) {
            PoseStack pose = new PoseStack();
            pose.translate(visualPos.getX(), visualPos.getY(), visualPos.getZ());
            MountRenderer.place(pose, blockEntity.mount(), s.group, context.partialTick());
            s.instance.setTransform(pose).light(light).setChanged();
        }
    }

    @Override
    public void collectCrumblingInstances(Consumer<@Nullable Instance> consumer) {}

    /** Taken every frame. */
    @Override
    public void updateLight(float partialTick) {}

    @Override
    protected void _delete() {
        hide();
    }

    private void hide() {
        shown.forEach(s -> s.instance.delete());
        shown.clear();
    }
}
