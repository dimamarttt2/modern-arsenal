package dev.modernarsenal.armor.era;

import dev.modernarsenal.armor.ArmorRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** One reactive armour element of the preset it carries. */
public class EraElementItem extends EraPartItem {

    public EraElementItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(ResourceLocation preset) {
        ItemStack stack = new ItemStack(ArmorRegistries.ERA_ELEMENT.get());
        stack.set(ArmorRegistries.ERA_PRESET.get(), preset);
        return stack;
    }

    @Override
    public EraPart.Kind kind() {
        return EraPart.Kind.ELEMENT;
    }

    @Override
    public @Nullable ResourceLocation preset(ItemStack stack) {
        return stack.get(ArmorRegistries.ERA_PRESET.get());
    }

    @Override
    public @Nullable Vector3f size(@Nullable Level level, ItemStack stack) {
        ResourceLocation preset = preset(stack);
        if (preset == null) return null;
        return EraPreset.get(level.registryAccess(), preset).map(EraPreset::spec)
                .map(s -> new Vector3f(s.width(), s.height(), s.depth()).div(MM_PER_BLOCK)).orElse(null);
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation preset = preset(stack);
        return preset == null ? super.getName(stack) : Component.translatable(getDescriptionId(stack) + ".of",
                Component.translatable("era_preset." + preset.getNamespace() + "." + preset.getPath()));
    }
}
