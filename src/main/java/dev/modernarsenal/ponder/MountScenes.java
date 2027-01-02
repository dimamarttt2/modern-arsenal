package dev.modernarsenal.ponder;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.mount.MountPart;
import dev.modernarsenal.optics.OpticsRegistries;
import dev.modernarsenal.optics.block.LinkType;
import dev.modernarsenal.optics.client.OpticsClient;
import dev.modernarsenal.optics.item.ConnectorTool;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static dev.modernarsenal.ponder.OpticsChannelScenes.connect;
import static dev.modernarsenal.ponder.OpticsChannelScenes.key;
import static dev.modernarsenal.ponder.OpticsChannelScenes.marks;
import static dev.modernarsenal.ponder.OpticsChannelScenes.run;

/** The weapon mounts, which come with Q-modeling only. In a scene a mount works as in the world: only its data is changed. */
final class MountScenes {

    static final ResourceLocation FULL = ModernArsenal.id("full_mount"), VERTICAL = ModernArsenal.id("vertical_mount");

    static void full(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("mount_full", "Putting a weapon and optics on a mount");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(2, 1, 2), weapon = mount.above(), channel = weapon.west();
        Vec3 side = util.vector().blockSurface(mount, Direction.NORTH), tube = util.vector().blockSurface(weapon, Direction.NORTH);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A mount turns and lifts a weapon and an optics channel. It needs no body of its own, unlike a bearing");
        scene.idle(100);
        scene.world().showSection(util.select().position(weapon), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().fromTo(channel.below(), channel), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(tube).placeNearTarget()
                .text("Place the weapon next to it: ATGM tubes, a machine gun or a cannon. The barrel shows where the front is");
        scene.idle(100);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        attach(scene, util, marks, mount, weapon, channel);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Attach the weapon and the channel with the connector in its mount mode");
        scene.idle(90);
        run(scene, marks::clear);

        scene.overlay().showControls(side, Pointing.RIGHT, 60).rightClick().whileSneaking();
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Shift + right-click with an empty hand opens the settings. The Assembly button puts both on the mount");
        scene.idle(60);
        data(scene, util, mount, tag -> tag.putBoolean("assembled", true));
        scene.idle(40);
        scene.overlay().showText(90).attachKeyFrame().pointAt(tube).placeNearTarget()
                .text("The Weapon and Optics pages move and turn each of them, up to 16 blocks from where it was placed");
        for (int i = 1; i <= 20; i++) {
            float down = -i / 20F;
            data(scene, util, mount, tag -> tag.putDouble("weapon_up", down));
            scene.idle(1);
        }
        for (int i = 1; i <= 20; i++) {
            float part = i / 20F;
            data(scene, util, mount, tag -> {
                tag.putDouble("optics_right", part);
                tag.putDouble("optics_up", part * OPTICS_UP);
            });
            scene.idle(1);
        }
        scene.idle(60);

        scene.overlay().showText(130).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Now the mount aims. Its speeds and limits are in the settings as well");
        aim(scene, util, mount, -50, 0, 45);
        aim(scene, util, mount, -50, 25, 30);
        aim(scene, util, mount, 40, 10, 50);
        aim(scene, util, mount, 0, 0, 40);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("It is laid by a sight linked to it with the connector, or by the inputs yaw and pitch of its Synaxis bus port");
        scene.idle(100);
        ItemStack key = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("qmodeling", "workspace_key")));
        scene.overlay().showControls(side, Pointing.RIGHT, 60).rightClick().withItem(key);
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The Workspace Key opens the model: what is in the folder Yaw turns with the mount, what is in Pitch lifts too");
        scene.idle(120);
        scene.markAsFinished();
    }

    static void vertical(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("mount_vertical", "The vertical mount");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(2, 1, 2), weapon = mount.above(), channel = weapon.west();
        Vec3 side = util.vector().blockSurface(mount, Direction.NORTH);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(weapon), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(channel.below(), channel), Direction.DOWN);
        scene.idle(15);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        attach(scene, util, marks, mount, weapon, channel);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A vertical mount is attached to and assembled like the two-axis one");
        scene.idle(90);
        run(scene, marks::clear);
        data(scene, util, mount, tag -> tag.putBoolean("assembled", true));
        scene.idle(20);
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("It only lifts the weapon, along its barrel. Something else has to turn it");
        aim(scene, util, mount, 0, 28, 45);
        aim(scene, util, mount, 0, -8, 45);
        aim(scene, util, mount, 0, 0, 30);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Put it on a turret with a bearing of its own, and link that bearing to the channel as the turret bearing, and the mount as the gun bearing");
        scene.idle(100);
        scene.markAsFinished();
    }

    /** A cannon of Create Big Cannons held by the mount itself. */
    static void cannon(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("mount_cannon", "A big cannon on a mount");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(3, 1, 4), pivot = mount.above(), lever = util.grid().at(2, 1, 3);
        Selection whole = util.select().fromTo(3, 2, 0, 3, 2, 5);
        Vec3 side = util.vector().blockSurface(mount, Direction.WEST), centre = util.vector().blockSurface(pivot, Direction.WEST);
        scene.world().showSection(util.select().position(mount), Direction.DOWN);
        scene.idle(10);
        ElementLink<WorldSectionElement> cannon = scene.world().showIndependentSection(whole, Direction.DOWN);
        scene.world().configureCenterOfRotation(cannon, util.vector().centerOf(pivot));
        scene.idle(15);
        scene.overlay().showText(80).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("A mount can hold a cannon of Create Big Cannons by itself, without a cannon mount");
        scene.idle(90);

        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.MOUNT));
        scene.overlay().showText(100).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("With the connector in its mount mode right-click the mount, then the block of the cannon it is to turn about");
        connect(scene, side, Pointing.UP, () -> marks.mount(mount));
        scene.idle(20);
        connect(scene, centre, Pointing.DOWN, () -> marks.cannon(new AABB(3, 2, 0, 4, 3, 6), pivot));
        data(scene, util, mount, tag -> {
            tag.putLong("WEAPON", pivot.subtract(mount).asLong());
            tag.putString("front", "north");
        });
        scene.idle(50);
        scene.overlay().showText(90).pointAt(centre).placeNearTarget()
                .text("The yellow frame is the centre. A click on another block of the cannon moves it, on the same one takes the cannon off");
        scene.idle(100);
        scene.overlay().showText(80).pointAt(side).placeNearTarget()
                .text("A cannon that has a cannon mount goes on too: right-click its cannon mount instead");
        scene.idle(90);
        connect(scene, side, Pointing.UP, marks::clear);

        scene.overlay().showControls(side, Pointing.UP, 50).rightClick().whileSneaking();
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The Assembly button in the settings of the mount assembles the cannon along with it");
        scene.idle(50);
        data(scene, util, mount, tag -> tag.putBoolean("assembled", true));
        scene.effects().indicateSuccess(pivot);
        scene.idle(40);
        scene.overlay().showText(110).attachKeyFrame().pointAt(centre).placeNearTarget()
                .text("The mount lays the cannon within its own limits, by a sight or by its bus port");
        lay(scene, util, mount, cannon, "targetYaw", 0, -40, 40);
        lay(scene, util, mount, cannon, "targetYaw", -40, 0, 40);
        lay(scene, util, mount, cannon, "targetPitch", 0, 20, 25);
        lay(scene, util, mount, cannon, "targetPitch", 20, 0, 25);

        scene.world().showSection(util.select().fromTo(lever, lever.south()), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Redstone into the mount fires the cannon, and so does the input fire of its bus port. A launcher on a mount sends one missile a pulse");
        scene.idle(30);
        scene.world().modifyBlock(lever, state -> state.setValue(LeverBlock.POWERED, true), false);
        scene.effects().createRedstoneParticles(lever, 0xFF0000, 10);
        scene.idle(3);
        scene.effects().emitParticles(util.vector().of(3.5, 2.5, -0.4), scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new Vec3(0, 0, -0.4)), 12, 4);
        scene.idle(67);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("To load it with a Mechanical Arm, choose the mount as the target of the arm");
        scene.idle(90);
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("An autocannon may be slowed down: the weapon page of the settings sets the most rounds a minute it fires");
        scene.idle(100);
        scene.markAsFinished();
    }

    /** Several cannons of one channel on one point: those that got there fire. */
    static void battery(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_channel_battery", "Battery fire");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.65F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos sight = util.grid().at(0, 1, 7), channel = util.grid().at(0, 2, 6);
        Vec3 screen = util.vector().blockSurface(sight, Direction.WEST), lens = util.vector().centerOf(channel).add(0, -6 / 16.0, 0);
        List<BlockPos> mounts = new ArrayList<>();
        List<ElementLink<WorldSectionElement>> cannons = new ArrayList<>();
        for (int x = 2; x <= 8; x += 3) {
            BlockPos mount = util.grid().at(x, 1, 7);
            mounts.add(mount);
            data(scene, util, mount, tag -> {
                tag.putLong("WEAPON", mount.above().subtract(mount).asLong());
                tag.putString("front", "north");
                tag.putBoolean("assembled", true);
            });
            scene.world().showSection(util.select().position(mount), Direction.DOWN);
            ElementLink<WorldSectionElement> cannon = scene.world().showIndependentSection(util.select().fromTo(x, 2, 3, x, 2, 8), Direction.DOWN);
            scene.world().configureCenterOfRotation(cannon, util.vector().centerOf(mount.above()));
            cannons.add(cannon);
            scene.idle(5);
        }
        scene.idle(10);
        scene.overlay().showText(70).attachKeyFrame().pointAt(util.vector().topOf(mounts.get(1).above())).placeNearTarget()
                .text("Three cannons of one ship, each assembled on a mount of its own");
        scene.idle(80);

        scene.world().showSection(util.select().fromTo(0, 1, 6, 0, 2, 7), Direction.DOWN);
        scene.idle(15);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        scene.overlay().showText(110).attachKeyFrame().pointAt(screen).placeNearTarget()
                .text("Link the sight, one channel, then every mount: a bearing link takes its CBC cannon too");
        connect(scene, screen, Pointing.LEFT, () -> marks.sight(sight));
        connect(scene, lens, Pointing.DOWN, () -> marks.link(LinkType.MODULE, channel, 1));
        for (BlockPos mount : mounts) {
            connect(scene, util.vector().blockSurface(mount, Direction.NORTH), Pointing.UP, () -> {
                marks.link(LinkType.GUN_BEARING, mount, 1);
                marks.link(LinkType.CANNON, mount.above(), 1);
            });
        }
        scene.idle(20);
        run(scene, marks::clear);
        scene.overlay().showControls(lens, Pointing.DOWN, 60).rightClick().whileSneaking();
        scene.overlay().showText(80).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("In the settings of the channel switch on Battery and choose the Battery fire button");
        scene.idle(90);

        scene.world().showSection(util.select().fromTo(5, 1, 0, 5, 2, 0), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(110).attachKeyFrame().pointAt(util.vector().topOf(5, 2, 0)).placeNearTarget()
                .text("You lay one cannon, chosen with %1$s. The others turn to the same point by themselves, each for its own shell", key(OpticsClient.WEAPON));
        float[] rest = {0, 0, 0}, ahead = {23, 0, -23}, aside = {-8, -30, -35};
        lay(scene, util, mounts, cannons, rest, ahead, 45);
        scene.idle(65);
        for (BlockPos mount : mounts) scene.overlay().showOutline(PonderPalette.GREEN, mount, util.select().position(mount), 100);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.GREEN)
                .pointAt(util.vector().blockSurface(mounts.get(0), Direction.NORTH)).placeNearTarget()
                .text("A green mark in the weapon list: the gun is laid and will fire. The battery button fires all of these");
        scene.idle(60);
        for (int i = 0; i < 3; i++) shot(scene, mounts.get(i), ahead[i]);
        scene.idle(50);

        scene.world().hideSection(util.select().fromTo(5, 1, 0, 5, 2, 0), Direction.UP);
        scene.world().showSection(util.select().fromTo(1, 1, 0, 1, 2, 0), Direction.DOWN);
        scene.idle(15);
        scene.addKeyframe();
        lay(scene, util, mounts, cannons, ahead, aside, 50);
        scene.overlay().showOutline(PonderPalette.WHITE, mounts.get(2), util.select().position(mounts.get(2)), 160);
        scene.overlay().showText(80).pointAt(util.vector().blockSurface(mounts.get(2), Direction.NORTH)).placeNearTarget()
                .text("This one has reached its turning limit. Its mark is grey, and it stays silent");
        scene.idle(90);
        for (int i = 0; i < 2; i++) scene.overlay().showOutline(PonderPalette.GREEN, mounts.get(i), util.select().position(mounts.get(i)), 70);
        scene.overlay().showText(60).colored(PonderPalette.GREEN).pointAt(util.vector().blockSurface(mounts.get(1), Direction.NORTH)).placeNearTarget()
                .text("The rest fire without it");
        scene.idle(20);
        for (int i = 0; i < 2; i++) shot(scene, mounts.get(i), aside[i]);
        scene.idle(50);
        scene.overlay().showText(80).attachKeyFrame().pointAt(lens).placeNearTarget()
                .text("Battery pause in the settings makes them fire in turn instead of all at once");
        scene.idle(20);
        for (int i = 0; i < 2; i++) {
            shot(scene, mounts.get(i), aside[i]);
            scene.idle(20);
        }
        scene.idle(30);
        scene.markAsFinished();
    }

    /** Smoke before the muzzle of a cannon laid to this yaw. */
    private static void shot(SceneBuilder scene, BlockPos mount, float yaw) {
        Vec3 dir = Vec3.directionFromRotation(0, 180 + yaw);
        scene.effects().emitParticles(mount.above().getCenter().add(dir.scale(4.9)),
                scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, dir.scale(0.4)), 12, 4);
    }

    /** Turns several mounts with their cannons at once. */
    private static void lay(SceneBuilder scene, SceneBuildingUtil util, List<BlockPos> mounts, List<ElementLink<WorldSectionElement>> cannons,
                            float[] from, float[] to, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            float part = (float) i / ticks;
            for (int n = 0; n < mounts.size(); n++) {
                float now = from[n] + (to[n] - from[n]) * part;
                data(scene, util, mounts.get(n), tag -> tag.putFloat("targetYaw", now));
            }
            scene.idle(1);
            if (i != 1) continue;
            for (int n = 0; n < mounts.size(); n++) scene.world().rotateSection(cannons.get(n), 0, from[n] - to[n], 0, ticks);
        }
        scene.idle(8);
    }

    /** Turns the mount and the cannon on it together; a mount a little behind its target is taken into account. */
    private static void lay(SceneBuilder scene, SceneBuildingUtil util, BlockPos mount, ElementLink<WorldSectionElement> cannon,
                            String axis, float from, float to, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            float now = from + (to - from) * i / ticks;
            data(scene, util, mount, tag -> tag.putFloat(axis, now));
            scene.idle(1);
            if (i != 1) continue;
            boolean yaw = axis.equals("targetYaw");
            scene.world().rotateSection(cannon, yaw ? 0 : to - from, yaw ? from - to : 0, 0, ticks);
        }
        scene.idle(8);
    }

    static void connector(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("optics_connector_mount", "A mount and the connector");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos mount = util.grid().at(4, 1, 2), weapon = mount.above(), channel = weapon.west(), sight = util.grid().at(1, 2, 5);
        Vec3 side = util.vector().blockSurface(mount, Direction.NORTH), tube = util.vector().topOf(weapon);
        Vec3 lens = util.vector().centerOf(channel), screen = util.vector().blockSurface(sight, Direction.WEST);
        Vec3 air = util.vector().of(0.5, 2.5, 0.5);
        ItemStack connector = OpticsRegistries.OPTICS_CONNECTOR.toStack();
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
        LinkMarks marks = marks(scene, Vec3.ZERO);
        run(scene, () -> marks.tool(ConnectorTool.ATGM));
        scene.idle(10);
        ToolScenes.change(scene, air, () -> marks.tool(ConnectorTool.MOUNT));
        scene.overlay().showText(80).attachKeyFrame().independent(20)
                .text("Shift + right-click in the air until the mode is attaching to a mount");
        scene.idle(90);
        connect(scene, side, Pointing.RIGHT, () -> marks.mount(mount));
        scene.overlay().showText(60).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click the mount to select it");
        scene.idle(70);
        connect(scene, tube, Pointing.DOWN, () -> marks.carried(MountPart.Slot.WEAPON, weapon));
        data(scene, util, mount, tag -> tag.putLong("WEAPON", weapon.subtract(mount).asLong()));
        scene.overlay().showText(80).pointAt(tube).placeNearTarget()
                .text("Then the weapon: joined ATGMs count as one, and of a bare cannon the block it is to turn about");
        scene.idle(90);
        connect(scene, lens, Pointing.UP, () -> marks.carried(MountPart.Slot.OPTICS, channel));
        data(scene, util, mount, tag -> tag.putLong("OPTICS", channel.subtract(mount).asLong()));
        scene.overlay().showText(80).pointAt(lens).placeNearTarget()
                .text("And the optics channel. One more click on either takes it off the mount");
        scene.idle(90);
        connect(scene, side, Pointing.RIGHT, marks::deselect);
        scene.overlay().showText(80).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("Right-click the mount again to finish, then press Assembly in its settings");
        scene.idle(50);
        data(scene, util, mount, tag -> tag.putBoolean("assembled", true));
        scene.idle(45);

        ToolScenes.change(scene, air, () -> marks.tool(ConnectorTool.OPTICS));
        scene.overlay().showText(90).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("In the optics mode select the sight, then right-click the mount");
        connect(scene, screen, Pointing.UP, () -> marks.sight(sight));
        scene.idle(40);
        connect(scene, side, Pointing.RIGHT, () -> marks.link(LinkType.MODULE, channel, 1));
        scene.overlay().showText(180).colored(PonderPalette.GREEN).pointAt(side).placeNearTarget()
                .text("That links the channel. A bearing link and a click add both bearings, and a CBC cannon with them. Other weapons: the cannon link and one more click");
        scene.idle(60);
        connect(scene, side, Pointing.RIGHT, () -> marks.link(LinkType.GUN_BEARING, mount, 1));
        scene.idle(40);
        connect(scene, side, Pointing.RIGHT, () -> marks.link(LinkType.CANNON, weapon, 1));
        scene.idle(60);
        run(scene, marks::clear);
        scene.overlay().showText(100).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("The mount follows the gunner's gaze");
        aim(scene, util, mount, -45, 15, 45);
        aim(scene, util, mount, 35, 5, 45);
        aim(scene, util, mount, 0, 0, 30);
        scene.overlay().showControls(side, Pointing.RIGHT, 60).rightClick().withItem(connector);
        scene.overlay().showText(110).attachKeyFrame().pointAt(side).placeNearTarget()
                .text("A channel standing elsewhere can lay the mount too: with it active and a bearing link, right-click the mount");
        scene.idle(120);
        scene.markAsFinished();
    }

    /** How far the channel comes down to sit over the weapon. */
    private static final float OPTICS_UP = -0.25F;

    /** The clicks of the connector that attach the weapon and the channel, and the mount to finish. */
    private static void attach(SceneBuilder scene, SceneBuildingUtil util, LinkMarks marks, BlockPos mount, BlockPos weapon, BlockPos channel) {
        run(scene, () -> marks.tool(ConnectorTool.MOUNT));
        connect(scene, util.vector().blockSurface(mount, Direction.NORTH), Pointing.RIGHT, () -> marks.mount(mount));
        connect(scene, util.vector().topOf(weapon), Pointing.DOWN, () -> marks.carried(MountPart.Slot.WEAPON, weapon));
        connect(scene, util.vector().centerOf(channel), Pointing.UP, () -> marks.carried(MountPart.Slot.OPTICS, channel));
        data(scene, util, mount, tag -> {
            tag.putLong("WEAPON", weapon.subtract(mount).asLong());
            tag.putLong("OPTICS", channel.subtract(mount).asLong());
        });
    }

    /** Sends the mount to these angles; it gets there at its own speeds. */
    private static void aim(SceneBuilder scene, SceneBuildingUtil util, BlockPos mount, float yaw, float pitch, int ticks) {
        data(scene, util, mount, tag -> {
            tag.putFloat("targetYaw", yaw);
            tag.putFloat("targetPitch", pitch);
        });
        scene.idle(ticks);
    }

    private static void data(SceneBuilder scene, SceneBuildingUtil util, BlockPos mount, Consumer<CompoundTag> change) {
        scene.world().modifyBlockEntityNBT(util.select().position(mount), BlockEntity.class, tag -> {
            CompoundTag own = tag.getCompound("Mount");
            change.accept(own);
            tag.put("Mount", own);
        });
    }

    private MountScenes() {}
}
