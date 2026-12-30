"""Render a machine gun model (assets/modernarsenal/gun_models/<name>.json) to a PNG: side, top and a 3/4 view.

Same geometry, face shading and material cutting as GunModel / MachineGunRenderer, on a grid of model pixels
(1/16 block).
Usage: python scripts/gun_preview.py <name> <out.png> [muzzle_px] [floor_px] [--material <16x16 png>]
(floor_px: how far below the pivot the mount stands, model pixels; posts reach down to it; with --material the
palette's material colours show that texture, as a mount covered with that block does)
"""
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

MODELS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/gun_models"
PX = 24  # screen pixels per model pixel
TEXTURES, COVERED = {}, set()  # by colour, filled by load
FITTINGS = {"shield", "big_box", "low"}  # parts with `when` shown: a station as placed


def load(name, palette):
    for c, ref in palette.get("textures", {}).items():
        path = MODELS.parent / "textures" / f"{ref.split(':')[1]}.png"
        TEXTURES[int(palette["colors"][c][1:], 16)] = np.asarray(Image.open(path).convert("RGB")).astype(np.float32)
    COVERED.update(int(palette["colors"][c][1:], 16) for c in palette.get("material", []))
    data = json.loads((MODELS / f"{name}.json").read_text(encoding="utf-8"))
    parent = load(data["parent"], palette) if "parent" in data else None
    parts = list(parent["parts"]) if parent else []
    for group in ("parts", "cradle", "base"):
        for p in data.get(group, []):
            if p.get("when", "") not in FITTINGS | {""}: continue
            c = p["color"]
            parts.append(dict(p, color=int(c[1:], 16) if c.startswith("#") else int(palette["colors"][c][1:], 16),
                              paint=c in palette.get("material", []) or c in palette.get("textures", {}),
                              group=group, color_name=c))
    return {"scale": data.get("scale", parent["scale"] if parent else palette.get("scale", 1)),
            "muzzle": data.get("muzzle", parent["muzzle"] if parent else 0), "parts": parts}


def sub(a, b): return [a[i] - b[i] for i in range(3)]
def add(a, b): return [a[i] + b[i] for i in range(3)]
def mul(a, k): return [x * k for x in a]
def dot(a, b): return sum(a[i] * b[i] for i in range(3))
def cross(a, b): return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
def norm(a):
    l = math.sqrt(dot(a, a))
    return mul(a, 1 / l)


def rot(v, r):
    for axis, deg in enumerate(r):
        if not deg:
            continue
        c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
        x, y, z = v
        if axis == 0: v = [x, c * y - s * z, s * y + c * z]
        if axis == 1: v = [c * x + s * z, y, -s * x + c * z]
        if axis == 2: v = [c * x - s * y, s * x + c * y, z]
    return v


def clip(poly, axis, at, side):
    out = []
    for i, a in enumerate(poly):
        b = poly[(i + 1) % len(poly)]
        da, db = (a[axis] - at) * side, (b[axis] - at) * side
        if da >= 0: out.append(a)
        if da > 0 > db or da < 0 < db:
            t = da / (da - db)
            out.append([a[m] + (b[m] - a[m]) * t for m in range(5)])
    return out


def paint(q, n, col):
    """GunModel.paint: the face cut on a 16 px grid, each piece with its texture pixels."""
    ax, ay, az = (abs(c) for c in n)
    along_x, along_y = ax >= ay and ax >= az, ay > ax and ay >= az
    poly = []
    for c in q:
        v = [c[0], c[1], c[2], c[2] if along_x else c[0], c[2] if along_y else -c[1]]
        if not poly or max(abs(poly[-1][m] - v[m]) for m in range(3)) > 1e-5: poly.append(v)
    if max(abs(poly[0][m] - poly[-1][m]) for m in range(3)) < 1e-5: poly.pop()
    us, vs = [v[3] for v in poly], [v[4] for v in poly]
    out = []
    i = math.floor(min(us) / 16)
    while i * 16 < max(us):
        column = clip(clip(poly, 3, i * 16, 1), 3, i * 16 + 16, -1)
        j = math.floor(min(vs) / 16)
        while j * 16 < max(vs):
            cell = clip(clip(column, 4, j * 16, 1), 4, j * 16 + 16, -1)
            for f in range(1, len(cell) - 1, 2):
                c = [cell[0], cell[f], cell[f + 1], cell[min(f + 2, len(cell) - 1)]]
                out.append(([v[:3] for v in c], n, col, [(v[3] - i * 16, v[4] - j * 16) for v in c]))
            j += 1
        i += 1
    return out


BEVEL = 0.4


def bevel(q, n, col):
    """GunModel.bevel: an inner face and four rims, lighter above and darker below; (corners, normal, colour, light)."""
    if len(q) != 4 or any(math.dist(q[i], q[(i + 1) % 4]) < 3 * BEVEL for i in range(4)):
        return [(q, n, col, 1)]
    centre = mul(add(add(q[0], q[1]), add(q[2], q[3])), .25)
    inner = [add(q[i], add(mul(norm(sub(q[(i + 1) % 4], q[i])), BEVEL), mul(norm(sub(q[(i + 3) % 4], q[i])), BEVEL)))
             for i in range(4)]
    nn = norm(n)
    out = [(inner, n, col, 1)]
    for i in range(4):
        j = (i + 1) % 4
        e = norm(sub(mul(add(q[i], q[j]), .5), centre))
        light = 1.15 if nn[1] > .7 else .8 if nn[1] < -.7 else 1.2 if e[1] > .5 else .7 if e[1] < -.5 else .88
        out.append(([q[i], q[j], inner[j], inner[i]], n, col, light))
    return out


def bake(model, muzzle_px, floor_px):
    k = model["scale"] * 16 / 1000
    shift = muzzle_px / k - model["muzzle"]
    floor = -floor_px / k
    out = []
    for p in model["parts"]:
        quads = []
        if "faces" in p:
            for f in p["faces"]:
                pts = [p["vertices"][i] for i in f]
                n = cross(sub(pts[1], pts[0]), sub(pts[2], pts[0]))
                if dot(n, n) < 1e-12:
                    continue
                q = pts if len(pts) == 4 else pts + [pts[2]]
                quads.append((q, norm(n), p["color"]))
                if not p.get("closed"):
                    quads.append((q[::-1], mul(norm(n), -1), p["color"]))
            for q, n, col in quads:
                out += [(qq, nn, cc, uv, 1) for qq, nn, cc, uv in paint([mul(c, k) for c in q], n, col)] if p.get("paint")                     else [([mul(c, k) for c in q], n, col, None, 1)]
            continue
        a, b = list(p["from"]), list(p["to"])
        role = p.get("role", "none")
        if role == "muzzle":
            a[2] -= shift; b[2] -= shift
        elif role == "barrel":
            if a[2] < b[2]: a[2] -= shift
            else: b[2] -= shift
        elif role == "post":
            if a[1] < b[1]: a[1] = floor
            else: b[1] = floor
        if "r" in p or "r0" in p:
            r0 = p.get("r0", p.get("r")); r1 = p.get("r1", r0); n = p.get("sides", 8)
            axis = norm(sub(b, a))
            u = [0, 1, 0] if abs(axis[1]) < 0.9 else [1, 0, 0]
            u = norm(sub(u, mul(axis, dot(u, axis)))); v = cross(axis, u)
            ring = lambda c, r, i: add(c, add(mul(u, r * math.cos(2 * math.pi * (i + .5) / n)), mul(v, r * math.sin(2 * math.pi * (i + .5) / n))))
            for i in range(n):
                j = (i + 1) % n; m = 2 * math.pi * (i + 1) / n
                quads.append(([ring(a, r0, i), ring(a, r0, j), ring(b, r1, j), ring(b, r1, i)], add(mul(u, math.cos(m)), mul(v, math.sin(m))), p["color"]))
            quads.append(([ring(a, r0, i) for i in range(n)], mul(axis, -1), p["color"]))
            quads.append(([ring(b, r1, i) for i in range(n)], axis, p["color"]))
        else:
            r = p.get("rotate", [0, 0, 0]); c = mul(add(a, b), .5)
            corner = lambda i: add(rot(sub([b[0] if i & 1 else a[0], b[1] if i & 2 else a[1], b[2] if i & 4 else a[2]], c), r), c)
            for f, n in zip([[0, 2, 6, 4], [1, 5, 7, 3], [0, 4, 5, 1], [2, 3, 7, 6], [0, 1, 3, 2], [4, 6, 7, 5]],
                            [[-1, 0, 0], [1, 0, 0], [0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1]]):
                quads.append(([corner(i) for i in f], rot(n, r), p["color"]))
        for q, n, col in quads:
            for piece, n, col, light in bevel([mul(c, k) for c in q], n, col):
                out += [(qq, nn, cc, uv, light) for qq, nn, cc, uv in paint(piece, n, col)] if p.get("paint") \
                    else [(piece, n, col, None, light)]
    return out


def shade(n):
    n = norm(n)
    return min(1, n[0] ** 2 * .6 + n[1] ** 2 * (1 if n[1] > 0 else .5) + n[2] ** 2 * .8)


def view(quads, yaw, pitch):
    """Faces turned so the viewer looks along -z of the result: (3d points, uv or None, colour, shade)."""
    def t(p):
        x, y, z = p
        c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        x, z = c * x + s * z, -s * x + c * z
        c, s = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
        y, z = c * y - s * z, s * y + c * z
        return x, y, z
    return [([t(p) for p in q], uv, col, shade(n) * light) for q, n, col, uv, light in quads if t(n)[2] > 1e-6]


def draw(views, out, material):
    panels = []
    for title, faces in views:
        xs = [p[0] for ps, *_ in faces for p in ps]; ys = [p[1] for ps, *_ in faces for p in ps]
        x0, x1, y0, y1 = math.floor(min(xs)) - 1, math.ceil(max(xs)) + 1, math.floor(min(ys)) - 1, math.ceil(max(ys)) + 1
        w, h = (x1 - x0) * PX, (y1 - y0) * PX
        im = Image.new("RGB", (w, h), (205, 214, 222))
        d = ImageDraw.Draw(im)
        for gx in range(x0, x1 + 1):
            d.line([((gx - x0) * PX, 0), ((gx - x0) * PX, h)], fill=(185, 195, 204))
        for gy in range(y0, y1 + 1):
            d.line([(0, (y1 - gy) * PX), (w, (y1 - gy) * PX)], fill=(185, 195, 204))
        rgb = np.asarray(im).astype(np.float32).copy()
        depth = np.full((h, w), -np.inf, np.float32)
        for ps, uv, col, s in faces:
            for tri in ((0, 1, 2), (0, 2, 3)):
                raster(rgb, depth, [ps[i] for i in tri], [uv[i] for i in tri] if uv else None, col, s, material,
                       x0, y1)
        im = Image.new("RGB", (w, h + 22), (205, 214, 222))
        im.paste(Image.fromarray(rgb.astype(np.uint8)), (0, 22))
        ImageDraw.Draw(im).text((6, 4), title, fill=(20, 20, 20))
        panels.append(im)
    width = max(p.width for p in panels)
    sheet = Image.new("RGB", (width, sum(p.height for p in panels) + 8 * len(panels)), (240, 240, 240))
    y = 0
    for p in panels:
        sheet.paste(p, (0, y)); y += p.height + 8
    sheet.save(out)


def raster(rgb, depth, pts, uv, col, s, material, x0, y1):
    """One triangle into the picture, nearest first; a textured one samples the material at its uv."""
    sx = np.array([(p[0] - x0) * PX for p in pts]); sy = np.array([(y1 - p[1]) * PX for p in pts])
    area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0])
    if abs(area) < 1e-9:
        return
    h, w = depth.shape
    bx0, bx1 = max(0, int(sx.min())), min(w, int(math.ceil(sx.max())) + 1)
    by0, by1 = max(0, int(sy.min())), min(h, int(math.ceil(sy.max())) + 1)
    if bx0 >= bx1 or by0 >= by1:
        return
    gx, gy = np.meshgrid(np.arange(bx0, bx1) + .5, np.arange(by0, by1) + .5)
    l1 = ((sx[2] - gx) * (sy[0] - gy) - (sx[0] - gx) * (sy[2] - gy)) / area
    l2 = ((sx[0] - gx) * (sy[1] - gy) - (sx[1] - gx) * (sy[0] - gy)) / area
    l0 = 1 - l1 - l2
    z = l0 * pts[0][2] + l1 * pts[1][2] + l2 * pts[2][2]
    inside = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6) & (z > depth[by0:by1, bx0:bx1])
    if not inside.any():
        return
    if uv and material is not None and col in COVERED:
        pass
    else:
        material, s = (TEXTURES[col], s * 222 / 255) if col in TEXTURES else (None, s)
    if uv and material is not None:
        u = l0 * uv[0][0] + l1 * uv[1][0] + l2 * uv[2][0]
        v = l0 * uv[0][1] + l1 * uv[1][1] + l2 * uv[2][1]
        tex = np.minimum(255, material[np.clip(v.astype(int), 0, 15), np.clip(u.astype(int), 0, 15)] * s)
    else:
        tex = np.broadcast_to(np.minimum(255, np.array([(col >> sh) & 255 for sh in (16, 8, 0)], np.float32) * s),
                              gx.shape + (3,))
    region = rgb[by0:by1, bx0:bx1]
    region[inside] = tex[inside]
    depth[by0:by1, bx0:bx1][inside] = z[inside]


def main():
    args = sys.argv[1:]
    material = None
    if "--material" in args:
        at = args.index("--material")
        material = np.asarray(Image.open(args[at + 1]).convert("RGB").crop((0, 0, 16, 16))).astype(np.float32)
        del args[at:at + 2]
    name, out = args[0], args[1]
    palette = json.loads((MODELS / "palette.json").read_text(encoding="utf-8"))
    model = load(name, palette)
    muzzle = float(args[2]) if len(args) > 2 else model["muzzle"] * model["scale"] * 16 / 1000
    floor = float(args[3]) if len(args) > 3 else 11
    quads = bake(model, muzzle, floor)
    draw([(f"{name}: right side, muzzle {muzzle:.1f} px, grid = 1/16 block", view(quads, -90, 0)),
          ("top", view(quads, -90, 90)),
          ("3/4 front-left, from above", view(quads, -140, 25))], out, material)


if __name__ == "__main__":
    main()
