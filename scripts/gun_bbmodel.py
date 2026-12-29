"""Export machine gun models (assets/modernarsenal/gun_models/<name>.json) to Blockbench (.bbmodel, Generic Model).

The groups nest as in the game, about the trunnion at the origin: base (turns with the mount) > cradle (+ swivel)
> gun (+ pitch). Sizes are model pixels as drawn in game (16 = block), the barrel at the model's own muzzle. Boxes
become cubes, prisms become meshes; each face sits on its palette colour in a small palette texture. An element's
name is its colour, then its role if it has one (barrel, muzzle, post), so a model can be read back.
Usage: python scripts/gun_bbmodel.py [name ...] [--out <folder>]   (no names: every model; out: blockbench/gun_models)
"""
import base64
import io
import json
import math
import sys
import uuid
from pathlib import Path

from PIL import Image

from gun_preview import MODELS, load, norm, sub, mul, add, dot, cross

SWATCH = 4
FACES = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0),
         "down": (0, -1, 0)}


def uid():
    return str(uuid.uuid4())


def palette_texture(colors):
    names = list(colors)
    im = Image.new("RGBA", (SWATCH * len(names), SWATCH))
    for i, n in enumerate(names):
        c = int(colors[n][1:], 16)
        for x in range(SWATCH):
            for y in range(SWATCH):
                im.putpixel((i * SWATCH + x, y), (c >> 16 & 255, c >> 8 & 255, c & 255, 255))
    buf = io.BytesIO()
    im.save(buf, "PNG")
    return names, im.width, "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()


def swatch_uv(names, color):
    i = names.index(color)
    return [i * SWATCH + 1, 1, i * SWATCH + 3, 3]


def name(p):
    role = p.get("role", "none")
    return p["color_name"] + ("" if role == "none" else " " + role)


def cube(p, k, uv):
    a, b = [x * k for x in p["from"]], [x * k for x in p["to"]]
    lo, hi = [min(a[i], b[i]) for i in range(3)], [max(a[i], b[i]) for i in range(3)]
    return {"name": name(p), "type": "cube", "uuid": uid(), "box_uv": False, "rescale": False, "locked": False,
            "from": lo, "to": hi, "origin": [(lo[i] + hi[i]) / 2 for i in range(3)],
            "rotation": p.get("rotate", [0, 0, 0]), "color": 0,
            "faces": {f: {"uv": uv, "texture": 0} for f in FACES}}


def mesh(p, k, uv):
    a, b = [x * k for x in p["from"]], [x * k for x in p["to"]]
    r0 = p.get("r0", p.get("r")) * k
    r1 = p.get("r1", p.get("r0", p.get("r"))) * k
    n = p.get("sides", 8)
    axis = norm(sub(b, a))
    u = [0, 1, 0] if abs(axis[1]) < 0.9 else [1, 0, 0]
    u = norm(sub(u, mul(axis, dot(u, axis))))
    v = cross(axis, u)
    vertices, faces = {}, {}
    for i in range(n):
        ang = 2 * math.pi * (i + .5) / n
        d = add(mul(u, math.cos(ang)), mul(v, math.sin(ang)))
        vertices[f"a{i}"] = add(a, mul(d, r0))
        vertices[f"b{i}"] = add(b, mul(d, r1))
    uvs = [[uv[0], uv[1]], [uv[2], uv[1]], [uv[2], uv[3]], [uv[0], uv[3]]]

    def face(keys, outward):
        pts = [vertices[x] for x in keys]
        if dot(cross(sub(pts[1], pts[0]), sub(pts[2], pts[0])), outward) < 0:
            keys = keys[::-1]
        faces[f"f{len(faces)}"] = {"vertices": keys, "uv": {x: uvs[j % 4] for j, x in enumerate(keys)}, "texture": 0}

    for i in range(n):
        j = (i + 1) % n
        mid = 2 * math.pi * (i + 1) / n
        face([f"a{i}", f"a{j}", f"b{j}", f"b{i}"], add(mul(u, math.cos(mid)), mul(v, math.sin(mid))))
    face([f"a{i}" for i in range(n)], mul(axis, -1))
    face([f"b{i}" for i in range(n)], axis)
    return {"name": name(p), "type": "mesh", "uuid": uid(), "color": 0, "origin": [0, 0, 0],
            "rotation": [0, 0, 0], "locked": False, "vertices": vertices, "faces": faces}


def faces(p, k, uv):
    vertices = {f"v{i}": [x * k for x in v] for i, v in enumerate(p["vertices"])}
    uvs = [[uv[0], uv[1]], [uv[2], uv[1]], [uv[2], uv[3]], [uv[0], uv[3]]]
    out = {f"f{j}": {"vertices": [f"v{i}" for i in f], "uv": {f"v{i}": uvs[m % 4] for m, i in enumerate(f)}, "texture": 0}
           for j, f in enumerate(p["faces"])}
    return {"name": p["color_name"], "type": "mesh", "uuid": uid(), "color": 0, "origin": [0, 0, 0],
            "rotation": [0, 0, 0], "locked": False, "vertices": vertices, "faces": out}


def group(title, children):
    return {"name": title, "origin": [0, 0, 0], "color": 0, "uuid": uid(), "export": True, "isOpen": True,
            "locked": False, "visibility": True, "autouv": 0, "children": children}


def export(model_name, palette, out):
    model = load(model_name, palette)
    k = model["scale"] * 16 / 1000
    names, width, source = palette_texture(palette["colors"])
    elements, members = [], {"base": [], "cradle": [], "parts": []}
    for p in model["parts"]:
        uv = swatch_uv(names, p["color_name"]) if p["color_name"] in names else [0, 0, 1, 1]
        e = faces(p, k, uv) if "faces" in p else mesh(p, k, uv) if "r" in p or "r0" in p else cube(p, k, uv)
        elements.append(e)
        members[p["group"]].append(e["uuid"])
    gun = group("gun", members["parts"])
    cradle = group("cradle", members["cradle"] + [gun])
    base = group("base", members["base"] + [cradle])
    data = {"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
            "name": model_name, "model_identifier": model_name, "visible_box": [1, 1, 0],
            "resolution": {"width": width, "height": SWATCH}, "elements": elements, "outliner": [base],
            "textures": [{"name": "palette.png", "id": "0", "path": "", "folder": "", "namespace": "",
                          "width": width, "height": SWATCH, "uv_width": width, "uv_height": SWATCH,
                          "particle": False, "render_mode": "default", "render_sides": "auto", "frame_time": 1,
                          "visible": True, "internal": True, "saved": True, "uuid": uid(), "source": source}]}
    (out / f"{model_name}.bbmodel").write_text(json.dumps(data, indent=1), encoding="utf-8")


def main():
    args = sys.argv[1:]
    out = Path(__file__).resolve().parent.parent / "blockbench/gun_models"
    if "--out" in args:
        at = args.index("--out")
        out = Path(args[at + 1])
        del args[at:at + 2]
    out.mkdir(parents=True, exist_ok=True)
    palette = json.loads((MODELS / "palette.json").read_text(encoding="utf-8"))
    names = args or sorted(f.stem for f in MODELS.glob("*.json") if f.stem != "palette")
    for n in names:
        export(n, palette, out)
    print(f"{len(names)} models -> {out}")


if __name__ == "__main__":
    main()
