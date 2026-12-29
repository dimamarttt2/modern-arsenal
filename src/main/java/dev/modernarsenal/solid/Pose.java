package dev.modernarsenal.solid;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** How something stands turned and moved from where it was built, in the block space of its body. */
public interface Pose {

    /** Where a point of the block space at rest is now. */
    Vec3 move(Vec3 point, float partialTick);

    Quaternionf turn(float partialTick);
}
