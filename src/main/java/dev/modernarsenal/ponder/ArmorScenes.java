package dev.modernarsenal.ponder;

import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.armor.ArmorRegistries;
import dev.modernarsenal.armor.era.EraNodeBlockEntity;
import dev.modernarsenal.armor.era.EraPart;
import dev.modernarsenal.armor.era.EraPreset;
import dev.modernarsenal.core.era.EraSpec;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Reactive armour on a wall whose front, at z 4, looks north; the node stands on top of it. */
final class ArmorScenes {

    private static final BlockPos NODE = new BlockPos(3, 4, 4);
    /** The middle of the wall's front, from the node's corner. */
    private static final float X = 0.5F, Y = -1.5F;
    private static final float TILE_X = 1, TILE_Y = 0.5F, DEPTH = 0.2F;
    private static final List<String> CLASSES = List.of("plates", "heavy", "dual", "cutter", "volley");

    static void placing(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("era_placing", "Placing reactive armour");
        wall(scene, util);
        Vec3 node = util.vector().centerOf(NODE), front = util.vector().of(2.5, 2.5, 3.9);
        scene.overlay().showOutline(PonderPalette.WHITE, NODE, util.select().position(NODE), 200);
        scene.overlay().showText(100).attachKeyFrame().pointAt(node).placeNearTarget()
                .text("An ERA node holds the reactive armour within 8 blocks of it. Placed, it is invisible: only its outline shows when you aim at it");
        scene.idle(110);
        scene.overlay().showControls(node, Pointing.DOWN, 40).rightClick();
        scene.overlay().showText(80).attachKeyFrame().pointAt(node).placeNearTarget()
                .text("Right-click it to open the editor. Put it on the centre line of the hull: the editor mirrors across it");
        scene.idle(90);

        edit(scene, node(CLASSES.get(1), 0, 0, TILE_X, TILE_Y));
        scene.overlay().showText(80).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("Pick an element in the list on the left and click where it is to stand");
        scene.idle(90);
        scene.overlay().showText(110).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("Pull its sides to stretch it. It divides into tiles as it grows, takes more elements and gets stronger");
        for (int i = 1; i <= 40; i++) {
            float x = TILE_X + 3 * Math.min(1, i / 20F), y = TILE_Y + 1.5F * Math.max(0, i / 20F - 1);
            edit(scene, parts -> parts.getFirst().size.set(x, y, DEPTH));
            scene.idle(1);
        }
        scene.idle(80);

        edit(scene, parts -> parts.getFirst().material = Blocks.GREEN_TERRACOTTA.defaultBlockState());
        scene.overlay().showControls(front, Pointing.DOWN, 40).rightClick().withItem(new ItemStack(Blocks.GREEN_TERRACOTTA));
        scene.overlay().showText(90).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("Right-click it with a full block to give it that look. The block is not spent, and the wrench takes the look off");
        scene.idle(100);

        edit(scene, parts -> {
            parts.clear();
            for (int i = 0; i < CLASSES.size(); i++) node(CLASSES.get(i), (2 - i) * 0.95F, 0, 0.85F, 1).accept(parts);
        });
        scene.overlay().showText(120).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("There are five kinds. Flyer plates and a heavy cover stop shaped charges, a double action weakens rods too, cutting charges break them");
        scene.idle(130);
        scene.markAsFinished();
    }

    static void hits(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("era_hits", "How reactive armour works");
        wall(scene, util);
        Vec3 front = util.vector().of(2.5, 2.5, 3.7), hit = util.vector().of(3.9, 2.6, 3.7);
        ItemStack element = ArmorRegistries.ERA_CELL_HEAVY.toStack();
        edit(scene, node("heavy", 0, 0, 4 * TILE_X, 4 * TILE_Y));
        scene.idle(20);

        scene.overlay().showBigLine(PonderPalette.RED, util.vector().of(4.8, 3.6, -1), hit, 20);
        scene.idle(12);
        spend(scene, hit);
        scene.overlay().showText(90).attachKeyFrame().pointAt(hit).placeNearTarget()
                .text("The tile a round hits goes off and takes away part of its penetration. The others stay");
        scene.idle(100);
        scene.overlay().showText(90).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("Against shaped charges it does little head-on and a lot at a slant, so put it on sloped armour");
        scene.idle(100);
        scene.overlay().showText(80).pointAt(hit).placeNearTarget()
                .text("A second round into the same place meets bare armour");
        scene.idle(90);

        scene.overlay().showControls(front, Pointing.DOWN, 40).rightClick().withItem(element);
        scene.idle(12);
        edit(scene, parts -> parts.getFirst().spent = 0);
        scene.overlay().showText(100).attachKeyFrame().colored(PonderPalette.GREEN).pointAt(front).placeNearTarget()
                .text("Right-click it with its element to refill all that is joined. Shift + right-click refills one tile");
        scene.idle(110);
        scene.overlay().showControls(front, Pointing.DOWN, 50).rightClick().whileSneaking();
        scene.idle(12);
        edit(scene, parts -> {
            parts.getFirst().spent = -1L;
            parts.getFirst().emptied = true;
        });
        scene.overlay().showText(110).attachKeyFrame().pointAt(front).placeNearTarget()
                .text("Shift + right-click with an empty hand takes the elements out of a tile, with Ctrl out of all that is joined. The bases stay for a refill");
        scene.idle(120);
        scene.markAsFinished();
    }

    private static void wall(SceneBuilder scene, SceneBuildingUtil util) {
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.9F);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(15);
    }

    /** Adds a module of one kind, moved from the middle of the wall. */
    private static Consumer<List<EraPart>> node(String kind, float x, float y, float width, float height) {
        return parts -> {
            EraPart part = new EraPart(UUID.randomUUID(), EraPart.Kind.ELEMENT, ModernArsenal.id(kind),
                    new Vector3f(X + x, Y + y, -DEPTH / 2), new Quaternionf().rotateY((float) Math.PI),
                    new Vector3f(width, height, DEPTH), 0, 0);
            part.tile.set(TILE_X, TILE_Y, DEPTH);
            parts.add(part);
        };
    }

    private static void edit(SceneBuilder scene, Consumer<List<EraPart>> change) {
        scene.world().modifyBlockEntity(NODE, EraNodeBlockEntity.class, node -> {
            change.accept(node.editable());
            node.commit();
        });
    }

    /** Sets off the tile at a point of the wall. */
    private static void spend(SceneBuilder scene, Vec3 at) {
        scene.world().modifyBlockEntity(NODE, EraNodeBlockEntity.class, node -> {
            EraPart part = node.parts().getFirst();
            EraSpec spec = EraPreset.spec(node.getLevel().registryAccess(), part);
            if (spec == null) return;
            Vector3f local = part.rotation.conjugate(new Quaternionf())
                    .transform(at.subtract(Vec3.atLowerCornerOf(NODE)).toVector3f().sub(part.centre));
            int column = (int) ((local.x / part.size.x + 0.5F) * spec.columns()), row = (int) ((local.y / part.size.y + 0.5F) * spec.rows());
            node.spendCell(part, spec, row * spec.columns() + column, part.layers);
        });
        scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.EXPLOSION, Vec3.ZERO), 1, 1);
        scene.effects().emitParticles(at, scene.effects().simpleParticleEmitter(ParticleTypes.LARGE_SMOKE, new Vec3(0, 0.03, -0.1)), 8, 3);
    }

    private ArmorScenes() {}
}
