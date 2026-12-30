"""Finds faces that lie in one plane, face the same way and overlap: they flicker in game (z-fighting).

python scripts/zfight.py          checks every element model and gun model of the mod
python scripts/zfight.py --fix    also moves the gun models' details apart (item_models.py does its own on build)
"""
import json
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parent / "src/main/resources/assets/modernarsenal"
GAP = 0.1     # model pixels; closer planes still flicker at a distance
AREA = 0.05   # square pixels of overlap worth reporting

FACE_CORNERS = {  # (x, y, z) picks from (from, to): 0 = from, 1 = to; wound so the normal points out
    "north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
    "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
    "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)), "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)),
}


def turned(p, r):
    o = r["origin"]
    a = math.radians(r["angle"])
    v = [p[k] - o[k] for k in range(3)]
    i, j = {"x": (1, 2), "y": (2, 0), "z": (0, 1)}[r["axis"]]
    v[i], v[j] = v[i] * math.cos(a) - v[j] * math.sin(a), v[i] * math.sin(a) + v[j] * math.cos(a)
    return [o[k] + v[k] for k in range(3)]


def element_faces(els, names=None):
    """(corners, look, element index, face name) of every face of Minecraft-style elements."""
    out = []
    for n, e in enumerate(els):
        ends = (e["from"], e["to"])
        for d, picks in FACE_CORNERS.items():
            if names is None and "faces" in e and d not in e["faces"]:
                continue
            pts = [[ends[pick[k]][k] for k in range(3)] for pick in picks]
            if e.get("rotation"):
                pts = [turned(p, e["rotation"]) for p in pts]
            out.append((pts, e.get("round"), n, d))
    return out


def normal(pts):
    n = [0.0, 0.0, 0.0]
    for i, a in enumerate(pts):
        b = pts[(i + 1) % len(pts)]
        for k in range(3):
            u, v = (k + 1) % 3, (k + 2) % 3
            n[k] += (a[u] - b[u]) * (a[v] + b[v])
    length = math.sqrt(sum(c * c for c in n))
    return [c / length for c in n] if length > 1e-9 else None


def area(poly):
    return sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(poly, poly[1:] + poly[:1])) / 2


def overlap(a, b):
    """Area shared by two convex polygons in 2D."""
    if area(a) < 0:
        a = a[::-1]
    if area(b) < 0:
        b = b[::-1]
    for p, q in zip(b, b[1:] + b[:1]):
        side = lambda v: (q[0] - p[0]) * (v[1] - p[1]) - (q[1] - p[1]) * (v[0] - p[0])
        cut = []
        for s, t in zip(a, a[1:] + a[:1]):
            ds, dt = side(s), side(t)
            if ds >= 0:
                cut.append(s)
            if ds * dt < 0:
                k = ds / (ds - dt)
                cut.append((s[0] + (t[0] - s[0]) * k, s[1] + (t[1] - s[1]) * k))
        a = cut
        if len(a) < 3:
            return 0.0
    return area(a)


def fights(faces):
    """Pairs (first, second) of faces drawn over each other. Faces with one equal non-None look are not told apart."""
    groups, ready = {}, []
    for f in faces:
        n = normal(f[0])
        if n is None:
            continue
        d = sum(n[k] * f[0][0][k] for k in range(3))
        key = tuple(round(c, 2) for c in n)
        drop = max(range(3), key=lambda k: abs(key[k]))  # rounded: at 45 degrees both faces must drop the same axis
        flat = [(p[(drop + 1) % 3], p[(drop + 2) % 3]) for p in f[0]]
        box = (min(p[0] for p in flat), min(p[1] for p in flat), max(p[0] for p in flat), max(p[1] for p in flat))
        groups.setdefault(key, []).append((d, flat, box, f))
    for group in groups.values():
        group.sort(key=lambda g: g[0])
        for i, (d, flat, box, f) in enumerate(group):
            for e, other, b, g in group[i + 1:]:
                if e - d >= GAP:
                    break
                if f[1] is not None and f[1] == g[1]:
                    continue
                if min(box[2], b[2]) - max(box[0], b[0]) <= 0 or min(box[3], b[3]) - max(box[1], b[1]) <= 0:
                    continue
                if overlap(flat, other) > AREA:
                    ready.append((f, g) if f[2] <= g[2] else (g, f))
    return ready


PUSH = 0.2    # model pixels a detail is moved out of the plane it shares
# face -> (end of the box that carries it, axis, outward direction)
SIDE = {"north": ("from", 2, -1), "south": ("to", 2, 1), "west": ("from", 0, -1), "east": ("to", 0, 1),
        "down": ("from", 1, -1), "up": ("to", 1, 1)}


def detail(a, b):
    """Of two fighting faces, the one to move: the smaller (it lies on the other), else the later."""
    size = lambda f: sum(math.dist(f[0][0], p) * math.dist(f[0][0], q) for p, q in zip(f[0][1:-1], f[0][2:]))
    return a if size(a) < size(b) * 0.999 else b


def separate(els, rounds=30):
    """Moves faces of boxes out, in place, until none of them share a plane."""
    for _ in range(rounds):
        found = fights(element_faces(els, names=True))
        if not found:
            break
        done = set()
        for a, b in found:
            _, _, n, d = detail(a, b)
            if (n, d) not in done:
                done.add((n, d))
                end, axis, way = SIDE[d]
                els[n][end] = list(els[n][end])
                els[n][end][axis] = round(els[n][end][axis] + way * PUSH, 3)
    return els


def gun_faces(name, palette, preview):
    """A gun model's faces as the game bakes them, at its own muzzle: (corners, (colour, light), part, face)."""
    model = preview.load(name, palette)
    muzzle = model["muzzle"] * model["scale"] * 16 / 1000
    out = []
    for n, part in enumerate(model["parts"]):
        baked = preview.bake(dict(model, parts=[part]), muzzle, 8)
        for i, (pts, way, colour, _, light) in enumerate(baked):
            wound = normal(pts)
            if wound and sum(wound[k] * way[k] for k in range(3)) < 0:  # the winding says inward: turn it
                pts = pts[::-1]
            out.append((pts, (colour, light), n, i))
    return out, model


GROUPS = ("parts", "cradle", "base")


def push_part(part, n, by):
    """Moves a box's or prism's side facing {n} out by {by} millimetres."""
    r = part.get("rotate", [0, 0, 0])
    for axis in (2, 1, 0):  # undo the part's turn to find its own side
        c, s = math.cos(math.radians(-r[axis])), math.sin(math.radians(-r[axis]))
        x, y, z = n
        n = ([x, c * y - s * z, s * y + c * z] if axis == 0 else
             [c * x + s * z, y, -s * x + c * z] if axis == 1 else [c * x - s * y, s * x + c * y, z])
    side = max(range(3), key=lambda k: abs(n[k]))
    radii = [k for k in ("r", "r0", "r1") if k in part]
    along = max(range(3), key=lambda k: abs(part["to"][k] - part["from"][k]))
    if radii and (side != along or abs(n[side]) < 0.99):
        for k in radii:
            part[k] = round(part[k] + by, 2)
        return
    low = "from" if part["from"][side] <= part["to"][side] else "to"
    end = ({"from": "to", "to": "from"}[low] if n[side] > 0 else low)
    part[end] = list(part[end])
    part[end][side] = round(part[end][side] + math.copysign(by, n[side]), 2)


def push_triangle(part, index, by, way):
    """Moves one mesh face {by} millimetres towards {way} on vertices of its own."""
    face = part["faces"][index]
    pts = [part["vertices"][i] for i in face]
    n = way
    part["faces"][index] = list(range(len(part["vertices"]), len(part["vertices"]) + len(pts)))
    part["vertices"] += [[round(p[k] + n[k] * by, 2) for k in range(3)] for p in pts]


def mesh_faces_under(part, baked, gap):
    """The mesh faces a baked face came from: those in its plane that overlap it."""
    n = normal(baked)
    drop = max(range(3), key=lambda k: abs(n[k]))
    flat = lambda pts: [(p[(drop + 1) % 3], p[(drop + 2) % 3]) for p in pts]
    offset = sum(n[k] * baked[0][k] for k in range(3))
    out = []
    for i, face in enumerate(part["faces"]):
        pts = [part["vertices"][j] for j in face]
        m = normal(pts)
        if (m and abs(sum(m[k] * n[k] for k in range(3))) > 0.999 and abs(sum(n[k] * pts[0][k] for k in range(3)) - offset) < gap
                and overlap(flat(pts), flat(baked)) > 1):
            out.append(i)
    return out


def separate_gun(path, palette, preview, rounds=12):
    """Fixes a gun model file's own parts; inherited ones are fixed in the parent's file."""
    for _ in range(rounds):
        faces, model = gun_faces(path.stem, palette, preview)
        found = fights(faces)
        if not found:
            return
        data = json.loads(path.read_text(encoding="utf-8"))
        own = [p for g in GROUPS for p in data.get(g, [])]
        inherited = len(model["parts"]) - len(own)
        k = model["scale"] * 16 / 1000
        done, moved = set(), False
        for a, b in found:
            # between two meshes always the same one moves, or they chase each other
            meshes = all(x[2] >= inherited and "faces" in own[x[2] - inherited] for x in (a, b))
            f = max(a, b, key=lambda x: x[2]) if meshes else detail(a, b)
            if f[2] < inherited:
                f = b if f is a else a
            part_no, face_no = f[2] - inherited, f[3]
            if part_no < 0:
                continue
            part = own[part_no]
            if "faces" in part:
                way = normal(f[0])
                for index in mesh_faces_under(part, [[c / k for c in p] for p in f[0]], GAP / k):
                    if (part_no, index) not in done:
                        done.add((part_no, index))
                        push_triangle(part, index, PUSH / k, way)
                        moved = True
            else:
                n = normal(f[0])
                key = (part_no, tuple(round(c, 1) for c in n))
                if key not in done:
                    done.add(key)
                    push_part(part, n, PUSH / k)
                    moved = True
        if not moved:
            return
        lines = []
        for name, value in data.items():
            if name in GROUPS:
                value = "[\n" + ",\n".join("    " + json.dumps(p, separators=(",", ":")) for p in value) + "\n  ]"
            else:
                value = json.dumps(value)
            lines.append(f"  {json.dumps(name)}: {value}")
        path.write_text("{\n" + ",\n".join(lines) + "\n}\n", encoding="utf-8")


def main():
    fix = "--fix" in sys.argv
    bad = 0
    for path in sorted((ASSETS / "models").rglob("*.json")):
        els = json.loads(path.read_text(encoding="utf-8")).get("elements")
        if els:
            found = fights(element_faces(els))
            if found:
                bad += 1
                print(f"{path.relative_to(ASSETS / 'models')}: {len(found)}")
    sys.path.insert(0, str(HERE))
    import gun_preview
    palette = json.loads((ASSETS / "gun_models/palette.json").read_text(encoding="utf-8"))
    def depth(path):
        parent = json.loads(path.read_text(encoding="utf-8")).get("parent")
        return 0 if not parent else 1 + depth(path.with_name(parent + ".json"))

    guns = sorted((p for p in (ASSETS / "gun_models").glob("*.json") if p.stem != "palette"), key=lambda p: (depth(p), p.stem))
    if fix:
        for path in guns:
            separate_gun(path, palette, gun_preview)
    for path in guns:
            found = fights(gun_faces(path.stem, palette, gun_preview)[0])
            if found:
                bad += 1
                print(f"gun_models/{path.stem}: {len(found)}")
    print("models with flickering faces:", bad)


if __name__ == "__main__":
    main()
