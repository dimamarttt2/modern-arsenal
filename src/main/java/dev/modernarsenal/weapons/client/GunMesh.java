package dev.modernarsenal.weapons.client;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.Materials;
import dev.modernarsenal.ModernArsenal;
import dev.modernarsenal.offset.client.Cover;
import dev.modernarsenal.offset.client.CoverMesh;
import dev.modernarsenal.offset.client.GridCut;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A gun model's faces as vertices, painted ones in the material the mount is covered with: drawn by the block entity
 * renderer, or kept as a Flywheel model so the GPU holds them and a frame only moves them.
 */
final class GunMesh {

    private static final ResourceLocation FLAT = ModernArsenal.id("block/mg_flat");
    private static final Map<List<GunModel.Quad>, Map<Object, Model>> MODELS = new IdentityHashMap<>();
    private static final Map<List<GunModel.Quad>, Map<Object, List<Cover.Vertex>>> VERTICES = new IdentityHashMap<>();

    static TextureAtlasSprite flat() {
        return sprite(FLAT);
    }

    private static TextureAtlasSprite sprite(ResourceLocation id) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id);
    }

    /** What a textured face is multiplied by before its own light: below white, so the lit rims of a bevel show. */
    private static final int TEXTURED = 0xDEDEDE;

    /** The faces' vertices, colours without the light of the side they face; worked out once for each cover. */
    static synchronized List<Cover.Vertex> vertices(List<GunModel.Quad> quads, @Nullable Cover cover) {
        return VERTICES.computeIfAbsent(quads, k -> new HashMap<>())
                .computeIfAbsent(cover == null ? "" : cover.key(), k -> lay(quads, cover));
    }

    private static List<Cover.Vertex> lay(List<GunModel.Quad> quads, @Nullable Cover cover) {
        List<Cover.Vertex> out = new ArrayList<>();
        TextureAtlasSprite flat = flat();
        float u = (flat.getU0() + flat.getU1()) / 2;
        float v = (flat.getV0() + flat.getV1()) / 2;
        for (GunModel.Quad q : quads) {
            Vector3f[] corners = q.blocks();
            if (cover != null && q.extent() != null && GunModels.covered(q.color())) {
                cover.face(corners, q.normal(), q.extent(), q.light(), out);
                continue;
            }
            ResourceLocation id = q.extent() == null ? null : GunModels.texture(q.color());
            if (id == null) {
                int color = Cover.lit(q.color(), q.light());
                for (Vector3f c : corners) out.add(new Cover.Vertex(c.x, c.y, c.z, color, u, v, q.normal()));
                continue;
            }
            // the gun's own textures lie on one grid, so they run on from part to part
            TextureAtlasSprite texture = sprite(id);
            int color = Cover.lit(TEXTURED, q.light());
            for (GridCut.Piece piece : GridCut.cut(Cover.corners(corners, Cover.side(q.normal())), GridCut.grid(q.extent()[0], q.extent()[1]),
                    GridCut.grid(q.extent()[2], q.extent()[3]), GridCut.PLAIN)) {
                float[] c = piece.corners();
                GridCut.quads(c, i -> out.add(new Cover.Vertex(c[i], c[i + 1], c[i + 2], color, texture.getU(c[i + 3]), texture.getV(c[i + 4]), q.normal())));
            }
        }
        return List.copyOf(out);
    }

    /** The faces as one Flywheel model, shared by every gun showing them in that cover. */
    static synchronized Model model(List<GunModel.Quad> quads, @Nullable Cover cover) {
        return MODELS.computeIfAbsent(quads, k -> new HashMap<>())
                .computeIfAbsent(cover == null ? "" : cover.key(), k -> build(vertices(quads, cover), cover != null));
    }

    static synchronized void clear() {
        MODELS.clear();
        VERTICES.clear();
    }

    private static Model build(List<Cover.Vertex> vertices, boolean covered) {
        // the upper layers of a cover's model have holes
        return CoverMesh.model(vertices, covered ? Materials.CUTOUT_BLOCK : Materials.SOLID_BLOCK);
    }

    private GunMesh() {}
}
