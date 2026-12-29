package dev.modernarsenal.armor.era;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * A stand for elements: a mount with bolting strips. It is there for the look: free, of any size, solid to nothing, and
 * it stays when its element goes off.
 */
public class EraStandItem extends EraPartItem {

    /** Size in pixels (1/16 block): along, across, height off the surface. */
    private final Vector3f size;
    private final EraPart.Kind kind;

    public EraStandItem(Properties properties, float along, float across, float height, EraPart.Kind kind) {
        super(properties);
        this.size = new Vector3f(along, across, height).div(16);
        this.kind = kind;
    }

    @Override
    public EraPart.Kind kind() {
        return kind;
    }

    @Override
    public @Nullable ResourceLocation preset(ItemStack stack) {
        return null;
    }

    @Override
    public Vector3f size(@Nullable Level level, ItemStack stack) {
        return new Vector3f(size);
    }
}
