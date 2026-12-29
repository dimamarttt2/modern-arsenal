# The ERA node's face and the paint of placed modules (the items are 3D, scripts/item_models.py).
# `python scripts/era_textures.py`
from pathlib import Path

from PIL import Image

TEX = Path(__file__).parents[1] / "src/main/resources/assets/modernarsenal/textures"

STEEL, STEEL_DK, HE, DARK, BOLT = (138, 146, 152), (82, 88, 94), (220, 138, 50), (40, 42, 40), (196, 202, 190)


def grain(u, v):
    """Block-like paint grain, the same every run."""
    return (1.06, 1.0, 0.95, 1.0, 1.02, 0.97)[(int(u) * 7 + int(v) * 13 + int(u) * int(v)) % 6]


def grey(value):
    return (value, value, value, 255)


def surfaces():
    """Greys the renderer tints: paint of a module's case, bare steel of stands and bolts, a spent cell's scorch."""
    paint, steel, burnt = (Image.new("RGBA", (16, 16)) for _ in range(3))
    for y in range(16):
        for x in range(16):
            # brushed paint with a chip here and there
            chip = (x, y) in ((2, 3), (3, 3), (11, 6), (6, 12), (13, 13), (14, 13))
            paint.putpixel((x, y), grey(255 if chip else (238, 226, 214, 232)[(x * 7 + y * 13 + x * y) % 4]))
            steel.putpixel((x, y), grey((244, 228, 214, 232)[y % 4] - (10 if (x + y // 4 * 5) % 7 == 0 else 0)))
            burnt.putpixel((x, y), grey((236, 190, 150, 210, 120)[(x * x + y * 3 + x * y * 5) % 5]))
    for name, im in (("era_paint", paint), ("era_steel", steel), ("era_burnt", burnt)):
        im.save(TEX / f"misc/{name}.png")


def node():
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            d = min(x, y, 15 - x, 15 - y)
            base = STEEL_DK if d > 1 else (58, 62, 66) if d == 0 else (104, 112, 118)
            k = grain(x, y)
            if 4 <= x <= 11 and 4 <= y <= 11:
                base = (48, 52, 56) if min(x - 4, y - 4, 11 - x, 11 - y) == 0 else STEEL
            if (x in (2, 13) and y in (2, 13)):
                base, k = BOLT, 1
            if (x in (3, 14) and y in (3, 14)) or (x in (2, 3, 13, 14) and y in (3, 14)):
                base, k = DARK, 1
            if 6 <= x <= 9 and 6 <= y <= 9:
                base = HE if 7 <= x <= 8 and 7 <= y <= 8 else DARK
            im.putpixel((x, y), tuple(min(255, round(c * k)) for c in base) + (255,))
    im.save(TEX / "block/era_node.png")


surfaces()
node()
