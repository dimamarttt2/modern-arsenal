package dev.modernarsenal.ponder;

import com.simibubi.create.AllItems;
import com.verr1.synaxis.registry.SynaxisItems;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.item.ConnectorTool;
import dev.modernarsenal.weapons.MachineGunProfile;
import dev.modernarsenal.weapons.WeaponsRegistries;
import dev.modernarsenal.weapons.atgm.launcher.AtgmLauncherBlockEntity;
import dev.modernarsenal.weapons.atgm.launcher.AtgmTubeBlock;
import dev.modernarsenal.weapons.block.Gun;
import dev.modernarsenal.weapons.block.GunHost;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.function.Consumer;

import static dev.modernarsenal.ponder.OpticsChannelScenes.connect;
import static dev.modernarsenal.ponder.OpticsChannelScenes.marks;
import static dev.modernarsenal.ponder.OpticsChannelScenes.run;

/** Machine guns and guided missiles. */
final class WeaponScenes {

    static void machineGun(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("machine_gun", "Using a machine gun");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos gun = util.grid().at(2, 2, 2), lever = util.grid().at(4, 2, 2);
        Vec3 side = util.vector().centerOf(gun).add(-0.3, 0.3, 0);
        scene.world().showSection(util.select().fromTo(gun.below(), gun), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A pintle gun turns all round over a hatch. A ring-mounted one runs along an arc set in its settings");
        turn(scene, util, gun, false, 60, 0, 40);
        turn(scene, util, gun, false, 0, 0, 60);

        scene.overlay().showControls(side, Pointing.DOWN, 40).rightClick().withItem(WeaponsRegistries.BELT_12_7.toStack());
        scene.idle(12);
        gun(scene, util, gun, false, tag -> tag.put("magazine", stack("belt_box_12_7")));
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click it with an ammunition box of its calibre. The box that was in it comes back to you");
        scene.idle(100);

        scene.overlay().showControls(side, Pointing.DOWN, 40).rightClick();
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click with an empty hand to stand behind it: the mouse turns the barrel, the attack button fires, sneak lets go");
        scene.idle(30);
        turn(scene, util, gun, false, -35, 15, 20);
        fire(scene, gun, 24);
        turn(scene, util, gun, false, 25, 5, 20);
        fire(scene, gun, 24);
        turn(scene, util, gun, false, 0, 0, 10);
        scene.overlay().showText(80).pointAt(side).placeNearTarget()
                .text("Long bursts heat the barrel. Overheated, the gun falls silent until it cools down");
        scene.idle(90);

        scene.world().showSection(util.select().fromTo(lever.below(), lever), Direction.DOWN);
        scene.world().showSection(util.select().position(3, 2, 2), Direction.DOWN);
        scene.idle(15);
        scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, true), false);
        scene.effects().createRedstoneParticles(lever, 0xFF0000, 10);
        scene.overlay().showText(70).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Redstone fires it as well");
        fire(scene, gun, 40);
        scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, false), false);
        scene.idle(40);

        scene.overlay().showControls(side, Pointing.DOWN, 50).rightClick().whileSneaking();
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Shift + right-click with an empty hand opens the settings: another gun for the mount, its drives, and the box to take out");
        scene.idle(120);
        scene.overlay().showControls(side, Pointing.DOWN, 50).withItem(WeaponsRegistries.CARTRIDGES_12_7.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A box is refilled in a crafting grid, together with cartridges of its calibre");
        scene.idle(90);
        scene.markAsFinished();
    }

    /** Beside a big cannon; the scene lifts them together, as a contraption cannot be assembled in it. */
    static void coaxial(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("machine_gun_coaxial", "A coaxial machine gun");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(3, 1, 4), gun = util.grid().at(2, 2, 3);
        Vec3 side = util.vector().blockSurface(gun, Direction.WEST);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        ElementLink<WorldSectionElement> cannon = scene.world().showIndependentSection(util.select().fromTo(3, 2, 0, 3, 2, 5), Direction.DOWN);
        scene.world().configureCenterOfRotation(cannon, util.vector().centerOf(mount.above()));
        scene.idle(20);
        scene.overlay().showControls(side, Pointing.DOWN, 40).rightClick().withItem(WeaponsRegistries.PKT_ITEM.toStack());
        scene.idle(12);
        scene.world().showSectionAndMerge(util.select().position(gun), Direction.EAST, cannon);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click the side of a cannon with a coaxial machine gun, assembled or not: it looks along the barrel and stays with the cannon");
        scene.idle(100);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("It has no aim of its own, it goes where the cannon does. The adjusting wrench moves it, Create's wrench takes it off");
        scene.world().rotateSection(cannon, 15, 0, 0, 30);
        scene.idle(45);
        scene.world().rotateSection(cannon, -15, 0, 0, 30);
        scene.idle(55);

        scene.overlay().showControls(side, Pointing.DOWN, 40).rightClick().withItem(WeaponsRegistries.BELT_7_62.toStack());
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Load it with a box right there. Shift + right-click with an empty hand takes the box out");
        scene.idle(90);
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The gunner fires it from the sight, with the button set in the settings of the channel the cannon is linked to");
        scene.idle(30);
        fire(scene, gun, 50);
        scene.idle(40);
        scene.overlay().showText(80).pointAt(side).placeNearTarget()
                .text("A script fires it through the input coax of the cannon mount's bus port");
        scene.idle(90);
        scene.markAsFinished();
    }

    static void station(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("machine_gun_station", "The remote-controlled mount");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos station = util.grid().at(4, 2, 2), sight = util.grid().at(1, 2, 5);
        Vec3 side = util.vector().centerOf(station).add(-0.3, 0.4, 0), screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F);
        scene.world().showSection(util.select().fromTo(station.below(), station), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().fromTo(1, 1, 5, 2, 2, 5), Direction.DOWN);
        scene.idle(15);
        gun(scene, util, station, true, tag -> tag.put("magazine", stack("belt_box_12_7")));
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("This machine gun is an optics channel too: a day camera and a thermal one ride on it");
        scene.idle(100);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        scene.idle(15);
        connect(scene, side, Pointing.DOWN, () -> marks.link(LinkType.MODULE, station, 1));
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Link it to a sight with the connector, like any channel");
        scene.idle(90);
        run(scene, marks::clear);

        scene.overlay().showControls(screen, Pointing.UP, 40).rightClick();
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Look through the sight and it lays itself on the crosshair. Nobody has to put their head out");
        scene.idle(25);
        turn(scene, util, station, true, -60, 20, 45);
        fire(scene, station, 30);
        turn(scene, util, station, true, 30, 0, 60);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The fire button is set in its settings, Shift + right-click. Redstone fires it as well");
        fire(scene, station, 30);
        turn(scene, util, station, true, 0, 0, 70);
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Linked in the machine gun mode of the connector, it follows another channel as that channel's gun");
        scene.idle(110);
        scene.markAsFinished();
    }

    /** Every click from an unlinked tube to a hit. */
    static void linkTube(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("atgm_linking", "Linking an ATGM to a sight");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos sight = util.grid().at(1, 2, 4), channel = util.grid().at(2, 2, 1), tube = util.grid().at(5, 2, 3), lever = util.grid().at(5, 2, 5);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST, -6 / 16F);
        Vec3 lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0);
        Vec3 side = util.vector().blockSurface(tube, Direction.WEST);
        ItemStack connector = OpticsRegistries.OPTICS_CONNECTOR.toStack(), cable = SynaxisItems.CONTROLLER_WIRE_CABLE.get().getDefaultInstance();
        scene.world().showSection(util.select().layersFrom(1).substract(util.select().fromTo(5, 1, 5, 5, 2, 5)), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().independent(20)
                .text("A guided missile needs a loaded tube, an optics channel and a sight");
        scene.idle(90);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.OPTICS));
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        scene.overlay().showText(70).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("1. Take the connector and right-click the sight");
        scene.idle(80);
        connect(scene, lens, Pointing.UP, () -> marks.link(LinkType.MODULE, channel, 1));
        scene.overlay().showText(70).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("2. Right-click the optics channel");
        scene.idle(80);
        scene.overlay().showControls(side, Pointing.UP, 60).scroll().whileSneaking().withItem(connector);
        scene.overlay().showText(90).attachKeyFrame().independent(20)
                .text("3. Hold Shift and turn the mouse wheel until the line over the hotbar says: weapon");
        for (LinkType type = LinkType.MODULE.next(); type != LinkType.CANNON; type = type.next()) {
            LinkType now = type;
            scene.idle(9);
            run(scene, () -> marks.mode(now));
        }
        scene.idle(9);
        run(scene, () -> marks.mode(LinkType.CANNON));
        scene.idle(55);
        connect(scene, side, Pointing.UP, () -> marks.link(LinkType.CANNON, tube, 1));
        scene.overlay().showText(70).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("4. Right-click the tube. It is now a weapon of that channel");
        scene.idle(85);
        run(scene, marks::clear);

        WireMarks wires = new WireMarks();
        scene.addInstruction(s -> {
            wires.clear();
            s.addElement(wires);
        });
        scene.overlay().showControls(lens, Pointing.DOWN, 40).rightClick().withItem(cable);
        scene.idle(12);
        run(scene, () -> wires.source(channel, "x+"));
        scene.overlay().showText(110).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("5. The sight does not launch by itself yet. Right-click the channel with the Controller Wire Cable of Synaxis and turn the wheel to b0");
        scene.idle(45);
        scene.overlay().showControls(lens, Pointing.DOWN, 40).scroll().withItem(cable);
        scene.idle(15);
        run(scene, () -> wires.signal("b0"));
        scene.idle(60);
        scene.overlay().showControls(side, Pointing.UP, 40).rightClick().withItem(cable);
        scene.idle(12);
        run(scene, () -> wires.wire(tube, Direction.WEST));
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("6. Right-click the tube with it. The key for b0 is set in the channel's settings, under Weapons");
        scene.idle(100);
        run(scene, wires::clear);
        scene.world().showSection(util.select().fromTo(lever.below(), lever), Direction.DOWN);
        scene.overlay().showText(80).attachKeyFrame().pointAt(util.vector().centerOf(lever)).placeNearTarget()
                .text("Any other redstone pulse next to the tube launches it too, or a pulse into the mount it stands on");
        scene.idle(90);

        scene.overlay().showControls(screen, Pointing.UP, 50).rightClick();
        scene.overlay().showText(80).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("7. Right-click the sight, put the crosshair on the target and press the key");
        scene.idle(70);
        launcher(scene, tube, AtgmLauncherBlockEntity::unload);
        backblast(scene, util, tube);
        scene.idle(25);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.GREEN).independent(20)
                .text("Keep the crosshair on the target until it hits: the missile flies to where you look");
        scene.idle(110);
        scene.overlay().showText(90).colored(PonderPalette.RED).independent(20)
                .text("If it flies straight and does not obey, the tube is not linked or nobody looks through the channel");
        scene.idle(100);
        scene.markAsFinished();
    }

    static void tubes(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("atgm_tubes", "Launch tubes of guided missiles");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos tube = util.grid().at(2, 2, 2), lever = util.grid().at(3, 2, 2);
        Vec3 side = util.vector().blockSurface(tube, Direction.WEST), top = util.vector().topOf(tube);
        ItemStack missile = item("atgm_9m133"), another = item("atgm_tube_kornet");
        scene.world().showSection(util.select().fromTo(tube.below(), tube), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(missile);
        scene.idle(12);
        launcher(scene, tube, bundle -> bundle.load(missile.copy()));
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A tube takes only its own missiles: by hand, from a hopper or from a Mechanical Arm");
        scene.idle(100);

        for (int i = 0; i < 3; i++) {
            scene.overlay().showControls(top, Pointing.DOWN, 20).rightClick().withItem(another);
            scene.idle(10);
            launcher(scene, tube, bundle -> {
                bundle.addTube((AtgmTubeBlock) bundle.getBlockState().getBlock());
                bundle.load(missile.copy());
            });
            if (i == 0) scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                    .text("Right-click it with another tube to put both in one block. Any number and kinds of tubes go together");
            scene.idle(18);
        }
        scene.idle(45);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(AllItems.WRENCH.asStack());
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The wrench takes out the tube you look at. The adjusting wrench moves and turns each of them");
        scene.idle(100);

        scene.world().showSection(util.select().fromTo(lever.below(), lever), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Each pulse of redstone launches one missile, at most one a second");
        for (int i = 0; i < 2; i++) {
            scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, true), false);
            scene.effects().createRedstoneParticles(lever, 0xFF0000, 10);
            launcher(scene, tube, AtgmLauncherBlockEntity::unload);
            backblast(scene, util, tube);
            scene.idle(20);
            scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, false), false);
            scene.idle(25);
        }
        scene.idle(30);
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Link it to an optics channel as a weapon: the missile flies to the crosshair while someone looks through that channel");
        scene.idle(120);
        scene.overlay().showText(80).pointAt(side).placeNearTarget()
                .text("Without a channel it flies straight, unguided");
        scene.idle(90);
        BlockPos luacuit = util.grid().at(0, 1, 3);
        Vec3 script = util.vector().topOf(luacuit);
        scene.world().showSection(util.select().position(luacuit), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(110).attachKeyFrame().pointAt(script).placeNearTarget()
                .text("Scripts control it too. A Luacuit launches a missile with the input fire of the bus port, and the output ready tells when it can");
        scene.idle(20);
        scene.effects().indicateSuccess(luacuit);
        launcher(scene, tube, AtgmLauncherBlockEntity::unload);
        backblast(scene, util, tube);
        scene.idle(100);
        scene.overlay().showText(130).attachKeyFrame().pointAt(script).placeNearTarget()
                .text("A script can fly the missile as well: fcs.launched() finds it, fcs.steer() sends it to any point. Then it obeys the script and not the channel");
        scene.idle(140);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().whileSneaking();
        scene.overlay().showText(70).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Shift + right-click with an empty hand takes a missile out");
        scene.idle(80);
        scene.markAsFinished();
    }

    static void gunMissile(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("atgm_gun_launched", "A missile out of a big cannon");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        Vec3 breech = util.vector().blockSurface(util.grid().at(3, 2, 5), Direction.WEST), muzzle = util.vector().of(3.5, 2.5, -0.2);
        scene.world().showSection(util.select().position(3, 1, 3), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(3, 2, 0, 3, 2, 5), Direction.DOWN);
        scene.idle(15);
        ElementLink<WorldSectionElement> round = scene.world().showIndependentSection(util.select().position(3, 2, 6), Direction.DOWN);
        scene.idle(15);
        scene.world().moveSection(round, new Vec3(0, 0, -2), 25);
        scene.overlay().showText(90).attachKeyFrame().pointAt(breech).placeNearTarget()
                .text("This missile is loaded into a big cannon like a shell, with its propellant behind it");
        scene.idle(30);
        scene.world().hideIndependentSection(round, Direction.NORTH);
        scene.idle(70);

        scene.effects().emitParticles(muzzle, scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, -0.4)), 12, 4);
        Selection flying = util.select().position(3, 3, 1);
        ElementLink<WorldSectionElement> missile = scene.world().showIndependentSectionImmediately(flying);
        scene.world().moveSection(missile, new Vec3(0, -1, -1), 0);
        scene.world().moveSection(missile, new Vec3(0, 0, -5), 30);
        scene.overlay().showText(110).attachKeyFrame().pointAt(muzzle).placeNearTarget()
                .text("Out of the barrel it flies to the crosshair of the channel the cannon is linked to, while someone looks through it");
        scene.idle(30);
        scene.world().hideIndependentSection(missile, Direction.NORTH);
        scene.idle(90);
        scene.overlay().showText(80).pointAt(breech).placeNearTarget()
                .text("It does not fit launch tubes, and they do not fit it");
        scene.idle(90);
        scene.markAsFinished();
    }

    /** A cannon and an ATGM behind, the observer with the binoculars in front; each weapon turns as a section of its own. */
    static void battery(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("binoculars_battery", "Calling in artillery");
        scene.configureBasePlate(0, 0, 10);
        scene.scaleSceneView(0.7F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos breech = util.grid().at(3, 2, 7), tube = util.grid().at(7, 2, 7), channel = util.grid().at(5, 2, 8);
        BlockPos first = util.grid().at(5, 1, 0), second = util.grid().at(8, 1, 0);
        Vec3 pivot = util.vector().centerOf(breech), missiles = util.vector().centerOf(tube), eye = util.vector().of(0.5, 2.4, 2);
        ItemStack binoculars = OpticsRegistries.BINOCULARS.toStack();
        scene.world().showSection(util.select().position(3, 1, 7).add(util.select().position(tube.below())), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(channel.below(), channel), Direction.DOWN);
        scene.world().showSection(util.select().position(first).add(util.select().position(second)), Direction.DOWN);
        ElementLink<WorldSectionElement> cannon = scene.world().showIndependentSection(util.select().fromTo(3, 2, 3, 3, 2, 8), Direction.DOWN);
        ElementLink<WorldSectionElement> launcher = scene.world().showIndependentSection(util.select().position(tube), Direction.DOWN);
        scene.world().configureCenterOfRotation(cannon, pivot);
        scene.world().configureCenterOfRotation(launcher, missiles);
        scene.idle(20);
        scene.overlay().showControls(eye, Pointing.DOWN, 90).withItem(binoculars);
        scene.overlay().showText(100).attachKeyFrame().pointAt(eye).placeNearTarget()
                .text("With the binoculars you are the forward observer: you see the target, and the battery behind you does not have to");
        scene.idle(110);

        lase(scene, util, eye, first, binoculars);
        scene.world().rotateSection(cannon, 6, -16, 0, 35);
        scene.world().rotateSection(launcher, 0, 16, 0, 35);
        scene.overlay().showText(110).attachKeyFrame().pointAt(pivot).placeNearTarget()
                .text("The attack button gives the point. The weapons of all the ticked channels are laid on it at once, with the drop of the shell counted in");
        scene.idle(120);
        scene.overlay().showText(100).attachKeyFrame().pointAt(pivot).placeNearTarget()
                .text("The list in the corner of the screen shows how far each barrel has to go. Green means it is laid");
        scene.idle(110);
        scene.overlay().showText(100).attachKeyFrame().pointAt(pivot).placeNearTarget()
                .text("The binoculars only aim. Fire with redstone, a button of the chair or a script");
        scene.idle(25);
        shell(scene, pivot, util.vector().centerOf(first));
        scene.world().destroyBlock(first);
        scene.idle(85);

        lase(scene, util, eye, second, binoculars);
        scene.world().rotateSection(cannon, 0, -19, 0, 35);
        scene.world().rotateSection(launcher, 0, -24, 0, 35);
        scene.overlay().showText(110).attachKeyFrame().pointAt(missiles).placeNearTarget()
                .text("ATGMs fly to the point by themselves, and nobody has to look through the sight");
        scene.idle(45);
        fly(scene, missiles, util.vector().centerOf(second));
        scene.world().destroyBlock(second);
        scene.idle(70);
        scene.overlay().showControls(eye, Pointing.DOWN, 50).leftClick().withItem(binoculars);
        scene.overlay().showText(80).attachKeyFrame().pointAt(eye).placeNearTarget()
                .text("Hold the attack button to clear the target");
        scene.idle(90);
        scene.overlay().showText(80).independent(20)
                .text("Splash. Target destroyed, end of mission");
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void lase(SceneBuilder scene, SceneBuildingUtil util, Vec3 eye, BlockPos target, ItemStack binoculars) {
        scene.overlay().showControls(eye, Pointing.DOWN, 40).leftClick().withItem(binoculars);
        scene.idle(12);
        scene.overlay().showLine(PonderPalette.RED, eye, util.vector().topOf(target), 60);
        scene.overlay().showOutline(PonderPalette.RED, target, util.select().position(target), 150);
    }

    /** A shot of the cannon and its burst on the target. */
    private static void shell(SceneBuilder scene, Vec3 pivot, Vec3 target) {
        Vec3 way = target.subtract(pivot).multiply(1, 0, 1).normalize().add(0, 0.1, 0);
        scene.effects().emitParticles(pivot.add(way.scale(4.8)), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, way.scale(0.4)), 12, 4);
        scene.idle(12);
        burst(scene, target);
    }

    /** A missile's trail from its tube to the target, and the burst. */
    private static void fly(SceneBuilder scene, Vec3 from, Vec3 target) {
        Vec3 way = target.subtract(from).normalize();
        scene.effects().emitParticles(from.subtract(way.scale(1.4)), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, way.scale(-0.3)), 6, 4);
        for (int i = 4; i <= 20; i++) {
            Vec3 at = from.lerp(target, i / 20.0);
            scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.FLAME, Vec3.ZERO), 2, 1);
            scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.SMOKE, Vec3.ZERO), 4, 1);
            scene.idle(1);
        }
        burst(scene, target);
    }

    private static void burst(SceneBuilder scene, Vec3 at) {
        scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.EXPLOSION, Vec3.ZERO), 3, 2);
        scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.LARGE_SMOKE, new Vec3(0, 0.08, 0)), 8, 4);
    }

    private static ItemStack item(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ModernArsenal.id(name)));
    }

    /** One item as saved in a block entity. */
    private static CompoundTag stack(String name) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", ModernArsenal.id(name).toString());
        tag.putInt("count", 1);
        return tag;
    }

    /** Changes the data of a gun; a station keeps it apart from its own. */
    private static void gun(SceneBuilder scene, SceneBuildingUtil util, BlockPos pos, boolean station, Consumer<CompoundTag> change) {
        scene.world().modifyBlockEntityNBT(util.select().position(pos), BlockEntity.class, tag -> {
            CompoundTag own = station ? tag.getCompound("gun") : tag;
            change.accept(own);
            if (station) tag.put("gun", own);
        });
    }

    /** Lays the gun: its own drives take it there. */
    private static void turn(SceneBuilder scene, SceneBuildingUtil util, BlockPos pos, boolean station, float yaw, float pitch, int ticks) {
        gun(scene, util, pos, station, tag -> {
            tag.putFloat("targetYaw", yaw);
            tag.putFloat("targetPitch", pitch);
        });
        scene.idle(ticks);
    }

    private static void fire(SceneBuilder scene, BlockPos pos, int ticks) {
        for (int i = 0; i < ticks; i += 2) {
            scene.addInstruction(s -> shot(s.getWorld(), pos));
            scene.idle(2);
        }
    }

    private static void shot(PonderLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof GunHost host)) return;
        Gun gun = host.gun();
        MachineGunProfile p = gun.profile().orElse(null);
        if (p == null) return;
        Vec3 at = gun.local(p, gun.mountYaw(1), gun.yaw(1), gun.pitch(1), new Vec3(0, 0, -p.muzzle()));
        Vector3f way = gun.aim(gun.yaw(1), gun.pitch(1)).transform(new Vector3f(0, 0, -1));
        level.addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, way.x * 0.05, way.y * 0.05, way.z * 0.05);
        level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, way.x * 2, way.y * 2, way.z * 2);
    }

    private static void launcher(SceneBuilder scene, BlockPos pos, Consumer<AtgmLauncherBlockEntity> change) {
        scene.world().modifyBlockEntity(pos, AtgmLauncherBlockEntity.class, change);
    }

    private static void backblast(SceneBuilder scene, SceneBuildingUtil util, BlockPos tube) {
        Vec3 at = util.vector().centerOf(tube);
        scene.effects().emitParticles(at.add(0, 0, -1), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, -0.3)), 6, 4);
        scene.effects().emitParticles(at.add(0, 0, 1.4), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, 0.3)), 6, 4);
    }

    private WeaponScenes() {}
}
