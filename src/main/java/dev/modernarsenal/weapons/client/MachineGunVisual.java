package dev.modernarsenal.weapons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.FlatLit;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.client.AdjusterClient;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import dev.modernarsenal.offset.client.Cover;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * A gun with a mounted model drawn by Flywheel: its faces stay on the GPU (one model per model and cover, shared by
 * every such gun), and a frame only sets where the ring, the mount, the cradle and the gun stand. Guns without a
 * model of their mount stay with {@link MachineGunRenderer}.
 */
public class MachineGunVisual<T extends OffsetBlockEntity & GunHost> extends AbstractBlockEntityVisual<T>
        implements SimpleDynamicVisual {

    private record Shape(MachineGunProfile profile, GunModel.Baked model, List<GunModel.Quad> ring, BlockState material) {}

    private final List<TransformedInstance> instances = new ArrayList<>();
    private Shape shown;
    private TransformedInstance ring, base, cradle, gun;
    private final List<TransformedInstance> belt = new ArrayList<>();

    public MachineGunVisual(VisualizationContext context, T host, float partialTick) {
        super(context, host, partialTick);
    }

    /** Whether Flywheel draws this host instead of the block entity renderer. */
    public static boolean handles(GunHost host) {
        return host.gun().profile().flatMap(p -> MachineGunRenderer.baked(p, host.gun().fittings())).filter(m -> !m.base().isEmpty()).isPresent();
    }

    @Override
    public void beginFrame(DynamicVisual.Context context) {
        Shape shape = shape();
        if (!Objects.equals(shape, shown)) show(shape);
        if (shape == null) return;
        float partialTick = context.partialTick();
        Gun g = blockEntity.gun();
        Vec3 offset = AdjusterClient.offset(blockEntity, partialTick);
        PoseStack pose = new PoseStack();
        pose.translate(visualPos.getX() + 0.5 + offset.x, visualPos.getY() + 0.5 + offset.y, visualPos.getZ() + 0.5 + offset.z);
        // while dragged: from the saved rotation, which the gun already aims with, to the shown one
        pose.mulPose(AdjusterClient.turn(blockEntity, partialTick).mul(blockEntity.turn().conjugate()));
        if (ring != null) {
            pose.pushPose();
            pose.translate(0, -0.5, 0);
            pose.mulPose(g.aim(0, 0));
            ring.setTransform(pose).setChanged();
            pose.popPose();
        }
        pose.mulPose(g.aim(g.mountYaw(partialTick), 0));
        Vec3 pivot = shape.profile().pivot().scale(1 / 16.0);
        pose.translate(pivot.x - 0.5, pivot.y - 0.5, pivot.z - 0.5);
        set(base, pose);
        List<GunModel.Quad> fed = MachineGunRenderer.beltFrame(shape.model(), g, partialTick);
        for (int i = 0; i < belt.size(); i++) {
            belt.get(i).handle().setVisible(shape.model().belt().get(i) == fed);
            set(belt.get(i), pose);
        }
        pose.mulPose(Axis.YP.rotationDegrees(-g.swivel(partialTick)));
        set(cradle, pose);
        pose.mulPose(Axis.XP.rotationDegrees(g.pitch(partialTick)));
        set(gun, pose);
    }

    private static void set(TransformedInstance instance, PoseStack pose) {
        if (instance != null) instance.setTransform(pose).setChanged();
    }

    private Shape shape() {
        Optional<MachineGunProfile> profile = blockEntity.gun().profile();
        if (profile.isEmpty()) return null;
        MachineGunProfile p = profile.get();
        GunModel.Baked model = MachineGunRenderer.baked(p, blockEntity.gun().fittings()).orElse(null);
        if (model == null || model.base().isEmpty()) return null;
        return new Shape(p, model, p.circles() ? MachineGunRenderer.ring(p, blockEntity.gun()) : null,
                blockEntity.material());
    }

    private void show(Shape shape) {
        _delete();
        shown = shape;
        ring = base = cradle = gun = null;
        belt.clear();
        if (shape == null) return;
        Cover paint = Cover.of(blockEntity);
        ring = instance(shape.ring(), paint);
        base = instance(shape.model().base(), paint);
        cradle = instance(shape.model().cradle(), paint);
        gun = instance(shape.model().gun(), paint);
        for (List<GunModel.Quad> frame : shape.model().belt()) belt.add(instance(frame, paint));
        updateLight(0);
    }

    private TransformedInstance instance(List<GunModel.Quad> quads, Cover paint) {
        if (quads == null || quads.isEmpty()) return null;
        TransformedInstance instance = instancerProvider().instancer(InstanceTypes.TRANSFORMED, GunMesh.model(quads, paint))
                .createInstance();
        instances.add(instance);
        return instance;
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        instances.forEach(consumer);
    }

    @Override
    public void updateLight(float partialTick) {
        relight(instances.toArray(FlatLit[]::new));
    }

    @Override
    protected void _delete() {
        instances.forEach(TransformedInstance::delete);
        instances.clear();
    }
}
