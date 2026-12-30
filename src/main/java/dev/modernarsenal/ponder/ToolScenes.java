package dev.modernarsenal.ponder;

import dev.modernarsenal.offset.OffsetBlockEntity;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.item.ConnectorTool;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Quaternionf;

import static dev.modernarsenal.ponder.OpticsChannelScenes.connect;
import static dev.modernarsenal.ponder.OpticsChannelScenes.marks;
import static dev.modernarsenal.ponder.OpticsChannelScenes.run;

/** How the adjusting wrench and the connector are used, with what they show on the screen. */
final class ToolScenes {

    private static final int X = 0, Y = 1;

    static void adjuster(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_adjuster", "Moving and turning parts with the adjusting wrench");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos part = util.grid().at(2, 2, 2);
        Vec3 centre = util.vector().centerOf(part);
        ItemStack wrench = OffsetFeature.ADJUSTER.toStack();
        scene.world().showSection(util.select().fromTo(2, 1, 2, 2, 2, 2), Direction.DOWN);
        scene.idle(15);
        AdjusterMarks marks = new AdjusterMarks();
        scene.addInstruction(s -> {
            marks.select(null);
            s.addElement(marks);
        });
        scene.overlay().showText(90).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("The adjusting wrench moves and turns sights, optics channels, laser receivers, machine guns and ATGM tubes");
        scene.idle(100);

        scene.overlay().showControls(centre, Pointing.DOWN, 40).rightClick().withItem(wrench);
        scene.idle(12);
        run(scene, () -> marks.select(part));
        scene.overlay().showText(80).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("Right-click a part to select it. It can be picked through blocks as well");
        scene.idle(90);
        scene.overlay().showText(90).independent(20)
                .text("The lines over the hotbar show how far the part is from its place, in pixels, and how it is turned");
        scene.idle(100);

        run(scene, () -> marks.hold(Y, false));
        scene.overlay().showControls(centre.add(0, 0.8, 0), Pointing.DOWN, 45).leftClick().withItem(wrench);
        scene.overlay().showText(110).attachKeyFrame().pointAt(centre.add(0, 0.8, 0)).placeNearTarget()
                .text("Hold an arrow and drag to move the part, 1/16 of a block a step and up to %1$s blocks away", OffsetBlockEntity.MAX_OFFSET / 16);
        slide(scene, util, part, "offsetY", 0, 10);
        scene.idle(10);
        run(scene, () -> marks.hold(X, false));
        slide(scene, util, part, "offsetX", 0, -12);
        run(scene, () -> marks.hold(-1, false));
        scene.idle(35);

        Vec3 moved = centre.add(-12 / 16.0, 10 / 16.0, 0);
        run(scene, () -> marks.hold(Y, true));
        scene.overlay().showControls(moved.add(0, 0, -0.6), Pointing.RIGHT, 45).leftClick().withItem(wrench);
        scene.overlay().showText(90).attachKeyFrame().pointAt(moved.add(0, 0, -0.6)).placeNearTarget()
                .text("Hold a ring and drag to turn the part, 5° a step, or 1° with Shift");
        for (int angle = 5; angle <= 45; angle += 5) {
            Quaternionf turn = new Quaternionf().rotationY((float) Math.toRadians(angle));
            scene.world().modifyBlockEntityNBT(util.select().position(part), OffsetBlockEntity.class, tag -> OffsetBlockEntity.writeTurn(tag, turn));
            scene.idle(5);
        }
        run(scene, () -> marks.hold(-1, false));
        scene.idle(55);

        scene.overlay().showText(80).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("The thin frame stays where the part was placed");
        scene.idle(90);
        scene.overlay().showControls(moved, Pointing.DOWN, 40).rightClick().whileSneaking().withItem(wrench);
        scene.idle(12);
        scene.world().modifyBlockEntityNBT(util.select().position(part), OffsetBlockEntity.class, tag -> {
            tag.putInt("offsetX", 0);
            tag.putInt("offsetY", 0);
            OffsetBlockEntity.writeTurn(tag, new Quaternionf());
        });
        scene.overlay().showText(70).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("Shift + right-click puts the part back there");
        scene.idle(80);
        scene.overlay().showControls(util.vector().of(0.5, 2.5, 0.5), Pointing.DOWN, 40).rightClick().withItem(wrench);
        scene.idle(12);
        run(scene, () -> marks.select(null));
        scene.overlay().showText(60).independent(20)
                .text("Right-click past the parts to deselect");
        scene.idle(70);
        scene.markAsFinished();
    }

    static void linking(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_connector_linking", "Linking a sight with the connector");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos sight = util.grid().at(1, 2, 4), day = util.grid().at(2, 2, 1), thermal = util.grid().at(4, 2, 1);
        BlockPos receiver = util.grid().at(5, 2, 3);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST);
        Vec3 first = util.vector().centerOf(day).add(0, -6 / 16.0, 0), second = util.vector().centerOf(thermal).add(0, -6 / 16.0, 0);
        Vec3 part = util.vector().centerOf(receiver);
        ItemStack connector = OpticsRegistries.OPTICS_CONNECTOR.toStack();
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        scene.overlay().showText(90).attachKeyFrame().independent(20)
                .text("With the connector in hand, the lines over the hotbar show its mode, what it links and the active channel");
        scene.idle(100);

        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        scene.overlay().showText(70).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("Right-click a sight to select it. All its links light up");
        scene.idle(80);
        connect(scene, first, Pointing.UP, () -> marks.link(LinkType.MODULE, day, 1));
        scene.idle(10);
        connect(scene, second, Pointing.DOWN, () -> marks.link(LinkType.MODULE, thermal, 2));
        scene.overlay().showText(80).attachKeyFrame().pointAt(second).placeNearTarget()
                .text("Then right-click optics channels to link them. One more click on a linked block unlinks it");
        scene.idle(90);

        scene.overlay().showControls(part, Pointing.DOWN, 70).scroll().whileSneaking().withItem(connector);
        scene.overlay().showText(90).attachKeyFrame().independent(20)
                .text("Shift + mouse wheel changes what to link: bearings, resistors, weapons, a loading arm, a laser receiver");
        for (LinkType type = LinkType.MODULE.next(); type != LinkType.MODULE; type = type.next()) {
            LinkType now = type;
            scene.idle(9);
            run(scene, () -> marks.mode(now));
        }
        scene.idle(35);
        connect(scene, part, Pointing.DOWN, () -> marks.link(LinkType.LASER_RECEIVER, receiver, 2));
        scene.overlay().showText(80).attachKeyFrame().pointAt(part).placeNearTarget()
                .text("Everything but channels is linked to the active channel, the one marked with ▶");
        scene.idle(90);

        scene.overlay().showControls(first, Pointing.DOWN, 50).scroll().whileCTRL().withItem(connector);
        scene.idle(15);
        run(scene, () -> marks.activate(1));
        scene.overlay().showText(70).attachKeyFrame().pointAt(first).placeNearTarget()
                .text("Ctrl + mouse wheel makes another channel active");
        scene.idle(80);

        scene.overlay().showControls(screen, Pointing.RIGHT, 60).rightClick().whileSneaking().withItem(connector);
        scene.overlay().showText(70).attachKeyFrame().colored(PonderPalette.RED).pointAt(screen).placeNearTarget()
                .text("Shift + right-click on the selected sight removes all its links");
        scene.idle(80);
        connect(scene, screen, Pointing.UP, marks::deselect);
        scene.overlay().showText(70).pointAt(screen).placeNearTarget()
                .text("A plain right-click only deselects it, the links stay");
        scene.idle(80);
        scene.markAsFinished();
    }

    static void modes(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_connector_modes", "Modes of the connector");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos left = util.grid().at(2, 2, 3), right = util.grid().at(4, 2, 3);
        Vec3 leftTube = util.vector().blockSurface(left, Direction.WEST), rightTube = util.vector().topOf(right);
        Vec3 air = util.vector().of(0.5, 2.5, 0.5);
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        scene.idle(20);
        change(scene, air, () -> marks.tool(ConnectorTool.ATGM));
        scene.overlay().showText(80).attachKeyFrame().independent(20)
                .text("Shift + right-click in the air changes the mode of the connector");
        scene.idle(90);

        connect(scene, leftTube, Pointing.UP, () -> marks.launcher(left));
        scene.overlay().showText(70).attachKeyFrame().pointAt(leftTube).placeNearTarget()
                .text("To join ATGMs, right-click the first launcher...");
        scene.idle(80);
        connect(scene, rightTube, Pointing.DOWN, () -> marks.launcher(right));
        scene.overlay().showText(80).pointAt(rightTube).placeNearTarget()
                .text("...then the others. They become one launcher, and one more click takes a launcher out of it");
        scene.idle(90);
        connect(scene, leftTube, Pointing.UP, marks::deselect);
        scene.overlay().showText(60).pointAt(leftTube).placeNearTarget()
                .text("Right-click the first one again to finish");
        scene.idle(75);

        if (ModList.get().isLoaded("qmodeling")) {
            change(scene, air, () -> marks.tool(ConnectorTool.MOUNT));
            scene.overlay().showText(80).attachKeyFrame().independent(20)
                    .text("The third mode puts a weapon and an optics channel on a mount");
            scene.idle(90);
        }
        scene.markAsFinished();
    }

    /** Shift + right-click in the air with the connector. */
    static void change(SceneBuilder scene, Vec3 at, Runnable change) {
        scene.overlay().showControls(at, Pointing.DOWN, 40).rightClick().whileSneaking().withItem(OpticsRegistries.OPTICS_CONNECTOR.toStack());
        scene.idle(12);
        run(scene, change);
        scene.idle(8);
    }

    /** Drags the part along an axis pixel by pixel. */
    private static void slide(SceneBuilder scene, SceneBuildingUtil util, BlockPos part, String axis, int from, int to) {
        int step = Integer.signum(to - from);
        for (int at = from + step; at != to + step; at += step) {
            int offset = at;
            scene.world().modifyBlockEntityNBT(util.select().position(part), OffsetBlockEntity.class, tag -> tag.putInt(axis, offset));
            scene.idle(3);
        }
    }

    private ToolScenes() {}
}
