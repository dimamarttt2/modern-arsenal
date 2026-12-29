"""Builds the mod logo: a Spike ER2 across the left of the blue circle and the gunner's sight standing on the right.

Both are the shipped models with their own textures, laid out after the user's sketch.
The flame repeats AtgmFlame: three crossed tongues fading to a point and a glow at the nozzle.

python -I scripts/mod_icon.py   writes src/main/resources/modernarsenal_logo.png and renders/mod_icon.png
"""
import json, math, os
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ASSETS = os.path.join(ROOT, "src/main/resources/assets/modernarsenal")
LIGHT = {"up": 1.12, "down": 0.6, "north": 0.96, "south": 0.96, "east": 0.74, "west": 0.74}


def corners(e, d):
    """Face corners as the texture sees them: top left, top right, bottom right, bottom left."""
    (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
    return {"north": ((x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)),
            "south": ((x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)),
            "west": ((x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)),
            "east": ((x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)),
            "up": ((x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)),
            "down": ((x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0))}[d]


def render(name, yaw_deg, pitch_deg, scale=44):
    """Orthographic view of a shipped model, cropped to what is drawn, and where a model point lands in it."""
    with open(os.path.join(ASSETS, f"models/{name}.json"), encoding="utf-8") as f:
        data = json.load(f)
    atlas = Image.open(os.path.join(ASSETS, "textures", data["textures"]["0"].split(":")[1] + ".png")).convert("RGBA")
    k = atlas.width / 16
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)

    def project(p, r):
        x, y, z = p
        if r:
            o, a = r["origin"], math.radians(r["angle"])
            v = [x - o[0], y - o[1], z - o[2]]
            i, j = {"x": (1, 2), "y": (2, 0), "z": (0, 1)}[r["axis"]]
            v[i], v[j] = v[i] * math.cos(a) - v[j] * math.sin(a), v[i] * math.sin(a) + v[j] * math.cos(a)
            x, y, z = o[0] + v[0], o[1] + v[1], o[2] + v[2]
        xr, zr = x * math.cos(yaw) - z * math.sin(yaw), x * math.sin(yaw) + z * math.cos(yaw)
        return (xr * scale, -(y * math.cos(pitch) - zr * math.sin(pitch)) * scale,
                y * math.sin(pitch) + zr * math.cos(pitch))

    quads = [(d, atlas.crop(tuple(round(v * k) for v in face["uv"])),
              [project(p, e.get("rotation")) for p in corners(e, d)])
             for e in data["elements"] for d, face in e["faces"].items()]
    left = min(p[0] for _, _, c in quads for p in c)
    top = min(p[1] for _, _, c in quads for p in c)
    width = int(max(p[0] for _, _, c in quads for p in c) - left) + 2
    height = int(max(p[1] for _, _, c in quads for p in c) - top) + 2
    im = Image.new("RGBA", (width, height))
    px, depth = im.load(), [1e9] * (width * height)
    for d, tex, (a, b, _, dd) in quads:
        ax, ay = a[0] - left, a[1] - top
        ux, uy, vx, vy = b[0] - a[0], b[1] - a[1], dd[0] - a[0], dd[1] - a[1]
        det = ux * vy - uy * vx
        if abs(det) < 1e-6:
            continue
        w, h, texels = tex.width, tex.height, tex.load()
        xs, ys = (ax, ax + ux, ax + vx, ax + ux + vx), (ay, ay + uy, ay + vy, ay + uy + vy)
        for y in range(max(0, int(min(ys))), min(height, int(max(ys)) + 1)):
            for x in range(max(0, int(min(xs))), min(width, int(max(xs)) + 1)):
                rx, ry = x + 0.5 - ax, y + 0.5 - ay
                u, v = (rx * vy - ry * vx) / det, (ux * ry - uy * rx) / det
                if 0 <= u < 1 and 0 <= v < 1:
                    z = a[2] + (b[2] - a[2]) * u + (dd[2] - a[2]) * v
                    if z < depth[y * width + x]:
                        depth[y * width + x] = z
                        texel = texels[int(u * w), int(v * h)]
                        px[x, y] = tuple(min(255, int(c * LIGHT[d])) for c in texel[:3]) + (255,)
    box = im.getbbox()

    def at(p):
        x, y, _ = project(p, None)
        return x - left - box[0], y - top - box[1]

    return im.crop(box), at


def fit(canvas, sprite, box):
    """Scales the sprite into {@code box} (left, top, right, bottom) keeping its shape, centred."""
    left, top, right, bottom = box
    k = min((right - left) / sprite.width, (bottom - top) / sprite.height)
    sprite = sprite.resize((round(sprite.width * k), round(sprite.height * k)), Image.LANCZOS)
    corner = round((left + right - sprite.width) / 2), round((top + bottom - sprite.height) / 2)
    canvas.alpha_composite(sprite, corner)
    return k, corner


def flame(canvas, nozzle, back):
    """AtgmFlame's cruising flame; {@code back} is one model unit behind the nozzle, in canvas pixels."""
    unit = math.hypot(*back)
    bx, by = back[0] / unit, back[1] / unit
    y, x = np.mgrid[0:canvas.height, 0:canvas.width]
    along = ((x - nozzle[0]) * bx + (y - nozzle[1]) * by) / unit
    across = np.abs((y - nozzle[1]) * bx - (x - nozzle[0]) * by) / unit

    def light(color, alpha):
        layer = np.zeros((canvas.height, canvas.width, 4), np.uint8)
        layer[..., :3] = color
        layer[..., 3] = np.clip(alpha, 0, 255)
        canvas.alpha_composite(Image.fromarray(layer, "RGBA"))

    def tongue(length, width, color, alpha):
        t = along / length
        half = width * np.where(t < 0.25, 0.5 + 2 * t, (1 - t) / 0.75)
        fade = alpha * np.where(t < 0.25, 1 - 2 * t, (1 - t) / 1.5)
        soft = np.clip((half - across) / (half * 0.5 + 1e-6), 0, 1)
        light(color, fade * soft * ((t >= 0) & (t <= 1)))

    def glow(radius, color, alpha):
        light(color, alpha * (1 - np.hypot(along, across) / radius))

    glow(4.7, (255, 132, 32), 190)
    for squeeze in (1.0, 0.75, 0.55):  # the three blades seen from the side
        tongue(11, 2.1 * squeeze, (255, 106, 16), 240)
        tongue(5.5, 1.15 * squeeze, (255, 233, 176), 255)
    glow(2.0, (255, 244, 216), 255)


def main():
    canvas = Image.open(os.path.join(ROOT, "blockbench/icon_background.webp")).convert("RGBA")
    # the missile side on, turned in the picture plane: tail lower left, nose upper right
    body, at = render("entity/atgm_missile_spike_er", 101, -20)
    turned = body.rotate(46, Image.BICUBIC, expand=True)
    box = turned.getbbox()
    layer = Image.new("RGBA", canvas.size)
    k, corner = fit(layer, turned.crop(box), (175, 8, 775, 715))

    def on_canvas(p):
        x, y = at(p)
        x, y = x - body.width / 2, y - body.height / 2
        cos, sin = math.cos(math.radians(46)), math.sin(math.radians(46))
        x, y = cos * x + sin * y + turned.width / 2, cos * y - sin * x + turned.height / 2
        return corner[0] + (x - box[0]) * k, corner[1] + (y - box[1]) * k

    nozzle, far = on_canvas((8, 8, 17.6)), on_canvas((8, 8, 18.6))
    flame(canvas, nozzle, (far[0] - nozzle[0], far[1] - nozzle[1]))
    canvas.alpha_composite(layer)
    fit(canvas, render("block/sight", 155, -24)[0], (490, 320, 945, 925))
    for path, size in (("src/main/resources/modernarsenal_logo.png", 512), ("renders/mod_icon.png", 1080)):
        canvas.resize((size, size), Image.LANCZOS).save(os.path.join(ROOT, path))


if __name__ == "__main__":
    main()
