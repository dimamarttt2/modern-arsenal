package dev.modernarsenal.ponder;

import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.item.ConnectorTool;
import dev.modernarsenal.weapons.atgm.Atgm;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.navy.MonitorBlockEntity;
import dev.modernarsenal.weapons.navy.Navy;
import dev.modernarsenal.weapons.navy.RadarBlock;
import dev.modernarsenal.weapons.navy.RadarBlockEntity;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static dev.modernarsenal.ponder.OpticsChannelScenes.connect;
import static dev.modernarsenal.ponder.OpticsChannelScenes.marks;
import static dev.modernarsenal.ponder.OpticsChannelScenes.run;
import static dev.modernarsenal.ponder.OpticsChannelScenes.turn;

/** What ships fire at each other and find each other with. */
final class NavyScenes {

    static void torpedoTube(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("torpedo_tube", "Torpedoes");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos tube = util.grid().at(3, 2, 4), lever = util.grid().at(4, 2, 5);
        Vec3 side = util.vector().blockSurface(tube, Direction.WEST), top = util.vector().topOf(tube);
        Vec3 water = util.vector().of(3.5, 1.9, 1.2);
        scene.world().showSection(util.select().fromTo(0, 1, 0, 6, 1, 2), Direction.UP);
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(2, 1, 3, 4, 2, 6), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Point the tube over the side: the torpedo drops into the water and keeps its depth there");
        scene.idle(90);

        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(Atgm.STRAIGHT_TORPEDO.toStack());
        scene.idle(12);
        scene.world().modifyBlockEntity(tube, AtgmLauncherBlockEntity.class, bundle -> bundle.load(Atgm.STRAIGHT_TORPEDO.toStack()));
        scene.overlay().showText(70).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click it with a torpedo to load it");
        scene.idle(80);

        scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, true), false);
        scene.effects().createRedstoneParticles(lever, 0xFF0000, 10);
        scene.world().modifyBlockEntity(tube, AtgmLauncherBlockEntity.class, AtgmLauncherBlockEntity::unload);
        scene.effects().emitParticles(water, scene.effects().simpleParticleEmitter(ParticleTypes.SPLASH, new Vec3(0, 0.2, 0)), 20, 8);
        scene.effects().emitParticles(water, scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, -0.1)), 3, 8);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A pulse of redstone launches it. The sight itself does not");
        scene.idle(90);
        scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, false), false);

        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("To aim it, link the tube to an optics channel as a weapon, just like an ATGM tube");
        scene.idle(120);
        scene.overlay().showControls(top, Pointing.DOWN, 90).withItem(Atgm.STRAIGHT_TORPEDO.toStack());
        scene.overlay().showText(110).attachKeyFrame().pointAt(water).placeNearTarget()
                .text("The straight-running torpedo takes its course from the sight once, right after the launch. On a locked target it goes to meet it");
        scene.idle(120);
        scene.overlay().showControls(top, Pointing.DOWN, 90).withItem(Atgm.ACOUSTIC_TORPEDO.toStack());
        scene.overlay().showText(110).attachKeyFrame().pointAt(water).placeNearTarget()
                .text("The homing one goes where the sight looks until it hears a hull ahead. Then it follows that hull, but never its own ship");
        scene.idle(120);
        scene.markAsFinished();
    }

    static void torpedoAssembly(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("torpedo_assembly", "Modular torpedoes");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos tube = util.grid().at(3, 2, 4);
        Vec3 side = util.vector().blockSurface(tube, Direction.WEST), top = util.vector().topOf(tube);
        scene.world().showSection(util.select().fromTo(0, 1, 0, 6, 1, 2), Direction.UP);
        scene.world().showSection(util.select().fromTo(2, 1, 3, 4, 2, 6), Direction.DOWN);
        scene.idle(20);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.MODULAR_TORPEDO.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A modular torpedo is assembled in a crafting grid: one head, one fuse, one engine and the sections between them");
        scene.idle(110);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.HEAD_ACOUSTIC.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The head chooses how it finds a ship: straight on the course of the sight, or by the noise of the hull");
        scene.idle(110);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.CHARGE.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Charge and fuel sections share four places. More charge opens a bigger hole, more fuel carries it farther");
        scene.idle(110);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.ENGINE_ELECTRIC.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A steam-gas engine is faster and goes farther, but bubbles give it away. An electric one is quiet");
        scene.idle(110);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.MODULAR_TORPEDO.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Use the torpedo in the air to set how deep it runs, sneak to set it shallower");
        scene.idle(110);
        scene.overlay().showControls(top, Pointing.DOWN, 100).withItem(Atgm.FUSE_REMOTE.toStack());
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("With a remote fuse, right-click the tube with an empty hand to set the torpedo off");
        scene.idle(110);
        scene.markAsFinished();
    }

    static void sonar(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("sonar", "Listening and pinging with a sonar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos sonar = util.grid().at(1, 1, 3);
        Vec3 dome = util.vector().centerOf(sonar), bow = util.vector().blockSurface(sonar, Direction.NORTH, -2 / 16F);
        Vec3 other = util.vector().of(5.5, 2.5, 3.5);
        Selection own = util.select().fromTo(1, 2, 2, 1, 3, 5).add(util.select().position(sonar));
        Selection ship = util.select().fromTo(5, 2, 2, 5, 3, 5);
        scene.world().showSection(own, Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(0, 1, 0, 6, 2, 6).substract(own).substract(ship), Direction.UP);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(dome).placeNearTarget()
                .text("Hang the sonar under the hull. Its dome has to be in the water");
        scene.idle(90);
        scene.overlay().showText(80).attachKeyFrame().pointAt(bow).placeNearTarget()
                .text("The yellow mark looks to the bow: the monitor counts directions from it");
        scene.idle(90);
        scene.overlay().showControls(dome, Pointing.UP, 50).rightClick().withItem(OpticsRegistries.OPTICS_CONNECTOR.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(dome).placeNearTarget()
                .text("It has no display of its own: link it to a monitor with the connector. Your ship is in the middle of the picture, the bow is up");
        scene.idle(90);

        ElementLink<WorldSectionElement> target = scene.world().showIndependentSection(ship, Direction.DOWN);
        scene.world().moveSection(target, new Vec3(0, 0, 1), 0);
        scene.idle(15);
        scene.world().moveSection(target, new Vec3(0, 0, -2), 70);
        scene.overlay().showLine(PonderPalette.BLUE, dome, other, 80);
        scene.overlay().showText(90).attachKeyFrame().colored(PonderPalette.BLUE).pointAt(other).placeNearTarget()
                .text("A ship that moves makes noise. The monitor shows a line towards it: only the direction, not how far it is");
        scene.idle(100);
        Vec3 stands = other.add(0, 0, -1);
        scene.overlay().showText(80).attachKeyFrame().pointAt(stands).placeNearTarget()
                .text("A ship that stands still is silent, and the monitor stays empty");
        scene.idle(90);

        scene.overlay().showLine(PonderPalette.OUTPUT, dome, stands, 100);
        scene.effects().emitParticles(dome, scene.effects().simpleParticleEmitter(ParticleTypes.BUBBLE, new Vec3(0.2, 0.05, 0)), 6, 20);
        scene.overlay().showOutline(PonderPalette.OUTPUT, ship, util.select().fromTo(5, 2, 1, 5, 3, 4), 100);
        scene.overlay().showText(110).attachKeyFrame().colored(PonderPalette.OUTPUT).pointAt(stands).placeNearTarget()
                .text("The sonar's key on the monitor sends a ping. It finds silent ships as well, up to 320 blocks away: a dot with the distance and the depth");
        scene.idle(120);
        scene.overlay().showText(80).pointAt(dome).placeNearTarget()
                .text("The Auto key next to it makes the sonar ping by itself, one ping after another");
        scene.idle(90);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.RED).pointAt(dome).placeNearTarget()
                .text("But every sonar within 640 blocks hears where the ping came from. Listening gives nothing away");
        scene.idle(110);
        scene.overlay().showText(90).attachKeyFrame().pointAt(dome).placeNearTarget()
                .text("The faster your own ship goes, the worse it hears");
        scene.idle(100);
        scene.markAsFinished();
    }

    static void searchRadar(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("radar_search", "Finding targets with a search radar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos radar = util.grid().at(1, 3, 5);
        Vec3 antenna = util.vector().centerOf(radar);
        Vec3 near = util.vector().of(5.5, 2, 4.5), hidden = util.vector().of(5.5, 1.5, 0.5);
        Selection vehicle = util.select().fromTo(5, 1, 4, 5, 1, 5), behind = util.select().position(5, 1, 0);
        scene.world().showSection(util.select().fromTo(1, 1, 5, 1, 3, 5), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("Put the search radar as high as you can: it sees only what nothing stands in front of");
        scene.idle(90);
        scene.overlay().showControls(antenna, Pointing.DOWN, 50).rightClick().withItem(OpticsRegistries.OPTICS_CONNECTOR.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("It has no display of its own: link it to a monitor with the connector. The radar is silent at first, its key on the monitor switches it on");
        scene.idle(60);
        radiate(scene, radar);
        scene.idle(40);

        scene.world().showSection(vehicle, Direction.DOWN);
        scene.idle(10);
        scene.overlay().showLine(PonderPalette.GREEN, antenna, near, 90);
        scene.overlay().showOutline(PonderPalette.GREEN, vehicle, vehicle, 90);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(near).placeNearTarget()
                .text("Ships, ground vehicles and aircraft all round show as dots, with direction and distance. The mouse wheel changes the scale");
        scene.idle(110);

        scene.world().showSection(util.select().fromTo(3, 1, 1, 6, 2, 2), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(behind, Direction.DOWN);
        scene.idle(10);
        scene.overlay().showLine(PonderPalette.RED, antenna, util.vector().of(3.6, 2.5, 2.6), 80);
        scene.overlay().showText(90).attachKeyFrame().colored(PonderPalette.RED).pointAt(hidden).placeNearTarget()
                .text("Land hides what is behind it. Submarines under the water are not seen either");
        scene.idle(100);
        scene.overlay().showText(110).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("While it radiates, warning receivers hear it from twice its range. Switch it off to hide");
        scene.idle(120);
        scene.markAsFinished();
    }

    static void trackRadar(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("radar_track", "Following targets with a tracking radar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos radar = util.grid().at(3, 2, 5), luacuit = util.grid().at(1, 1, 5);
        Vec3 dish = util.vector().centerOf(radar);
        Selection first = util.select().fromTo(2, 1, 0, 2, 1, 1);
        scene.world().showSection(util.select().fromTo(3, 1, 5, 3, 2, 5), Direction.DOWN);
        scene.idle(15);
        double far = 4.6;
        Vec3 left = dish.add(-Math.sin(Math.toRadians(60)) * far * 0.75, 0, -Math.cos(Math.toRadians(60)) * far * 0.75);
        Vec3 right = dish.add(Math.sin(Math.toRadians(60)) * far * 0.75, 0, -Math.cos(Math.toRadians(60)) * far * 0.75);
        scene.overlay().showLine(PonderPalette.INPUT, dish, left, 90);
        scene.overlay().showLine(PonderPalette.INPUT, dish, right, 90);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.INPUT).pointAt(dish).placeNearTarget()
                .text("The tracking radar looks only ahead, 60° to each side of its yellow mark. Put it on a turret to turn it");
        scene.idle(110);
        scene.overlay().showControls(dish, Pointing.DOWN, 50).rightClick().withItem(OpticsRegistries.OPTICS_CONNECTOR.toStack());
        scene.overlay().showText(70).attachKeyFrame().pointAt(dish).placeNearTarget()
                .text("Link it to a monitor with the connector: the picture is there, and so is the key that switches the radar on");
        scene.idle(50);
        radiate(scene, radar);
        scene.idle(30);

        ElementLink<WorldSectionElement> target = scene.world().showIndependentSection(first, Direction.DOWN);
        scene.idle(10);
        Vec3 at = util.vector().of(2.5, 1.5, 1);
        for (int step = 0; step < 6; step++) {
            scene.world().moveSection(target, new Vec3(0.4, 0, 0), 15);
            scene.overlay().showLine(PonderPalette.GREEN, dish, at.add(0.4 * step + 0.2, 0, 0), 16);
            if (step == 0) scene.overlay().showText(90).attachKeyFrame().colored(PonderPalette.GREEN).independent(20)
                    .text("It holds up to 4 targets at once and knows their height and speed");
            scene.idle(15);
        }
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().independent(20)
                .text("Click a target on the monitor to choose it");
        scene.idle(90);
        scene.world().showSection(util.select().position(luacuit), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(130).attachKeyFrame().pointAt(util.vector().topOf(luacuit)).placeNearTarget()
                .text("The bus port gives the chosen target first. A Luacuit reads its position and locks a sight on it with fcs.lock(), if the channel sees the target");
        scene.idle(140);
        scene.markAsFinished();
    }

    static void warner(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("radar_warner", "Being warned of radars");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos warner = util.grid().at(1, 2, 5), radar = util.grid().at(5, 2, 1);
        Vec3 ear = util.vector().centerOf(warner), dish = util.vector().centerOf(radar);
        scene.world().showSection(util.select().fromTo(1, 1, 5, 1, 2, 6), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(ear).placeNearTarget()
                .text("The receiver only listens. Nobody can find it by that, and it needs no switching on");
        scene.idle(90);
        scene.world().showSection(util.select().fromTo(5, 1, 1, 5, 2, 1), Direction.DOWN);
        scene.idle(15);
        radiate(scene, radar);
        scene.overlay().showLine(PonderPalette.OUTPUT, ear, dish, 100);
        scene.overlay().showText(110).attachKeyFrame().colored(PonderPalette.OUTPUT).pointAt(ear).placeNearTarget()
                .text("It hears a radar from twice the range that radar sees at, and beeps. A monitor linked to it shows a line towards the radar");
        scene.idle(120);
        scene.overlay().showLine(PonderPalette.RED, ear, dish, 100);
        for (int i = 0; i < 5; i++) {
            scene.effects().emitParticles(ear.add(0, 0.5, 0), scene.effects().simpleParticleEmitter(ParticleTypes.NOTE, Vec3.ZERO), 1, 1);
            if (i == 0) scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.RED).pointAt(ear).placeNearTarget()
                    .text("A red line and beeping without a stop: a tracking radar holds this very vehicle, expect a shot");
            scene.idle(20);
        }
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(2, 1, 3, 4, 3, 3), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(90).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(util.vector().of(3, 3, 3.5)).placeNearTarget()
                .text("Get behind land and the radar loses you");
        scene.idle(100);
        scene.overlay().showText(100).attachKeyFrame().pointAt(ear).placeNearTarget()
                .text("The output held of its bus port can set off smoke or anything else by itself");
        scene.idle(110);
        scene.markAsFinished();
    }

    static void monitor(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("monitor", "One picture from all stations");
        scene.configureBasePlate(0, 0, 9);
        scene.scaleSceneView(0.75F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos search = util.grid().at(1, 3, 7), track = util.grid().at(1, 2, 4), first = util.grid().at(4, 2, 6);
        Vec3 antenna = util.vector().centerOf(search), glass = util.vector().of(4.5, 2.5, 6.8);
        scene.world().showSection(util.select().fromTo(4, 1, 7, 6, 3, 7), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(1, 1, 7, 1, 3, 7), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(1, 1, 4, 1, 2, 4), Direction.DOWN);
        scene.idle(15);
        scene.world().showSection(util.select().position(first), Direction.SOUTH);
        scene.idle(15);
        scene.overlay().showControls(glass, Pointing.DOWN, 40).rightClick().withItem(Navy.MONITOR_ITEM.toStack());
        scene.overlay().showText(90).attachKeyFrame().pointAt(glass).placeNearTarget()
                .text("Right-click a monitor with another one: they grow into one screen, up to 8 by 8, of any rectangular shape");
        scene.idle(15);
        for (int[] size : new int[][]{{2, 1}, {3, 1}, {3, 2}}) {
            Selection added = size[1] == 1 ? util.select().position(first.east(size[0] - 1)) : util.select().fromTo(first.above(), first.offset(2, 1, 0));
            scene.world().showSection(added, Direction.SOUTH);
            scene.idle(10);
            for (int y = 0; y < size[1]; y++) for (int x = 0; x < size[0]; x++) {
                int cellX = x, cellY = y;
                scene.world().modifyBlockEntity(first.offset(size[0] - 1 - x, y, 0), MonitorBlockEntity.class, m -> m.cell(cellX, cellY, size[0], size[1]));
            }
            scene.idle(5);
        }
        scene.idle(45);
        Vec3 middle = util.vector().of(5.5, 3, 6.8), air = util.vector().of(0.5, 3, 0.5);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        ToolScenes.change(scene, air, () -> marks.tool(ConnectorTool.RADAR));
        scene.overlay().showText(90).attachKeyFrame().independent(20)
                .text("A monitor shows only what is linked to it. Take the connector and Shift + right-click in the air until the mode is radars and monitor");
        scene.idle(100);
        connect(scene, middle, Pointing.DOWN, () -> marks.monitor(new AABB(4, 2, 6, 7, 4, 7)));
        scene.overlay().showText(60).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("Right-click the monitor to select it...");
        scene.idle(70);
        connect(scene, antenna, Pointing.DOWN, () -> marks.station(search));
        radiate(scene, search);
        connect(scene, util.vector().centerOf(track), Pointing.DOWN, () -> marks.station(track));
        radiate(scene, track);
        scene.overlay().showText(90).pointAt(antenna).placeNearTarget()
                .text("...then the radars, sonars and warning receivers. One more click on a linked one unlinks it");
        scene.idle(100);

        scene.overlay().showText(90).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("The optics channels of guns are linked in the optics and sight mode of the connector: there the monitor takes the place of a sight");
        scene.idle(100);
        connect(scene, middle, Pointing.DOWN, marks::clear);
        scene.overlay().showText(60).pointAt(middle).placeNearTarget()
                .text("Right-click the monitor again to finish");
        scene.idle(70);

        scene.overlay().showText(90).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("The bow is up, the own vehicle in the middle. What several stations see is one mark, and everyone near sees the picture");
        scene.idle(100);
        scene.overlay().showControls(middle, Pointing.DOWN, 70).rightClick();
        scene.overlay().showText(110).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("Right-click the glass: a mark chooses the target, keys switch a radar on, send a ping or fire. The wheel changes the scale, a hint under the crosshair says what a click does, the key in the corner opens a window");
        scene.idle(120);
        scene.markAsFinished();
    }

    /** The land the channels draw, and the tablet. */
    static void monitorMap(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("monitor_map", "Map from optics channels and the tablet");
        scene.configureBasePlate(0, 0, 9);
        scene.scaleSceneView(0.75F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos first = util.grid().at(4, 2, 6), channel = util.grid().at(7, 2, 2);
        Vec3 middle = util.vector().of(5.5, 3, 6.8), lens = util.vector().centerOf(channel), air = util.vector().of(0.5, 3, 0.5);
        scene.world().showSection(util.select().fromTo(4, 1, 7, 6, 3, 7), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(4, 2, 6, 6, 3, 6), Direction.DOWN);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) {
            int cellX = x, cellY = y;
            scene.world().modifyBlockEntity(first.offset(2 - x, y, 0), MonitorBlockEntity.class, m -> m.cell(cellX, cellY, 3, 2));
        }
        scene.idle(5);
        scene.world().showSection(util.select().fromTo(7, 1, 2, 7, 2, 2), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("An optics channel linked to a monitor is a camera as well: the land in front of its lens is drawn under the marks");
        scene.idle(100);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        connect(scene, middle, Pointing.DOWN, () -> marks.monitor(new AABB(4, 2, 6, 7, 4, 7)));
        connect(scene, lens, Pointing.DOWN, () -> marks.link(LinkType.MODULE, channel, 1));
        scene.overlay().showText(100).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Link it in the optics and sight mode of the connector: first the monitor, then the channel. It needs no gun and no bearings");
        scene.idle(110);
        connect(scene, middle, Pointing.DOWN, marks::clear);
        scene.overlay().showText(110).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("It draws the whole sector of 70 degrees it faces up to 2000 blocks away, what is not loaded as it was last saved");
        scene.idle(120);
        scene.overlay().showText(80).pointAt(middle).placeNearTarget()
                .text("What was seen stays on the map. Turn the channel or drive on, and the map grows");
        scene.idle(90);
        scene.overlay().showControls(middle, Pointing.DOWN, 40).rightClick();
        scene.overlay().showText(60).pointAt(middle).placeNearTarget()
                .text("The Map key shows the land and hides it. Under More: Clear forgets what was drawn, Keep heat holds warm marks until a lens sweeps the place again");
        scene.idle(70);
        scene.overlay().showText(110).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("A day channel draws the land as a map does, a thermal one in its own colours with living things and vehicles lit. Both over the same land give a fused picture");
        scene.idle(120);
        scene.overlay().showControls(middle, Pointing.DOWN, 60).rightClick();
        scene.overlay().showText(110).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(middle).placeNearTarget()
                .text("Click the explored land under the scope: the guns are laid on that point, and Fire works as on a target. Click the cross to let it go");
        scene.idle(120);

        scene.overlay().showControls(middle, Pointing.DOWN, 60).rightClick().withItem(Navy.TABLET.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("A tablet is a monitor to carry. Right-click the monitor with it to link it...");
        scene.idle(90);
        scene.overlay().showControls(air, Pointing.DOWN, 70).rightClick().withItem(Navy.TABLET.toStack());
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.GREEN).independent(20)
                .text("...then right-click anywhere else: the same picture and the same keys in your hands, as long as the vehicle is loaded");
        scene.idle(110);
        scene.overlay().showText(110).attachKeyFrame().pointAt(middle).placeNearTarget()
                .text("Link binoculars to the monitor with a right-click: what you look at through them is put on its map too");
        scene.idle(120);
        scene.overlay().showText(110).attachKeyFrame().independent(20)
                .text("In the monitor's window, hold the middle button to drag the map; a middle click brings your vehicle back to the middle");
        scene.idle(120);
        scene.overlay().showText(110).attachKeyFrame().independent(20)
                .text("A point ranged with linked binoculars becomes the mark: the guns are laid on it");
        scene.idle(120);
        scene.overlay().showText(110).independent(20)
                .text("In the window the digit keys load the round of that number, and the Aim key of a channel stops its guns from turning");
        scene.idle(120);
        scene.markAsFinished();
    }

    /** A turret on Synaxis motors, without a sight. */
    static void monitorGuns(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("monitor_guns", "A monitor in place of a sight");
        scene.configureBasePlate(0, 0, 9);
        scene.scaleSceneView(0.75F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos turretMotor = util.grid().at(3, 1, 4), gunMotor = util.grid().at(2, 3, 4), mount = util.grid().at(3, 3, 4);
        BlockPos radar = util.grid().at(7, 2, 3), monitor = util.grid().at(7, 2, 6);
        Vec3 turretSide = util.vector().blockSurface(turretMotor, Direction.WEST), gunSide = util.vector().blockSurface(gunMotor, Direction.WEST);
        Vec3 weapon = util.vector().blockSurface(mount, Direction.NORTH), antenna = util.vector().centerOf(radar);
        BlockPos channel = util.grid().at(4, 3, 3);
        Vec3 lens = util.vector().centerOf(channel), glass = util.vector().of(7.5, 2.5, 6.8), air = util.vector().of(0.5, 3, 0.5);
        scene.world().showSection(util.select().fromTo(7, 1, 7, 7, 2, 7).add(util.select().position(monitor)), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(7, 1, 3, 7, 2, 3), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(turretMotor), Direction.DOWN);
        scene.idle(5);
        ElementLink<WorldSectionElement> turret = scene.world().showIndependentSection(util.select().fromTo(2, 2, 3, 4, 2, 5).add(util.select().position(gunMotor)).add(util.select().position(channel)), Direction.DOWN);
        scene.world().configureCenterOfRotation(turret, util.vector().centerOf(3, 2, 4));
        scene.idle(5);
        ElementLink<WorldSectionElement> gun = scene.world().showIndependentSection(util.select().position(mount).add(util.select().fromTo(3, 4, 0, 3, 4, 5)), Direction.DOWN);
        scene.world().configureCenterOfRotation(gun, util.vector().centerOf(mount));
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("A turret on Synaxis motors with an optics channel. A monitor can take the place of its sight");
        scene.idle(100);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        connect(scene, glass, Pointing.DOWN, () -> marks.monitor(new AABB(monitor)));
        connect(scene, antenna, Pointing.DOWN, () -> marks.station(radar));
        radiate(scene, radar);
        scene.overlay().showText(90).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("With the connector in its optics and sight mode select the monitor as you would a sight, and link a tracking radar...");
        scene.idle(100);
        connect(scene, lens, Pointing.RIGHT, () -> marks.link(LinkType.MODULE, channel, 1));
        scene.overlay().showText(70).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("...then the optics channel");
        scene.idle(80);
        run(scene, () -> marks.mode(LinkType.TURRET_BEARING));
        connect(scene, turretSide, Pointing.UP, () -> marks.link(LinkType.TURRET_BEARING, turretMotor, 1));
        run(scene, () -> marks.mode(LinkType.GUN_BEARING));
        connect(scene, gunSide, Pointing.UP, () -> marks.link(LinkType.GUN_BEARING, gunMotor, 1));
        run(scene, () -> marks.mode(LinkType.CANNON));
        connect(scene, weapon, Pointing.RIGHT, () -> marks.link(LinkType.CANNON, mount, 1));
        scene.overlay().showText(100).attachKeyFrame().pointAt(gunSide).placeNearTarget()
                .text("Shift + wheel picks what to link: the turret bearing, the gun bearing and the cannon go to the channel, just as with a sight");
        scene.idle(110);
        connect(scene, glass, Pointing.DOWN, marks::clear);

        scene.overlay().showControls(glass, Pointing.DOWN, 40).rightClick();
        scene.overlay().showText(100).attachKeyFrame().pointAt(glass).placeNearTarget()
                .text("Choose a target on the glass: the gun follows it, ahead of it by the flight of the shell");
        turn(scene, turret, gun, 35, 30);
        scene.world().rotateSection(gun, 8, 0, 0, 30);
        scene.idle(45);
        turn(scene, turret, gun, -50, 50);
        scene.idle(65);
        scene.overlay().showText(100).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("Only a tracking radar knows how a target moves, and a cannon waits for one. By a search radar or a sonar it turns to the target, but does not fire");
        scene.idle(110);
        scene.overlay().showText(110).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(glass).placeNearTarget()
                .text("Hold the Fire key of the monitor or give its bus input \"fire\" a signal: the chosen weapon of each channel shoots while it is on target");
        scene.idle(120);

        BlockPos tube = util.grid().at(0, 2, 5);
        Vec3 side = util.vector().blockSurface(tube.below(), Direction.WEST);
        BlockPos second = util.grid().at(0, 2, 7);
        Vec3 tubeLens = util.vector().centerOf(second);
        scene.world().showSection(util.select().fromTo(0, 1, 5, 0, 2, 7), Direction.DOWN);
        scene.idle(15);
        connect(scene, glass, Pointing.DOWN, () -> marks.monitor(new AABB(monitor)));
        connect(scene, tubeLens, Pointing.UP, () -> marks.link(LinkType.MODULE, second, 2));
        connect(scene, side, Pointing.UP, () -> marks.link(LinkType.GUN_BEARING, tube.below(), 2));
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Torpedo tubes and missile launchers are linked to a channel the same way. In a bearing mode one click on a mount links its bearings and a CBC cannon; other weapons are linked in the cannon mode. For them a mark with a distance is enough, a search radar or the echo of a sonar");
        scene.idle(120);
        scene.overlay().showText(140).attachKeyFrame().pointAt(glass).placeNearTarget()
                .text("The key with the count in the corner lists the weapons of every channel; on a wide screen they are beside the scope already, and the key swaps them for the marks. A click chooses one. With Battery on, a click takes a weapon in or out, and all that are in fire together or one after another: the key beside it sets the pause. Arm off: the weapon turns but does not fire");
        scene.idle(150);

        BlockPos arm = util.grid().at(5, 1, 7), receiver = util.grid().at(7, 3, 7);
        Vec3 loader = util.vector().centerOf(arm), eye = util.vector().centerOf(receiver);
        run(scene, marks::deselect);
        scene.world().showSection(util.select().position(arm).add(util.select().position(receiver)), Direction.DOWN);
        scene.idle(15);
        connect(scene, glass, Pointing.DOWN, () -> marks.monitor(new AABB(monitor)));
        run(scene, () -> marks.link(LinkType.MODULE, channel, 1));
        run(scene, () -> marks.mode(LinkType.LOADER));
        connect(scene, loader, Pointing.DOWN, () -> marks.link(LinkType.LOADER, arm, 1));
        scene.overlay().showText(120).attachKeyFrame().pointAt(loader).placeNearTarget()
                .text("Link a loading arm to the channel, and the list of weapons gets a key for each kind of round in its reach: a click loads one");
        scene.idle(130);
        run(scene, () -> marks.mode(LinkType.LASER_RECEIVER));
        connect(scene, eye, Pointing.DOWN, () -> marks.link(LinkType.LASER_RECEIVER, receiver, 1));
        scene.overlay().showText(130).attachKeyFrame().pointAt(eye).placeNearTarget()
                .text("A laser receiver puts a line towards whoever lases you on the picture. Its key switches auto-align: with no target chosen, the turret turns to the laser");
        scene.idle(140);
        run(scene, marks::clear);
        scene.markAsFinished();
    }

    /** Crafts & Additions' generator and wires, the scene is there only with that mod. */
    static void power(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("power", "Feeding radars and sonars");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos radar = util.grid().at(4, 2, 4), far = util.grid().at(5, 2, 1);
        Selection generator = util.select().fromTo(2, 1, 4, 3, 2, 4), shaft = util.select().fromTo(2, 2, 4, 3, 2, 4);
        Vec3 antenna = util.vector().centerOf(radar), alternator = util.vector().centerOf(3, 2, 4), dish = util.vector().centerOf(far);
        scene.world().showSection(util.select().fromTo(4, 1, 4, 4, 2, 4), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(antenna).placeNearTarget()
                .text("A radar runs on electric energy, FE. It takes it only while it is switched on: 80 a tick for a search radar, 120 for a tracking one");
        scene.idle(100);

        scene.world().showSection(generator, Direction.EAST);
        scene.idle(15);
        scene.world().setKineticSpeed(shaft, 64);
        scene.idle(10);
        radiate(scene, radar);
        scene.overlay().showText(100).attachKeyFrame().pointAt(alternator).placeNearTarget()
                .text("Put an alternator of Create Crafts & Additions against any side of it and turn the shaft. Any other source of FE will do too");
        scene.idle(110);
        scene.overlay().showText(80).pointAt(alternator).placeNearTarget()
                .text("57 RPM are enough for a search radar, 86 for a tracking one");
        scene.idle(90);

        scene.world().showSection(util.select().fromTo(5, 1, 1, 5, 2, 1), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(3, 3, 4), Direction.DOWN);
        scene.idle(15);
        scene.world().setKineticSpeed(shaft, 160);
        scene.overlay().showBigLine(PonderPalette.OUTPUT, util.vector().of(3.5, 3.3, 4.5), dish, 100);
        radiate(scene, far);
        scene.overlay().showText(100).attachKeyFrame().pointAt(dish).placeNearTarget()
                .text("If the generator is elsewhere on the vehicle, put a connector on the generator and lead the wire from it straight to the radar. A copper spool will do");
        scene.idle(110);

        scene.world().setKineticSpeed(shaft, 0);
        scene.world().modifyBlockEntity(radar, RadarBlockEntity.class, r -> r.charge(false));
        scene.world().modifyBlockEntity(far, RadarBlockEntity.class, r -> r.charge(false));
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.RED).pointAt(antenna).placeNearTarget()
                .text("Without energy the antenna stops, and the monitor says why. The radar comes back by itself when the energy does");
        scene.idle(110);
        scene.overlay().showText(100).attachKeyFrame().pointAt(alternator).placeNearTarget()
                .text("A sonar is fed the same way. It needs next to nothing to listen, 2 FE a tick, but every ping takes 2000 FE at once");
        scene.idle(110);
        scene.markAsFinished();
    }

    private static void radiate(SceneBuilder scene, BlockPos radar) {
        scene.world().modifyBlockEntity(radar, RadarBlockEntity.class, r -> r.charge(true));
        scene.world().modifyBlock(radar, state -> state.setValue(RadarBlock.ON, true), false);
        scene.effects().indicateSuccess(radar);
    }

    private NavyScenes() {}
}
