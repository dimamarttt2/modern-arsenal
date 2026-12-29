"""Turn a weapon station from a glb scene into a machine gun model (assets/modernarsenal/gun_models/<name>.json).

The faces of the --nodes (scene node name prefixes) are taken in world space, or in the frame of the --frame node;
with --keep-box only the connected parts lying wholly inside it (a piece of a bigger scene); --drop leaves out
the faces of some materials (cartridges, cables, a gun that --parent, one of our gun models, puts back).
The faces of --gun-nodes, and every connected part that lies wholly inside a --gun-box (repeatable), pitch with the gun (`parts`);
the rest turns with the station (`base`). --gun-rest names the colour for the gun's faces of no class (else their mean
colour); --colour-box class:x0,y0,z0,x1,y1,z1[:nx,ny,nz] (repeatable, model mm, later ones win) gives every face whose centre
lies inside it, and with a direction only those facing along it, that colour (glass a texture does not show, a gun
painted with its mount). --drop-box x0,y0,z0,x1,y1,z1 (repeatable, model mm) leaves out every connected part lying
wholly inside it (smoke launchers and other dead weight); --extra file.json appends its "parts"/"base" lists of
boxes and prisms (lenses and the like the mesh lacks). Each triangle takes a colour class from its base colour texture around
its centre: glass, the paint (within --paint-tol of the main colour of the --paint materials; the model's material covers
it), brass, black, dark metal, or else the mean colour of the leftovers of its group. Parts smaller than --min-part mm across are
dropped, then edges of the whole group collapse while the surface moves less than --tol mm (a model pixel is 31 mm at
scale 2), colour borders shared by both colours so no cracks open between them. Closed shells are wound outwards and
marked `closed` (drawn on one side); the rest is drawn on both.
The origin goes to the trunnion, the barrel (--forward, the scene axis it points along) to -z, metres to millimetres;
--scale multiplies the scene first (positions and boxes stay in scene units).
Read untrusted files with python -I.
Usage: python -I scripts/glb_gun.py <file.glb> <name> --nodes a,b --trunnion x,y,z --forward +x
       [--frame node] [--gun-nodes a,b] [--gun-box x0,y0,z0,x1,y1,z1]
       [--keep-box x0,y0,z0,x1,y1,z1] [--paint material,...] [--paint-tol 25] [--drop material,...] [--parent model] [--scale 1] [--tol 6] [--min-part 30]
       [--gun-rest colour] [--colour-box class:x0,y0,z0,x1,y1,z1[:nx,ny,nz]] [--drop-box x0,y0,z0,x1,y1,z1]
       [--extra parts.json]
"""
import argparse
import heapq
import json
from pathlib import Path

import numpy as np
import trimesh

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/gun_models"
# model x (right) and z (back) as (scene axis, sign), for the scene axis the barrel points along
FORWARD = {"+z": ((0, -1), (2, -1)), "-z": ((0, 1), (2, 1)), "+x": ((2, 1), (0, -1)), "-x": ((2, -1), (0, 1))}


def colour_class(rgb, paint, paint_tol=25):
    r, g, b = rgb
    if b > r + 30 and b > g + 30:
        return "lens"
    if paint is not None and np.linalg.norm(rgb - paint) < paint_tol:
        return "paint"
    if r > g + 15 and r > b + 30 and r > 105:
        return "#7C5C45"  # brass
    if max(rgb) < 40:
        return "#18191B"  # black
    if max(rgb) < 80:
        return "dark"
    return None


def scene(glb, prefixes, frame, box=None):
    """Triangles (n, 3, 3), texel colour, node and material name of each face of the chosen nodes (with a box: only
    faces that reach into it)."""
    sc = trimesh.load(glb, force="scene")
    to_frame = np.linalg.inv(sc.graph[frame][0]) if frame else np.eye(4)
    tris, texel, nodes, materials = [], [], [], []
    for node in sc.graph.nodes_geometry:
        if not node.startswith(prefixes):
            continue
        transform, geometry = sc.graph[node]
        mesh = sc.geometry[geometry]
        t = trimesh.transform_points(mesh.vertices, to_frame @ transform)[mesh.faces]
        near = np.ones(len(t), bool) if box is None else ((t >= box[0]) & (t <= box[1])).all(2).any(1)
        if not near.any():
            continue
        tris.append(t[near])
        material = mesh.visual.material
        texture = getattr(material, "baseColorTexture", None)
        uv = getattr(mesh.visual, "uv", None)
        if texture is not None and uv is not None:
            image = np.asarray(texture.convert("RGB"), float)
            h, w = image.shape[:2]
            corners = uv[mesh.faces[near]]
            uv = np.stack([corners.mean(1)] + [(corners.sum(1) + 3 * corners[:, i]) / 6 for i in range(3)])
            texel.append(image[np.clip(((1 - uv[..., 1] % 1) * h).astype(int), 0, h - 1),
                               np.clip(((uv[..., 0] % 1) * w).astype(int), 0, w - 1)].mean(0))
        else:
            factor = getattr(material, "baseColorFactor", None)
            factor = np.array([200, 200, 200] if factor is None else factor[:3], float)
            texel.append(np.tile(factor if factor.max() > 1 else factor * 255, (int(near.sum()), 1)))
        nodes += [node] * int(near.sum())
        materials += [(material.name or "").rsplit("_", 1)[0]] * int(near.sum())
    return np.concatenate(tris), np.concatenate(texel), np.array(nodes), np.array(materials)


def connected(points):
    _, at = np.unique(np.round(points.reshape(-1, 3), 5), axis=0, return_inverse=True)
    faces = at.reshape(-1, 3)
    parent = np.arange(at.max() + 1)

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    for a, b, c in faces:
        root = find(a)
        parent[find(b)] = root
        parent[find(c)] = root
    return np.array([find(f[0]) for f in faces])


def welded(points, grid=1.0):
    """Triangles (n, 3, 3) in mm as shared corners merged on a fine grid, and which of them are kept: flat and
    repeated ones are dropped."""
    keys, at = np.unique(np.round(points.reshape(-1, 3) / grid), axis=0, return_inverse=True)
    faces = at.reshape(-1, 3)
    keep = clean(faces)
    return keys * grid, faces[keep], keep


def clean(faces):
    """The faces that are neither flat nor a repeat of an earlier one."""
    ok = np.nonzero((faces[:, 0] != faces[:, 1]) & (faces[:, 1] != faces[:, 2]) & (faces[:, 0] != faces[:, 2]))[0]
    _, first = np.unique(np.sort(faces[ok], axis=1), axis=0, return_index=True)
    return ok[np.sort(first)]


def decimated(vertices, faces, labels, tol):
    """Garland-Heckbert edge collapse of one mesh whose faces carry labels (colours): each corner keeps the planes of
    its faces, and of its open edges and of the edges between labels (so outlines and colour borders stay, shared by
    both sides), an edge collapses to whichever end or middle lies nearest to them, and only while that stays within
    tol mm and no face turns over. Returns the vertices, faces and their labels."""
    v = [np.array(p, float) for p in vertices]
    q = [np.zeros((4, 4)) for _ in v]
    normal = lambda f: np.cross(v[f[1]] - v[f[0]], v[f[2]] - v[f[0]])
    edges = {}
    for f, label in zip(faces, labels):
        n = normal(f)
        if np.linalg.norm(n) < 1e-9:
            continue
        n /= np.linalg.norm(n)
        plane = np.append(n, -n @ v[f[0]])
        for i in range(3):
            q[f[i]] += np.outer(plane, plane)
            key = tuple(sorted((f[i], f[(i + 1) % 3])))
            edges.setdefault(key, []).append((n, label))
    for (a, b), sides in edges.items():
        if len(sides) > 1 and len({label for _, label in sides}) == 1:
            continue
        d = v[b] - v[a]  # an open edge or a colour border: a plane along it, across each face, holds it in place
        if np.linalg.norm(d) < 1e-9:
            continue
        for n, _ in sides:
            m = np.cross(d / np.linalg.norm(d), n)
            plane = np.append(m, -m @ v[a])
            q[a] += np.outer(plane, plane) * 4
            q[b] += np.outer(plane, plane) * 4
    alive = [set() for _ in v]
    fs = [list(f) for f in faces]
    for i, f in enumerate(fs):
        for c in f:
            alive[c].add(i)
    gone = [False] * len(v)
    stamp = [0] * len(v)

    def best(a, b):
        qq = q[a] + q[b]
        options = [v[a], v[b], (v[a] + v[b]) / 2]
        costs = [np.append(p, 1) @ qq @ np.append(p, 1) for p in options]
        k = int(np.argmin(costs))
        return max(costs[k], 0), options[k]

    heap = []
    for a, b in edges:
        cost, _ = best(a, b)
        heapq.heappush(heap, (cost, a, b, 0, 0))
    limit = tol * tol
    while heap:
        cost, a, b, sa, sb = heapq.heappop(heap)
        if gone[a] or gone[b] or sa != stamp[a] or sb != stamp[b]:
            continue
        if cost > limit:
            break
        cost, at = best(a, b)
        shared = alive[a] & alive[b]
        moved = (alive[a] | alive[b]) - shared
        flips = False
        for i in moved:
            f = fs[i]
            old = normal(f)
            pts = [at if c in (a, b) else v[c] for c in f]
            new = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            if old @ new <= 0.2 * np.linalg.norm(old) * np.linalg.norm(new):
                flips = True
                break
        if flips:
            continue
        v[a] = at
        q[a] = q[a] + q[b]
        gone[b] = True
        for i in shared:
            for c in fs[i]:
                alive[c].discard(i)
            fs[i] = None
        for i in alive[b]:
            fs[i] = [a if c == b else c for c in fs[i]]
            alive[a].add(i)
        alive[b] = set()
        stamp[a] += 1
        for c in {c for i in alive[a] for c in fs[i]} - {a}:
            cost, _ = best(a, c)
            heapq.heappush(heap, (cost, min(a, c), max(a, c), stamp[min(a, c)], stamp[max(a, c)]))
    alive_faces = [i for i, f in enumerate(fs) if f is not None]
    out = np.array([fs[i] for i in alive_faces], int).reshape(-1, 3)
    out_labels = np.asarray(labels)[alive_faces]
    keep = clean(out)
    used, local = np.unique(out[keep], return_inverse=True)
    return np.array([v[i] for i in used]), local.reshape(-1, 3), out_labels[keep]


def closed(faces):
    """For each face, whether its connected part is a closed shell wound one way (each edge once in each
    direction); such parts are turned to face outwards (positive volume) and need drawing on one side only."""
    faces = faces.copy()
    part = connected_faces(faces)
    shut = np.zeros(len(faces), bool)
    for r in np.unique(part):
        member = np.nonzero(part == r)[0]
        directed = {}
        for f in faces[member]:
            for i in range(3):
                e = (f[i], f[(i + 1) % 3])
                directed[e] = directed.get(e, 0) + 1
        shut[member] = all(n == 1 and directed.get((b, a)) == 1 for (a, b), n in directed.items())
    return shut, part


def connected_faces(faces):
    parent = np.arange(faces.max() + 1)

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    for a, b, c in faces:
        root = find(a)
        parent[find(b)] = root
        parent[find(c)] = root
    return np.array([find(f[0]) for f in faces])


def panels(tris, texel, most=8):
    """The texel colour shared over each small flat panel (at most `most` triangles in one plane meeting edge to edge,
    of one material's colours), so the halves of a quad never take two colour classes."""
    _, faces, keep = welded(tris * 1000)
    n = np.cross(tris[keep, 1] - tris[keep, 0], tris[keep, 2] - tris[keep, 0])
    area = np.linalg.norm(n, axis=1)
    n = n / np.maximum(area, 1e-12)[:, None]
    parent = np.arange(len(faces))

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    edges = {}
    for i, f in enumerate(faces):
        for k in range(3):
            j = edges.setdefault(tuple(sorted((f[k], f[(k + 1) % 3]))), i)
            if j != i and abs(n[i] @ n[j]) > 0.999:
                parent[find(i)] = find(j)
    roots = np.array([find(i) for i in range(len(faces))])
    out = texel.copy()
    for r, count in zip(*np.unique(roots, return_counts=True)):
        if 1 < count <= most:
            member = keep[roots == r]
            w = area[roots == r][:, None]
            out[member] = (texel[member] * w).sum(0) / max(w.sum(), 1e-12)
    return out


def main():
    args = argparse.ArgumentParser()
    args.add_argument("glb")
    args.add_argument("name")
    args.add_argument("--nodes", required=True)
    args.add_argument("--frame")
    args.add_argument("--trunnion", required=True)
    args.add_argument("--forward", choices=FORWARD, required=True)
    args.add_argument("--gun-nodes", default="")
    args.add_argument("--gun-box", action="append", default=[])
    args.add_argument("--keep-box")
    args.add_argument("--paint", default="")
    args.add_argument("--paint-tol", type=float, default=25)
    args.add_argument("--drop", default="")
    args.add_argument("--parent")
    args.add_argument("--tol", type=float, default=6)
    args.add_argument("--gun-rest")
    args.add_argument("--paint-rest", action="store_true", help="unclassified faces of painted materials take the paint")
    args.add_argument("--colour-box", action="append", default=[])
    args.add_argument("--drop-box", action="append", default=[])
    args.add_argument("--extra")
    args.add_argument("--min-part", type=float, default=30)
    args.add_argument("--scale", type=float, default=1)
    a = args.parse_args()
    split = lambda s: tuple(p for p in s.split(",") if p)

    box = lambda s: np.array([float(v) for v in s.split(",")]).reshape(2, 3) if s else None
    keep = box(a.keep_box)
    tris, texel, nodes, materials = scene(a.glb, split(a.nodes), a.frame, keep)
    tris = tris * a.scale
    painted = np.isin(materials, split(a.paint))
    paint = None
    if painted.any():
        keys, counts = np.unique((texel[painted] // 8).astype(int), axis=0, return_counts=True)
        paint = keys[counts.argmax()] * 8 + 4.0
    texel = panels(tris, texel)
    colours = np.array([colour_class(c, paint if p else None, a.paint_tol) for c, p in zip(texel, painted)], dtype=object)

    centred = (tris - np.array([float(v) for v in a.trunnion.split(",")]) * a.scale) * 1000
    (xi, xs), (zi, zs) = FORWARD[a.forward]
    points = np.stack([centred[..., xi] * xs, centred[..., 1], centred[..., zi] * zs], -1)

    gun = np.array([bool(a.gun_nodes) and n.startswith(split(a.gun_nodes)) for n in nodes])
    kept = np.zeros(len(tris), bool)
    gun_boxes = [box(b) for b in a.gun_box]
    drop_boxes = [box(b) for b in a.drop_box]
    roots = connected(tris)
    for r in np.unique(roots):
        part = roots == r
        p = tris[part].reshape(-1, 3)
        inside = lambda b: b is not None and (p.min(0) >= b[0] * a.scale).all() and (p.max(0) <= b[1] * a.scale).all()
        q = points[part].reshape(-1, 3)
        dropped = any((q.min(0) >= b[0]).all() and (q.max(0) <= b[1]).all() for b in drop_boxes)
        kept[part] = np.linalg.norm(p.max(0) - p.min(0)) * 1000 >= a.min_part and (keep is None or inside(keep)) and not dropped
        gun[part] |= any(inside(b) for b in gun_boxes)
    kept &= ~np.isin(materials, split(a.drop))

    centres = points.mean(1)
    normals = np.cross(points[:, 1] - points[:, 0], points[:, 2] - points[:, 0])
    normals /= np.maximum(np.linalg.norm(normals, axis=1), 1e-12)[:, None]
    for spec in a.colour_box:
        name, at, *facing = spec.split(":")
        lo, hi = np.array([float(v) for v in at.split(",")]).reshape(2, 3)
        pick = ((centres >= lo) & (centres <= hi)).all(1)
        if facing and facing[0]:
            pick &= np.abs(normals @ np.array([float(v) for v in facing[0].split(",")])) > 0.7
        if len(facing) > 1:
            pick &= np.isin(colours, facing[1].split("|"))
        colours[pick] = name
    model = {"parent": a.parent} if a.parent else {"muzzle": round(float(-points[gun][..., 2].min()), 1)}
    for group, member in (("parts", gun & kept), ("base", ~gun & kept)):
        if a.paint_rest:
            colours[member & painted & (colours == None)] = "paint"  # noqa: E711, elementwise
        rest = member & (colours == None)  # noqa: E711, elementwise
        if group == "parts" and a.gun_rest:
            colours[rest] = a.gun_rest
        elif rest.any():
            colours[rest] = "#%02X%02X%02X" % tuple(np.round(texel[rest].mean(0)).astype(int))
        if not member.any():
            continue
        vertices, faces, keep = welded(points[member])
        vertices, faces, labels = decimated(vertices, faces, colours[member][keep], a.tol)
        shut, part = closed(faces)
        for r in np.unique(part[shut]):
            f = faces[part == r]
            v = vertices[f]
            if np.einsum("ij,ij->i", v[:, 0], np.cross(v[:, 1], v[:, 2])).sum() < 0:
                faces[part == r] = f[:, ::-1]
        for colour in sorted(set(labels)):
            for one_side in (True, False):
                pick = (labels == colour) & (shut == one_side)
                if not pick.any():
                    continue
                used, local = np.unique(faces[pick], return_inverse=True)
                entry = {"color": colour, "vertices": np.round(vertices[used], 1).tolist(),
                         "faces": local.reshape(-1, 3).tolist()}
                if one_side:
                    entry["closed"] = True
                model.setdefault(group, []).append(entry)
    if a.extra:
        for group, parts in json.loads(Path(a.extra).read_text(encoding="utf-8")).items():
            model.setdefault(group, []).extend(parts)
    (OUT / f"{a.name}.json").write_text(json.dumps(model, separators=(",", ":")) + "\n", encoding="utf-8")
    meshes = {g: [e for e in model.get(g, []) if "faces" in e] for g in ("parts", "base")}
    print(a.name, {g: {e["color"] + ("" if e.get("closed") else "~"): len(e["faces"]) for e in es} for g, es in meshes.items()},
          "faces", sum(len(e["faces"]) for es in meshes.values() for e in es), "muzzle", model.get("muzzle", a.parent))


if __name__ == "__main__":
    main()
