package dev.modernarsenal.armor.era;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;

/**
 * The filling of one cell of a stretched module, of one principle ({@link EraPreset}). Placed by hand it makes a module
 * of a single cell; the workspace stretches it and takes elements, whole and in part ({@link EraStock}), as it grows.
 */
public class EraCellItem extends EraPartItem {

    private final ResourceLocation preset;

    public EraCellItem(Properties properties, ResourceLocation preset) {
        super(properties);
        this.preset = preset;
    }

    public ResourceLocation preset() {
        return preset;
    }

    @Override
    public EraPart.Kind kind() {
        return EraPart.Kind.ELEMENT;
    }

    @Override
    public ResourceLocation preset(ItemStack stack) {
        return preset;
    }

    @Override
    public @Nullable Vector3f size(@Nullable Level level, ItemStack stack) {
        return level == null ? null : EraPreset.get(level.registryAccess(), preset).map(EraPreset::spec)
                .map(s -> new Vector3f(s.width(), s.height(), s.depth()).div(MM_PER_BLOCK)).orElse(null);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.modernarsenal.era.use").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("item.modernarsenal.era.use_empty").withStyle(ChatFormatting.DARK_GRAY));
    }
}
