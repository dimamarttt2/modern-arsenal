package dev.modernarsenal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.ModernArsenal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.util.List;
import java.util.Map;

/**
 * Hand tools with moving parts: a body model plus parts from {@code models/item/tool/} (built by
 * {@code scripts/item_models.py}), turned about a pivot given in model pixels.
 */
@EventBusSubscriber(modid = ModernArsenal.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ToolItemRenderer extends BlockEntityWithoutLevelRenderer {

    /** Degrees of a part at {@code ticks} of game time; {@code swing} 0..1 through a click, {@code using} while held down. */
    private interface Motion {
        float degrees(float ticks, float swing, boolean using);
    }

    private record Part(String model, Axis axis, float x, float y, float z, Motion motion) {}

    private static final Map<String, List<Part>> TOOLS = Map.of(
            "binoculars", List.of(new Part("binoculars_wheel", Axis.XP, 8, 10.2f, 7.5f,
                    (t, swing, using) -> using ? t * 8 : swing * 180)),
            "optics_adjuster", List.of(new Part("optics_adjuster_dial", Axis.ZP, 8, 9.2f, 6,
                    (t, swing, using) -> t * 2 + swing * 270)),
            "optics_connector", List.of(
                    new Part("optics_connector_jaw_l", Axis.ZP, 6.4f, 11, 8, (t, swing, using) -> jaw(t, swing)),
                    new Part("optics_connector_jaw_r", Axis.ZP, 9.6f, 11, 8, (t, swing, using) -> -jaw(t, swing))));

    /** The left jaw breathes a little and snaps shut on a click. */
    private static float jaw(float ticks, float swing) {
        return 5 + 4 * Mth.sin(ticks * 0.12f) - 16 * Mth.sin(swing * Mth.PI);
    }

    private static ToolItemRenderer instance;

    private static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (instance == null) instance = new ToolItemRenderer();
            return instance;
        }
    };

    private ToolItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @SubscribeEvent
    static void extensions(RegisterClientExtensionsEvent event) {
        TOOLS.keySet().forEach(name -> event.registerItem(EXTENSIONS, BuiltInRegistries.ITEM.get(ModernArsenal.id(name))));
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        TOOLS.forEach((name, parts) -> {
            event.register(model(name));
            parts.forEach(part -> event.register(model(part.model())));
        });
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ModernArsenal.id("item/tool/" + name));
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        List<Part> parts = TOOLS.get(name);
        if (parts == null) return;
        VertexConsumer consumer = buffers.getBuffer(Sheets.cutoutBlockSheet());
        draw(pose, consumer, name, light, overlay);

        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float ticks = 0, swing = 0;
        boolean using = false;
        LocalPlayer player = Minecraft.getInstance().player;
        boolean inHand = context != ItemDisplayContext.GUI && context != ItemDisplayContext.FIXED
                && context != ItemDisplayContext.GROUND;
        if (player != null && inHand) {
            ticks = player.tickCount + partial;
            if (player.getMainHandItem() == stack) swing = player.getAttackAnim(partial);
            using = player.isUsingItem() && player.getUseItem() == stack;
        }
        for (Part part : parts) {
            pose.pushPose();
            pose.translate(part.x() / 16, part.y() / 16, part.z() / 16);
            pose.mulPose(part.axis().rotationDegrees(part.motion().degrees(ticks, swing, using)));
            pose.translate(-part.x() / 16, -part.y() / 16, -part.z() / 16);
            draw(pose, consumer, part.model(), light, overlay);
            pose.popPose();
        }
    }

    private static void draw(PoseStack pose, VertexConsumer consumer, String name, int light, int overlay) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(model(name));
        RandomSource random = RandomSource.create(42);
        for (Direction side : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            for (var quad : model.getQuads(null, side, random)) {
                consumer.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, overlay, true);
            }
        }
    }
}
