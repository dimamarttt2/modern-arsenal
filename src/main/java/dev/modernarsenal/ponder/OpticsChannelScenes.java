package dev.modernarsenal.ponder;

import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import com.verr1.synaxis.registry.SynaxisItems;
import dev.modernarsenal.offset.OffsetFeature;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.block.OpticsModuleBlockEntity;
import dev.modernarsenal.optics.block.SightBlockEntity;
import dev.modernarsenal.optics.client.OpticsClient;
import dev.modernarsenal.weapons.atgm.launcher.AtgmTubeBlock;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** What an optics channel is for, how it lays a gun, and how several of them share one sight. */
final class OpticsChannelScenes {

    /** How much higher the second build of a structure is kept, see scripts/ponder_plates.py. */
    private static final int UP = 8;

    static void linking(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_channel_linking", "Linking an optics channel to a sight");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos channel = util.grid().at(3, 2, 1);
        BlockPos sight = util.grid().at(1, 2, 3);
        Vec3 lens = util.vector().centerOf(channel);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F);

        scene.world().showSection(util.select().fromTo(3, 1, 1, 3, 2, 1), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(70).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("An optics channel is a camera: the gunner sees what its lens sees");
        scene.idle(80);

        scene.world().showSection(util.select().fromTo(1, 1, 3, 2, 2, 3), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(60).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("The sight is where the gunner looks from");
        scene.idle(70);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        scene.overlay().showText(60).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("Right-click the sight with the connector to select it...");
        scene.idle(70);
        connect(scene, lens, Pointing.UP, () -> marks.link(LinkType.MODULE, channel, 1));
        scene.overlay().showText(60).pointAt(lens).placeNearTarget()
                .text("...then the channel to link it. The arrow shows where it looks");
        scene.idle(75);
        run(scene, marks::clear);

        scene.overlay().showControls(screen, Pointing.UP, 50).rightClick();
        scene.overlay().showText(60).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(screen).placeNearTarget()
                .text("Right-click the sight to look through the channel, sneak to leave");
        scene.idle(75);

        scene.overlay().showControls(lens, Pointing.DOWN, 60).leftClick().withItem(OffsetFeature.ADJUSTER.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("The adjusting wrench moves a channel up to 10 blocks from its place and turns it");
        for (int down = 1; down <= 6; down++) {
            int offset = -down;
            scene.world().modifyBlockEntityNBT(util.select().position(channel), OpticsModuleBlockEntity.class, tag -> tag.putInt("offsetY", offset));
            scene.idle(4);
        }
        scene.idle(65);

        Vec3 lowered = lens.add(0, -6 / 16.0, 0);
        scene.overlay().showControls(lowered, Pointing.DOWN, 60).rightClick().whileSneaking();
        scene.overlay().showText(70).attachKeyFrame().pointAt(lowered).placeNearTarget()
                .text("Sneak + right-click opens its settings: zoom, reticle, turn rates");
        scene.idle(80);
        scene.markAsFinished();
    }

    /** A turret on Synaxis motors, then a cannon on a cannon mount laid through kinetic resistors. */
    static void aiming(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("optics_channel_aiming", "Laying a gun through an optics channel");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.8F);
        scene.showBasePlate();
        scene.idle(10);
        motors(scene, util);
        scene.idle(25);
        resistors(scene, util);
        scene.markAsFinished();
    }

    private static void motors(CreateSceneBuilder scene, SceneBuildingUtil util) {
        BlockPos turretMotor = util.grid().at(3, 1, 4), gunMotor = util.grid().at(2, 3, 4), mount = util.grid().at(3, 3, 4);
        BlockPos sight = util.grid().at(2, 3, 5), channel = util.grid().at(2, 3, 3), carried = turretMotor.above();
        Vec3 turretSide = util.vector().blockSurface(turretMotor, Direction.WEST);
        Vec3 gunSide = util.vector().blockSurface(gunMotor, Direction.WEST);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F);
        Vec3 lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0);
        Vec3 breech = util.vector().blockSurface(util.grid().at(3, 4, 5), Direction.WEST);

        scene.world().showSection(util.select().position(turretMotor), Direction.DOWN);
        scene.idle(5);
        ElementLink<WorldSectionElement> turret = scene.world().showIndependentSection(util.select().position(carried), Direction.DOWN);
        scene.world().configureCenterOfRotation(turret, util.vector().centerOf(carried));
        scene.idle(15);
        scene.overlay().showControls(turretSide, Pointing.UP, 60).rightClick();
        scene.overlay().showOutline(PonderPalette.GREEN, carried, util.select().position(carried), 90);
        scene.overlay().showText(90).attachKeyFrame().pointAt(turretSide).placeNearTarget()
                .text("The turret turns on a Synaxis motor. Assemble & Connect in its settings makes the block in front of it a body of its own");
        scene.idle(100);

        scene.world().showSectionAndMerge(util.select().fromTo(2, 2, 3, 4, 2, 5).substract(util.select().position(carried)), Direction.DOWN, turret);
        scene.idle(10);
        scene.world().showSectionAndMerge(util.select().position(gunMotor), Direction.DOWN, turret);
        scene.idle(5);
        scene.world().showSectionAndMerge(util.select().position(sight).add(util.select().position(channel)), Direction.DOWN, turret);
        scene.idle(5);
        ElementLink<WorldSectionElement> gun = scene.world().showIndependentSection(util.select().position(mount), Direction.DOWN);
        scene.world().configureCenterOfRotation(gun, util.vector().centerOf(mount));
        scene.idle(10);
        scene.world().showSectionAndMerge(util.select().fromTo(3, 4, 0, 3, 4, 5), Direction.DOWN, gun);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(breech).placeNearTarget()
                .text("The turret is built on that block. Its second motor raises a fixed cannon mount with the cannon");
        scene.idle(100);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        connect(scene, lens, Pointing.UP, () -> marks.link(LinkType.MODULE, channel, 1));
        ItemStack connector = OpticsRegistries.OPTICS_CONNECTOR.toStack();
        scene.overlay().showControls(lens, Pointing.RIGHT, 60).scroll().whileSneaking().withItem(connector);
        scene.overlay().showText(80).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("With the sight and its channel linked, Shift + mouse wheel with the connector chooses what to link next");
        scene.idle(90);
        connect(scene, turretSide, Pointing.UP, () -> marks.link(LinkType.TURRET_BEARING, turretMotor, 1));
        scene.overlay().showText(50).attachKeyFrame().pointAt(turretSide).placeNearTarget()
                .text("Turret bearing: the motor under the turret");
        scene.idle(60);
        connect(scene, gunSide, Pointing.UP, () -> marks.link(LinkType.GUN_BEARING, gunMotor, 1));
        scene.overlay().showText(50).pointAt(gunSide).placeNearTarget()
                .text("Gun bearing: the motor that raises the gun");
        scene.idle(60);
        Vec3 front = util.vector().blockSurface(mount, Direction.NORTH);
        connect(scene, front, Pointing.RIGHT, () -> marks.link(LinkType.CANNON, mount, 1));
        scene.overlay().showText(60).pointAt(front).placeNearTarget()
                .text("Weapon: the cannon mount, so the sight corrects for its shell");
        scene.idle(75);
        run(scene, marks::clear);

        scene.overlay().showText(110).attachKeyFrame().independent(20)
                .text("Now the turret and the gun follow the gunner's gaze");
        turn(scene, turret, gun, 40, 30);
        scene.idle(40);
        turn(scene, turret, gun, -40, 30);
        scene.idle(35);
        scene.world().rotateSection(gun, 12, 0, 0, 20);
        scene.idle(30);
        scene.world().rotateSection(gun, -12, 0, 0, 20);
        scene.idle(30);

        scene.world().hideIndependentSection(gun, Direction.UP);
        scene.idle(5);
        scene.world().hideIndependentSection(turret, Direction.UP);
        scene.world().hideSection(util.select().position(turretMotor), Direction.UP);
    }

    private static void resistors(CreateSceneBuilder scene, SceneBuildingUtil util) {
        Vec3 down = new Vec3(0, -UP, 0);
        BlockPos yaw = util.grid().at(3, UP + 2, 4), pitch = util.grid().at(2, UP + 3, 4), mount = util.grid().at(3, UP + 3, 4);
        BlockPos sight = util.grid().at(0, UP + 1, 2), channel = util.grid().at(0, UP + 2, 1);
        Vec3 yawSide = util.vector().blockSurface(yaw, Direction.NORTH).add(down);
        Vec3 pitchSide = util.vector().blockSurface(pitch, Direction.NORTH).add(down);
        Vec3 mountSide = util.vector().blockSurface(mount, Direction.NORTH).add(down);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F).add(down);
        Vec3 lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0).add(down);
        Selection engines = util.select().fromTo(1, UP + 1, 4, 3, UP + 1, 4).add(util.select().position(1, UP + 3, 4));

        scene.world().setKineticSpeed(engines, 32);
        ElementLink<WorldSectionElement> drive = scene.world().showIndependentSection(util.select().fromTo(1, UP + 1, 4, 3, UP + 3, 4), Direction.DOWN);
        scene.world().moveSection(drive, down, 0);
        scene.idle(10);
        ElementLink<WorldSectionElement> cannon = scene.world().showIndependentSection(util.select().fromTo(3, UP + 5, 0, 3, UP + 5, 5), Direction.DOWN);
        scene.world().configureCenterOfRotation(cannon, util.vector().centerOf(3, UP + 5, 4));
        scene.world().moveSection(cannon, down, 0);
        scene.idle(10);
        ElementLink<WorldSectionElement> post = scene.world().showIndependentSection(util.select().fromTo(0, UP + 1, 1, 0, UP + 2, 2), Direction.DOWN);
        scene.world().moveSection(post, down, 0);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(mountSide).placeNearTarget()
                .text("A cannon in the world, on an ordinary cannon mount, is laid by the shafts of the mount");
        scene.idle(90);
        scene.overlay().showOutline(PonderPalette.OUTPUT, yaw, util.select().position(yaw.below(UP)), 90);
        scene.overlay().showOutline(PonderPalette.OUTPUT, pitch, util.select().position(pitch.below(UP)), 90);
        scene.overlay().showText(90).attachKeyFrame().colored(PonderPalette.OUTPUT).pointAt(yawSide).placeNearTarget()
                .text("Put a Synaxis Kinetic Resistor between the engine and each shaft: yaw from below, pitch from the side");
        scene.idle(100);

        LinkMarks marks = marks(scene, down);
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        connect(scene, lens, Pointing.DOWN, () -> marks.link(LinkType.MODULE, channel, 1));
        connect(scene, yawSide, Pointing.RIGHT, () -> marks.link(LinkType.RESISTOR_X, yaw, 1));
        scene.overlay().showText(50).attachKeyFrame().pointAt(yawSide).placeNearTarget()
                .text("Yaw resistor (X)");
        scene.idle(60);
        connect(scene, pitchSide, Pointing.RIGHT, () -> marks.link(LinkType.RESISTOR_Y, pitch, 1));
        scene.overlay().showText(50).pointAt(pitchSide).placeNearTarget()
                .text("Pitch resistor (Y)");
        scene.idle(60);
        connect(scene, mountSide, Pointing.RIGHT, () -> marks.link(LinkType.CANNON, mount, 1));
        scene.overlay().showText(50).pointAt(mountSide).placeNearTarget()
                .text("Weapon: the cannon mount");
        scene.idle(65);
        run(scene, marks::clear);

        scene.overlay().showText(120).attachKeyFrame().independent(20)
                .text("The engine keeps turning, and the sight lets through as much as the gun has to move");
        scene.world().setKineticSpeed(util.select().position(yaw), 16);
        scene.world().rotateSection(cannon, 0, 40, 0, 30);
        layMount(scene, util, mount, "CannonYaw", 180, 140, 30);
        scene.idle(5);
        scene.world().rotateSection(cannon, 0, -40, 0, 30);
        layMount(scene, util, mount, "CannonYaw", 140, 180, 30);
        scene.world().setKineticSpeed(util.select().position(yaw), 0);
        scene.idle(5);
        scene.world().setKineticSpeed(util.select().position(pitch), 16);
        scene.world().rotateSection(cannon, 15, 0, 0, 20);
        layMount(scene, util, mount, "CannonPitch", 0, 15, 20);
        scene.world().setKineticSpeed(util.select().position(pitch), 0);
        scene.idle(40);
    }

    static void several(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_channel_several", "Several channels on one sight");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos sight = util.grid().at(1, 2, 4);
        BlockPos commander = util.grid().at(5, 2, 3);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F);
        Vec3 day = util.vector().centerOf(2, 2, 1).add(0, -6 / 16.0, 0);
        Vec3 thermal = util.vector().centerOf(4, 2, 1).add(0, -6 / 16.0, 0);
        Vec3 head = util.vector().centerOf(commander).add(0, -6 / 16.0, 0);

        scene.world().showSection(util.select().fromTo(1, 1, 4, 2, 2, 4), Direction.DOWN);
        scene.idle(10);
        for (int[] at : new int[][]{{2, 1}, {4, 1}, {5, 3}}) {
            scene.world().showSection(util.select().fromTo(at[0], 1, at[1], at[0], 2, at[1]), Direction.DOWN);
            scene.idle(5);
        }
        scene.idle(10);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.sight(sight));
        for (int i = 0; i < 3; i++) {
            int number = i + 1;
            BlockPos channel = new BlockPos[]{util.grid().at(2, 2, 1), util.grid().at(4, 2, 1), commander}[i];
            scene.idle(8);
            run(scene, () -> marks.link(LinkType.MODULE, channel, number));
        }
        scene.overlay().showText(70).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("One sight takes up to %1$s channels", SightBlockEntity.MAX_STATIONS);
        scene.idle(85);

        scene.overlay().showText(90).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("%1$s in the sight switches to the next channel", key(OpticsClient.CYCLE));
        for (int next : new int[]{1, 2, 3, 1}) {
            run(scene, () -> marks.activate(next));
            scene.idle(25);
        }
        run(scene, marks::clear);

        scene.overlay().showOutline(PonderPalette.OUTPUT, day, util.select().position(2, 2, 1), 170);
        scene.overlay().showOutline(PonderPalette.OUTPUT, thermal, util.select().position(4, 2, 1), 170);
        scene.overlay().showText(80).attachKeyFrame().colored(PonderPalette.OUTPUT).pointAt(day).placeNearTarget()
                .text("Channels with the same gaze group, 1-%1$s in the settings, look at one point and aim together", OpticsModuleBlockEntity.MAX_GAZE_GROUP);
        scene.idle(90);
        scene.overlay().showText(80).pointAt(thermal).placeNearTarget()
                .text("%1$s switches from the day channel to the thermal imager of its group and back", key(OpticsClient.THERMAL));
        scene.idle(90);
        scene.overlay().showText(70).attachKeyFrame().pointAt(day).placeNearTarget()
                .text("Group 0 leaves the channel its own gaze");
        scene.idle(80);

        look(scene, util, commander, 80, 0);
        scene.overlay().showText(100).attachKeyFrame().pointAt(head).placeNearTarget()
                .text("The head of a commander's channel turns all round by itself, and the commander has groups of their own");
        scene.idle(45);
        look(scene, util, commander, -60, 15);
        scene.idle(45);
        look(scene, util, commander, 0, 0);
        scene.idle(30);
        scene.markAsFinished();
    }

    /** Redstone out of a channel through Synaxis's controller wire. */
    static void wires(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_channel_wires", "Redstone from an optics channel");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos channel = util.grid().at(1, 2, 1), lamp = util.grid().at(4, 1, 1), tube = util.grid().at(5, 2, 4);
        Vec3 lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0);
        Vec3 lampSide = util.vector().blockSurface(lamp, Direction.WEST), tubeSide = util.vector().blockSurface(tube, Direction.WEST);
        ItemStack cable = SynaxisItems.CONTROLLER_WIRE_CABLE.get().getDefaultInstance();
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
        WireMarks marks = new WireMarks();
        scene.addInstruction(s -> {
            marks.clear();
            s.addElement(marks);
        });
        scene.overlay().showText(90).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("An optics channel can give out redstone, through the Controller Wire Cable of Synaxis");
        scene.idle(100);

        scene.overlay().showControls(lens, Pointing.DOWN, 40).rightClick().withItem(cable);
        scene.idle(12);
        run(scene, () -> marks.source(channel, "x+"));
        scene.overlay().showText(70).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Right-click the channel with the cable to take the signals from it");
        scene.idle(80);
        scene.overlay().showControls(lens, Pointing.DOWN, 90).scroll().withItem(cable);
        scene.overlay().showText(130).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("The mouse wheel picks the signal: x+ x- y+ y- say where the barrel has to go, occupied that someone looks, b0-b31 are the buttons of the gunner");
        for (String signal : new String[]{"x-", "y+", "y-", "roll+", "roll-", "thrust+", "thrust-", "occupied"}) {
            scene.idle(9);
            run(scene, () -> marks.signal(signal));
        }
        scene.idle(68);

        scene.overlay().showControls(lampSide, Pointing.UP, 40).rightClick().withItem(cable);
        scene.idle(12);
        run(scene, () -> marks.wire(lamp, Direction.WEST));
        scene.overlay().showText(80).attachKeyFrame().pointAt(lampSide).placeNearTarget()
                .text("Right-click a face of a block: it gets the signal there as redstone. One more click takes the wire off");
        scene.idle(90);
        scene.overlay().showControls(lens, Pointing.DOWN, 30).scroll().withItem(cable);
        scene.idle(15);
        run(scene, () -> marks.signal("accepting_input"));
        scene.idle(9);
        run(scene, () -> marks.signal("b0"));
        scene.idle(12);
        scene.overlay().showControls(tubeSide, Pointing.UP, 40).rightClick().withItem(cable);
        scene.idle(12);
        run(scene, () -> marks.wire(tube, Direction.WEST));
        scene.overlay().showText(80).attachKeyFrame().pointAt(tubeSide).placeNearTarget()
                .text("Each signal goes to as many blocks as needed, such as a button to an ATGM");
        scene.idle(90);
        run(scene, marks::clear);

        scene.world().modifyBlock(lamp, state -> state.setValue(RedstoneLampBlock.LIT, true), false);
        scene.effects().createRedstoneParticles(lamp, 0xFF0000, 10);
        scene.overlay().showText(80).attachKeyFrame().pointAt(lampSide).placeNearTarget()
                .text("The signals are there only while someone looks through the channel");
        scene.idle(90);
        scene.world().modifyBlock(tube, state -> state.setValue(AtgmTubeBlock.LOADED, 0), false);
        scene.effects().emitParticles(util.vector().centerOf(tube).add(0, 0, -1), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, -0.2)), 6, 6);
        scene.overlay().showText(100).pointAt(tubeSide).placeNearTarget()
                .text("The gunner presses b0 and the missile is off. The keys are set in the channel's settings, on the Control chair page");
        scene.idle(110);
        scene.world().modifyBlock(lamp, state -> state.setValue(RedstoneLampBlock.LIT, false), false);
        scene.idle(20);
        scene.markAsFinished();
    }

    /** The marks of a connector in the scene, empty so far. */
    static LinkMarks marks(SceneBuilder scene, Vec3 shift) {
        LinkMarks marks = new LinkMarks(shift);
        scene.addInstruction(s -> {
            marks.clear();
            s.addElement(marks);
        });
        return marks;
    }

    /** A click with the connector, and what it links. */
    static void connect(SceneBuilder scene, Vec3 at, Pointing side, Runnable link) {
        scene.overlay().showControls(at, side, 30).rightClick().withItem(OpticsRegistries.OPTICS_CONNECTOR.toStack());
        scene.idle(12);
        run(scene, link);
        scene.idle(8);
    }

    static void run(SceneBuilder scene, Runnable action) {
        scene.addInstruction(s -> action.run());
    }

    /** Turns the drawn part of a cannon mount along with the cannon on it. */
    private static void layMount(SceneBuilder scene, SceneBuildingUtil util, BlockPos mount, String angle, float from, float to, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            float now = from + (to - from) * i / ticks;
            scene.world().modifyBlockEntityNBT(util.select().position(mount), BlockEntity.class, tag -> tag.putFloat(angle, now));
            scene.idle(1);
        }
    }

    private static void turn(SceneBuilder scene, ElementLink<WorldSectionElement> turret, ElementLink<WorldSectionElement> gun, double yaw, int ticks) {
        scene.world().rotateSection(turret, 0, yaw, 0, ticks);
        scene.world().rotateSection(gun, 0, yaw, 0, ticks);
    }

    /** Sends the channel's head to these angles; it gets there at its own rates. */
    static void look(SceneBuilder scene, SceneBuildingUtil util, BlockPos channel, float yaw, float pitch) {
        scene.world().modifyBlockEntityNBT(util.select().position(channel), OpticsModuleBlockEntity.class, tag -> {
            tag.putFloat("headTargetYaw", yaw);
            tag.putFloat("headTargetPitch", pitch);
        });
    }

    static String key(KeyMapping key) {
        return "[" + key.getTranslatedKeyMessage().getString() + "]";
    }

    private OpticsChannelScenes() {}
}
