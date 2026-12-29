package dev.modernarsenal.offset.client;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import dev.engine_room.flywheel.lib.model.SimpleQuadMesh;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import dev.engine_room.flywheel.lib.vertex.NoOverlayVertexView;

import java.util.List;

/** Vertices on the block atlas, four a face, as one Flywheel model. */
public final class CoverMesh {

    public static Model model(List<Cover.Vertex> vertices, Material material) {
        NoOverlayVertexView view = new NoOverlayVertexView();
        MemoryBlock data = MemoryBlock.mallocTracked(vertices.size() * view.stride());
        view.ptr(data.ptr());
        view.nativeMemoryOwner(data);
        view.vertexCount(vertices.size());
        for (int i = 0; i < vertices.size(); i++) {
            Cover.Vertex v = vertices.get(i);
            view.x(i, v.x());
            view.y(i, v.y());
            view.z(i, v.z());
            view.r(i, (v.color() >> 16 & 255) / 255F);
            view.g(i, (v.color() >> 8 & 255) / 255F);
            view.b(i, (v.color() & 255) / 255F);
            view.a(i, 1);
            view.u(i, v.u());
            view.v(i, v.v());
            view.light(i, 0);
            view.normalX(i, v.normal().x);
            view.normalY(i, v.normal().y);
            view.normalZ(i, v.normal().z);
        }
        return new SingleMeshModel(new SimpleQuadMesh(view, "modernarsenal:cover"), material);
    }

    private CoverMesh() {}
}
