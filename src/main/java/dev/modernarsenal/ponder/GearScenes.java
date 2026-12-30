package dev.modernarsenal.ponder;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.client.OpticsClient;
import dev.modernarsenal.optics.item.ConnectorTool;
import dev.modernarsenal.synaxis.cable.Cables;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.phys.Vec3;

import static dev.modernarsenal.ponder.OpticsChannelScenes.connect;
import static dev.modernarsenal.ponder.OpticsChannelScenes.key;
import static dev.modernarsenal.ponder.OpticsChannelScenes.look;
import static dev.modernarsenal.ponder.OpticsChannelScenes.marks;
import static dev.modernarsenal.ponder.OpticsChannelScenes.run;

/** The laser warning receiver, the binoculars, the Luacuit cable and the wheel mount. */
final class GearScenes {

    static void laserReceiver(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("laser_receiver", "Warning of lasers");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos west = util.grid().at(2, 3, 3), east = util.grid().at(4, 3, 3), channel = util.grid().at(3, 3, 2), sight = util.grid().at(3, 3, 4);
        Vec3 left = util.vector().centerOf(west), right = util.vector().centerOf(east), lens = util.vector().centerOf(channel);
        Vec3 screen = util.vector().blockSurface(sight, Direction.SOUTH, -6 / 16F), from = util.vector().of(-1.5, 3.5, 3.5);
        scene.world().showSection(util.select().position(3, 1, 3), Direction.DOWN);
        ElementLink<WorldSectionElement> turret = scene.world().showIndependentSection(util.select().fromTo(2, 2, 2, 4, 3, 4), Direction.DOWN);
        scene.world().configureCenterOfRotation(turret, util.vector().centerOf(3, 2, 3));
        scene.idle(20);
        scene.overlay().showText(100).attachKeyFrame().pointAt(left).placeNearTarget()
                .text("A receiver notices lasers from the half of the world in front of it. Two of them, back to back, see all round");
        scene.idle(110);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        run(scene, () -> marks.link(LinkType.MODULE, channel, 1));
        run(scene, () -> marks.mode(LinkType.LASER_RECEIVER));
        connect(scene, left, Pointing.UP, () -> marks.link(LinkType.LASER_RECEIVER, west, 1));
        connect(scene, right, Pointing.UP, () -> marks.link(LinkType.LASER_RECEIVER, east, 1));
        scene.overlay().showText(80).attachKeyFrame().pointAt(left).placeNearTarget()
                .text("Link them to an optics channel with the connector, Shift + mouse wheel picks what to link");
        scene.idle(90);
        run(scene, marks::clear);

        scene.overlay().showBigLine(PonderPalette.RED, from, left, 100);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.RED).pointAt(left).placeNearTarget()
                .text("A rangefinder or a laser-guided missile sets off an alarm, and the sight shows where it comes from");
        scene.idle(110);
        scene.overlay().showText(110).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Hold %1$s in the sight and switch auto-align on: the turret turns to the source by itself", key(OpticsClient.SYSTEMS));
        scene.idle(20);
        scene.world().rotateSection(turret, 0, 90, 0, 35);
        scene.idle(100);
        scene.overlay().showText(80).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Its bus port gives the alarm and the direction to Luacuit scripts");
        scene.idle(90);
        scene.markAsFinished();
    }

    static void binoculars(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("binoculars", "Giving targets with the binoculars");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos channel = util.grid().at(4, 2, 4), target = util.grid().at(1, 1, 0);
        Vec3 lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0), eye = util.vector().of(6, 2.6, 5.5), mark = util.vector().topOf(target);
        ItemStack binoculars = OpticsRegistries.BINOCULARS.toStack();
        scene.world().showSection(util.select().fromTo(channel.below(), channel), Direction.DOWN);
        scene.world().showSection(util.select().position(target), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(lens, Pointing.DOWN, 40).rightClick().withItem(binoculars);
        scene.overlay().showText(100).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Right-click an optics channel, a Luacuit or a computer to link it to the binoculars, up to 8 of them");
        scene.idle(110);

        scene.overlay().showControls(eye, Pointing.DOWN, 50).rightClick().withItem(binoculars);
        scene.overlay().showText(80).attachKeyFrame().pointAt(eye).placeNearTarget()
                .text("Hold the right button to look through them. The mouse wheel zooms, up to 128 times");
        scene.idle(90);
        scene.overlay().showControls(eye, Pointing.DOWN, 40).leftClick().withItem(binoculars);
        scene.idle(12);
        scene.overlay().showLine(PonderPalette.RED, eye, mark, 90);
        scene.overlay().showOutline(PonderPalette.RED, target, util.select().position(target), 90);
        look(scene, util, channel, -40, -10);
        scene.overlay().showText(90).attachKeyFrame().pointAt(mark).placeNearTarget()
                .text("The attack button measures the range, and the weapons of the ticked channels are laid on that point");
        scene.idle(100);
        scene.overlay().showControls(eye, Pointing.DOWN, 50).rightClick().whileSneaking().withItem(binoculars);
        scene.overlay().showText(100).attachKeyFrame().pointAt(eye).placeNearTarget()
                .text("Shift + right-click in the air opens the menu: which links to tick, keys for the weapons, numbers for scripts");
        scene.idle(110);
        scene.markAsFinished();
    }

    static void cable(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("luacuit_cable", "Peripherals for a Luacuit");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos luacuit = util.grid().at(3, 1, 3), speaker = util.grid().at(1, 1, 1);
        Vec3 top = util.vector().topOf(luacuit), face = util.vector().topOf(speaker);
        ItemStack cable = Cables.CABLE.toStack();
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(cable);
        scene.overlay().showText(70).attachKeyFrame().pointAt(top).placeNearTarget()
                .text("Right-click a Luacuit or a computer with the cable...");
        scene.idle(80);
        scene.overlay().showControls(face, Pointing.DOWN, 40).rightClick().withItem(cable);
        scene.idle(12);
        scene.overlay().showLine(PonderPalette.BLACK, top, face, 320);
        scene.overlay().showText(100).attachKeyFrame().pointAt(face).placeNearTarget()
                .text("...then a face of a ComputerCraft peripheral. The script of the Luacuit now sees that peripheral");
        scene.idle(110);
        scene.overlay().showText(90).attachKeyFrame().pointAt(top).placeNearTarget()
                .text("The ends may stand on different sublevels, such as a hull and its turret");
        scene.idle(100);
        scene.overlay().showText(90).pointAt(top).placeNearTarget()
                .text("Two Luacuits or computers joined by a cable talk to each other over rednet");
        scene.idle(100);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().whileSneaking().withItem(cable);
        scene.overlay().showText(70).attachKeyFrame().pointAt(top).placeNearTarget()
                .text("Shift + right-click takes all the cables off a block");
        scene.idle(80);
        scene.markAsFinished();
    }

    static void wheel(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("wheel_mount", "The mount with a solid wheel");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(2, 2, 3), side = mount.east(), brake = mount.above();
        Vec3 axle = util.vector().blockSurface(mount, Direction.NORTH), top = util.vector().topOf(mount);
        ItemStack tire = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("offroad", "tire")));
        scene.world().showSection(util.select().fromTo(mount.below(), mount), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(axle, Pointing.UP, 40).rightClick().withItem(tire);
        scene.idle(12);
        wheel(scene, mount, tire, 0);
        scene.overlay().showText(80).attachKeyFrame().pointAt(axle).placeNearTarget()
                .text("Right-click the front of the mount with a tire");
        scene.idle(90);
        scene.overlay().showText(110).attachKeyFrame().pointAt(axle).placeNearTarget()
                .text("Unlike the usual wheel mount, this wheel is solid: its whole round tire feels the ground, and walls stop it");
        scene.idle(120);

        scene.world().showSection(util.select().fromTo(side.below(), side), Direction.DOWN);
        scene.idle(15);
        scene.world().modifyBlock(side, state -> state.setValue(LeverBlock.POWERED, true), false);
        scene.effects().createRedstoneParticles(side, 0xFF0000, 10);
        wheel(scene, mount, tire, 15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(axle).placeNearTarget()
                .text("Redstone from a side steers the wheel to that side");
        scene.idle(70);
        scene.world().modifyBlock(side, state -> state.setValue(LeverBlock.POWERED, false), false);
        wheel(scene, mount, tire, 0);
        scene.idle(20);
        scene.world().showSection(util.select().position(brake), Direction.DOWN);
        scene.idle(15);
        scene.world().modifyBlock(brake, state -> state.setValue(LeverBlock.POWERED, true), false);
        scene.effects().createRedstoneParticles(brake, 0xFF0000, 10);
        scene.overlay().showText(80).attachKeyFrame().pointAt(top).placeNearTarget()
                .text("Redstone from above brakes it, a controller wire of Synaxis too");
        scene.idle(90);
        scene.overlay().showText(80).attachKeyFrame().pointAt(axle).placeNearTarget()
                .text("Rotation from behind drives it, like the usual one");
        scene.idle(90);
        scene.markAsFinished();
    }

    /** What the server tells a mount: its tire and the redstone that steers it. */
    private static void wheel(SceneBuilder scene, BlockPos mount, ItemStack tire, int steering) {
        scene.world().modifyBlockEntity(mount, SmartBlockEntity.class, be -> {
            var registries = be.getLevel().registryAccess();
            CompoundTag tag = be.saveWithoutMetadata(registries);
            tag.put("CurrentStack", tire.saveOptional(registries));
            tag.putInt("SteeringSignalStrength", steering);
            be.readClient(tag, registries);
        });
    }

    private GearScenes() {}
}
