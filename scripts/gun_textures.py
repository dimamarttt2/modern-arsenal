"""Builds the 16x16 textures of the gun models, one per palette colour (assets/.../textures/block/gun/), by what the
colour is made of. A texel is a model pixel; the tile repeats along a face, so every pattern wraps.

python scripts/gun_textures.py
"""
import json
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal"
KINDS = {"blued": "blued", "cover": "stamped", "barrel": "barrel", "steel": "steel", "gunmetal": "steel",
         "dark": "polymer", "black": "polymer", "olive": "paint", "paint": "paint", "wood": "wood", "lens": "glass",
         "brass": "brass"}


CONTRAST = {"paint": 1.3, "wood": 1.2, "glass": 1.0, "brass": 1.0}


def blotch(x, y, spots):
    """Whether the texel lies in one of the worn spots (x, y, width, height), wrapping round the tile."""
    return any((x - a) % 16 < w and (y - b) % 16 < h for a, b, w, h in spots)


def shade(kind, x, y):
    """How much lighter or darker the texel is than its colour."""
    if kind == "blued":  # machined receiver: milling bands, a few rubbed spots, a pin now and then
        d = (10, 0, -4, 3, -10, 2, 6, -3)[y % 8]
        if blotch(x, y, ((2, 1, 4, 1), (11, 9, 3, 1), (6, 13, 2, 1))):
            d += 26
        if (x, y) in ((13, 3), (5, 11)):
            d = 40
        elif (x, y) in ((14, 4), (6, 12)):
            d = -28
    elif kind == "stamped":  # pressed sheet: two raised ribs, lit above and shadowed below
        d = {2: 22, 3: 6, 4: -18, 10: 22, 11: 6, 12: -18}.get(y, 0)
        d += -6 if x % 8 == 0 else 0
    elif kind == "barrel":  # turned steel: rings along the barrel, a bright line where the light runs
        d = {3: 24, 4: 12, 9: -8, 10: -14}.get(y, 0) + (-9 if x % 4 == 0 else 0)
    elif kind == "steel":  # bare metal, brushed in short strokes
        d = ((14, -8, 4, -12, 8, -2)[(y * 5 + (x + y * 3) // 5) % 6])
        if blotch(x, y, ((9, 2, 3, 1), (1, 8, 4, 1))):
            d = 30
    elif kind == "polymer":  # grip and furniture: a stippled lattice
        d = (16, -2, 0, -9)[(x + 2 * (y % 2)) % 4]
    elif kind == "paint":  # sprayed armour paint: soft mottling, chips down to primer and their shadow
        d = (5, 0, -5, 0)[(x // 3 + y // 3 * 3 + (x * y) // 31) % 4] + (3 if (x + y) % 2 else -2)
        if blotch(x, y, ((3, 4, 2, 1), (4, 5, 1, 1), (12, 11, 2, 1), (10, 1, 1, 1))):
            d = 40
        elif blotch(x, y, ((3, 5, 1, 1), (5, 6, 1, 1), (12, 12, 2, 1))):
            d = -30
    elif kind == "wood":  # plank grain with a knot
        row = (y + (1 if 5 <= x < 11 else 0)) % 16
        d = (14, 0, 6, -18, 4, -4, 10, -12, 0, 8, -22, 2, 12, -6, 0, -10)[row]
        if (x - 11) ** 2 + (y - 9) ** 2 * 3 <= 6:
            d = -38 if (x, y) == (11, 9) else -20
    elif kind == "brass":  # cartridges side by side: round, with their dark gaps
        d = (-34, 6, 40, 12)[x % 4] + (-20 if y % 8 == 0 else 0)
    else:  # glass: a slanting glint and a darker rim
        d = 46 if (x + y) % 16 in (3, 4) else 22 if (x + y) % 16 == 7 else -10 if x in (0, 15) or y in (0, 15) else 0
    return d


def tile(rgb, kind):
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            # strong enough to read on dark metal
            d = round(shade(kind, x, y) * CONTRAST.get(kind, 1.6))
            im.putpixel((x, y), tuple(max(0, min(255, round((c + d) * 255 / 222))) for c in rgb)  # GunMesh dims textures by 222/255
                        + (255,))
    return im


def main():
    colors = json.loads((ASSETS / "gun_models/palette.json").read_text(encoding="utf-8"))["colors"]
    out = ASSETS / "textures/block/gun"
    out.mkdir(parents=True, exist_ok=True)
    for name, kind in KINDS.items():
        tile(tuple(bytes.fromhex(colors[name][1:])), kind).save(out / f"{name}.png")


if __name__ == "__main__":
    main()
