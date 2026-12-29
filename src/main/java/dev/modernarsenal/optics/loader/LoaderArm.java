package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Create's mechanical arm as our mixin opens it: its points, what it holds, and the order it works by. */
public interface LoaderArm {

    /** Null while the arm works on its own. */
    LoaderOrder modernarsenal$order();

    void modernarsenal$order(LoaderOrder order);

    List<ArmInteractionPoint> modernarsenal$inputs();

    List<ArmInteractionPoint> modernarsenal$outputs();

    ItemStack modernarsenal$held();

    ArmBlockEntity.Phase modernarsenal$phase();

    /** How far it is on its way to the point, 0..1. */
    float modernarsenal$progress();

    /** The errand it is on, held to the end before any order; null without one. */
    ArmJob modernarsenal$job();

    /** Sends it on an errand; an {@link IllegalArgumentException} says why it cannot go. */
    void modernarsenal$job(ArmJob job);

    /** Ends the errand; what it holds goes where its order or its own outputs say. */
    void modernarsenal$free();

    /** Why the last errand stopped short, empty when it did not. */
    String modernarsenal$trouble();
}
