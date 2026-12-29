"""Make <texture>_overlay.png for the optics channels: what stays on top of a material block covering one.

Only the lens stays (the front face's 4x4 at the sheet's corner), so no paint, stripe or plug shows through the
material. Run again after changing one of the textures.
Usage: python scripts/paint_overlays.py
"""
from pathlib import Path

from PIL import Image

TEXTURES = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/textures/block"
CHANNELS = ["optics_module", "thermal_module", "dual_module", "commander_optics", "commander_thermal",
            "commander_dual", "laser_receiver"]
LENS = (0, 0, 4, 4)


def main():
    for name in CHANNELS:
        im = Image.open(TEXTURES / f"{name}.png").convert("RGBA")
        out = Image.new("RGBA", im.size)
        out.paste(im.crop(LENS), LENS)
        out.save(TEXTURES / f"{name}_overlay.png")


if __name__ == "__main__":
    main()
