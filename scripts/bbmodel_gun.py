"""Read a Blockbench model back into a machine gun model (assets/modernarsenal/gun_models/<name>.json).

The inverse of gun_bbmodel.py for models remade in Blockbench: groups base > cradle > gun, sizes in model pixels
about the trunnion, colours from the palette swatch each face's UV sits on. Cubes and meshes both become meshes.
Usage: python scripts/bbmodel_gun.py <file.bbmodel> <name>
"""
import json
import sys
from pathlib import Path

from gun_bbmodel import SWATCH, palette_texture
from gun_preview import MODELS

CORNERS = {"north": [(1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)], "south": [(0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)],
           "west": [(0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)], "east": [(1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)],
           "up": [(0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)], "down": [(0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0)]}


def element_faces(e):
    """(vertices, faces as index lists, first UV u) of a mesh or an unrotated cube, in model pixels."""
    if e.get("type") == "mesh":
        keys = list(e["vertices"])
        at = {k: i for i, k in enumerate(keys)}
        faces = [f for f in e["faces"].values() if len(f["vertices"]) >= 3]
        u = next(iter(faces[0]["uv"].values()))[0]
        return [e["vertices"][k] for k in keys], [[at[v] for v in f["vertices"]] for f in faces], u
    lo, hi = e["from"], e["to"]
    if any(e.get("rotation", [0, 0, 0])):
        raise ValueError(f"turned cube {e['name']}: make it a mesh")
    vertices, faces = [], []
    for corners in CORNERS.values():
        faces.append(list(range(len(vertices), len(vertices) + 4)))
        vertices += [[(lo, hi)[c[i]][i] for i in range(3)] for c in corners]
    return vertices, faces, next(iter(e["faces"].values()))["uv"][0]


def main():
    path, name = Path(sys.argv[1]), sys.argv[2]
    data = json.loads(path.read_text(encoding="utf-8"))
    palette = json.loads((MODELS / "palette.json").read_text(encoding="utf-8"))
    names, _, _ = palette_texture(palette["colors"])
    k = palette.get("scale", 1) * 16 / 1000
    by_uuid = {e["uuid"]: e for e in data["elements"]}
    groups = {"base": "base", "cradle": "cradle", "gun": "parts"}
    model = {"muzzle": 0, "parts": [], "cradle": [], "base": []}

    def walk(node):
        for child in node["children"]:
            if isinstance(child, dict):
                walk(child)
                continue
            vertices, faces, u = element_faces(by_uuid[child])
            model[groups[node["name"]]].append({"color": names[int(u // SWATCH)],
                                                "vertices": [[round(c / k, 1) for c in v] for v in vertices],
                                                "faces": faces})

    for root in data["outliner"]:
        walk(root)
    model["muzzle"] = round(max(-v[2] for p in model["parts"] for v in p["vertices"]), 1)
    out = MODELS / f"{name}.json"
    out.write_text(json.dumps(model, separators=(",", ":")), encoding="utf-8")
    print(f"{out.name}: muzzle {model['muzzle']} mm, " + ", ".join(
        f"{g} {len(model[g])} parts" for g in ("parts", "cradle", "base")))


if __name__ == "__main__":
    main()
