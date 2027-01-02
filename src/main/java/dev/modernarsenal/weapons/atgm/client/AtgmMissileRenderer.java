package dev.modernarsenal.weapons.atgm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.weapons.atgm.AtgmMissile;
import dev.modernarsenal.weapons.atgm.TorpedoItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.List;

/** Draws a missile from {@code models/entity/atgm_missile_<type>.json} rolls it in flight and lights the
 * engine's flame behind it; the model's nose is -Z. */
public final class AtgmMissileRenderer extends EntityRenderer<AtgmMissile> {

    /** Model is 1 px = 1/16 m; a block is 0.59 m in the pack (docs/ARMOR.md), so 1.7 gives real size. */
    private static final float SCALE = 1.7f;
    /** Where the engine's flame and the wire leave the missile, blocks behind its middle. */
    static final double NOZZLE = 1.04;
    private static final List<String> TYPES = List.of("kornet", "konkurs", "tow2a", "ataka", "spike", "spike_er", "invar",
            "torpedo_straight", "torpedo_acoustic",
            "torpedo_modular", "torpedo_modular_acoustic");

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(ModernArsenal.MOD_ID, "entity/" + name));
    }

    /** Every model this renderer draws: for {@code ModelEvent.RegisterAdditional}. */
    static List<ModelResourceLocation> models() {
        return TYPES.stream().map(t -> model("atgm_missile_" + t)).toList();
    }

    public AtgmMissileRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(AtgmMissile missile, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(missile.yaw(partial) + 180));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partial, missile.xRotO, missile.getXRot())));
        String type = type(missile);
        float roll = roll(type);
        if (roll != 0) pose.mulPose(Axis.ZP.rotationDegrees((missile.tickCount + partial) * roll));
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(-0.5, -0.5, -0.5);
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        draw(pose, consumer, Minecraft.getInstance().getModelManager().getModel(model("atgm_missile_" + type)), light);
        pose.popPose();
        if (missile.motor() != AtgmMissile.COASTING) {
            AtgmFlame.draw(pose, buffers, missile, partial, entityRenderDispatcher.cameraOrientation());
        }
    }

    /** Degrees a tick about its axis: the Russian missiles spin in flight, TOW and Spike hold their roll with a gyro. */
    private static float roll(String type) {
        return switch (type) {
            case "kornet", "konkurs" -> 26;
            case "invar", "ataka" -> 32;
            default -> 0;
        };
    }

    private static void draw(PoseStack pose, VertexConsumer consumer, BakedModel model, int light) {
        RandomSource random = RandomSource.create(42);
        for (Direction side : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            for (var quad : model.getQuads(null, side, random)) {
                consumer.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, true);
            }
        }
    }

    /** From the round the missile was fired as: the item is what the client knows. */
    private static String type(AtgmMissile missile) {
        String name = BuiltInRegistries.ITEM.getKey(missile.getItem().getItem()).getPath();
        return switch (name) {
            case "atgm_9m113m" -> "konkurs";
            case "atgm_bgm71e", "atgm_bgm71f" -> "tow2a";
            case "atgm_9m120" -> "ataka";
            case "torpedo_straight", "torpedo_acoustic" -> name;
            case "torpedo_modular" -> TorpedoItem.build(missile.getItem()).acoustic() ? name + "_acoustic" : name;
            case "atgm_9m119m" -> "invar";
            case "atgm_spike", "atgm_spike_direct" -> "spike";
            case "atgm_spike_er", "atgm_spike_er_direct" -> "spike_er";
            default -> "kornet";
        };
    }

    @Override
    public ResourceLocation getTextureLocation(AtgmMissile missile) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
