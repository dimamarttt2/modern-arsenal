"""Builds the 3D item models of the tools and binoculars (flat colours, closed boxes, painted per face).

python -I scripts/item_models.py            writes textures, model JSON and the tube blockstates
python -I scripts/item_models.py --preview  also renders renders/items/<name>.png
"""
import json, math, os, sys
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import zfight

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ASSETS = os.path.join(ROOT, "src/main/resources/assets/modernarsenal")

PALETTE = {
    "olive": (84, 96, 70), "olive2": (90, 98, 56), "dark": (52, 56, 48), "black": (36, 38, 42),
    "glass": (62, 76, 120), "steel_dk": (46, 49, 52), "steel": (150, 156, 160), "steel_md": (96, 100, 106),
    "grey": (84, 84, 92), "grey_dk": (52, 52, 58), "copper": (205, 120, 60), "body": (64, 66, 72),
    "green": (76, 214, 76), "blue": (76, 140, 240), "red": (226, 70, 70), "cyan": (90, 200, 225),
    "white": (222, 222, 214),
    "brass": (190, 146, 72), "rubber": (44, 42, 44), "wire": (58, 60, 68), "screen": (32, 62, 48),
    "sand": (176, 158, 112), "tow_green": (58, 74, 52), "konkurs": (96, 104, 88), "khaki": (138, 124, 62), "khaki_dk": (108, 96, 48), "spike": (76, 84, 60), "ataka": (112, 126, 90),
    "tpk_green": (108, 122, 78), "yellow": (232, 190, 50), "he": (220, 138, 50), "he_dk": (164, 100, 42),
    "pink": (236, 110, 220), "optic": (70, 92, 150),
    # ship's haze grey and what goes with it
    "haze": (134, 142, 148), "haze_lt": (168, 175, 178), "haze_dk": (92, 100, 108), "louver": (104, 112, 118),
    "hazard": (232, 190, 50),
}
KIND = {
    "olive": "paint", "olive2": "paint", "dark": "paint", "konkurs": "paint", "tow_green": "paint", "sand": "paint",
    "khaki": "paint", "khaki_dk": "paint", "tpk_green": "paint", "spike": "paint", "ataka": "paint",
    "steel": "metal", "steel_md": "metal", "steel_dk": "metal", "brass": "metal", "copper": "metal", "grey": "metal",
    "grey_dk": "metal", "body": "paint", "black": "rubber", "rubber": "rubber", "wire": "braid", "glass": "glass",
    "screen": "glass", "he": "paint", "he_dk": "paint",
    "haze": "paint", "haze_lt": "paint", "haze_dk": "paint", "louver": "louver", "hazard": "hazard",
}


def box(f, t, c, rot=None):
    e = {"from": f, "to": t}
    if rot:
        e["rotation"] = rot
    e["_c"] = c
    return e


def rot_y(f, t, angle):
    return {"angle": angle, "axis": "y", "origin": [(f[0] + t[0]) / 2, (f[1] + t[1]) / 2, (f[2] + t[2]) / 2]}


def rot(angle, axis, f, t):
    return {"angle": angle, "axis": axis, "origin": [(f[0] + t[0]) / 2, (f[1] + t[1]) / 2, (f[2] + t[2]) / 2]}


def octo(cx, cy, z0, z1, h, c):
    """Chamfered square prism along z (reads as a tube): half-size h, bevel 0.4*h, three boxes that do not overlap."""
    k = h * 0.6
    return [box([cx - h, cy - k, z0], [cx + h, cy + k, z1], c),
            box([cx - k, cy + k, z0], [cx + k, cy + h, z1], c), box([cx - k, cy - h, z0], [cx + k, cy - k, z1], c)]


def cyl(cx, cy, z0, z1, h, c):
    """An eight-sided tube of half-size h along z: four boxes turned about the axis, low-poly and without steps."""
    a = h * math.tan(math.radians(22.5))  # half a side
    out = []
    for w, t, angle in ((a, h, 0), (a, h, 45), (h, a, 0), (a, h, -45)):
        f, to = [cx - w, cy - t, z0], [cx + w, cy + t, z1]
        # the boxes cross on the end caps in one colour, which does not show: zfight leaves faces of one "round" be
        out.append(box(f, to, c, rot(angle, "z", f, to) if angle else None) | {"round": f"{c} {cx} {cy} {h}"})
    return out


def tube(x, parts):
    out = []
    for (z0, z1, r, c) in parts:
        out.append(box([x - r, 8 - r, z0], [x + r, 8 + r, z1], c))
    return out


def binoculars():
    els = []
    for x in (5, 11):
        els += octo(x, 8, 0.5, 2.2, 2.5, "rubber")
        els += octo(x, 8, 2.2, 7, 2.2, "olive")
        els += octo(x, 8, 7, 8, 2.5, "steel_dk")
        els += octo(x, 8, 8, 12, 1.8, "olive")
        els += octo(x, 8, 12, 14.5, 1.5, "rubber")
        els.append(box([x - 1.6, 6.4, 0.2], [x + 1.6, 9.6, 0.5], "glass"))
        els.append(box([x - 0.8, 7.2, 14.5], [x + 0.8, 8.8, 14.8], "glass"))
        els.append(box([x - 0.5, 10.2, 3], [x + 0.5, 10.8, 5], "steel"))
    els.append(box([7, 7.3, 3.5], [9, 8.7, 6], "olive2"))
    els.append(box([6.6, 7.3, 9], [9.4, 8.7, 11], "olive2"))
    els.append(box([7.6, 8.7, 4], [8.4, 9.4, 10.6], "steel_md"))
    return els


def binoculars_wheel():
    els = [box([6.8, 9, 6.8], [9.2, 11.4, 8.2], "steel_dk")]
    els.append(box([6.8, 9, 6.8], [9.2, 11.4, 8.2], "steel_dk", rot(45, "x", [6.8, 9, 6.8], [9.2, 11.4, 8.2])))
    els.append(box([6.6, 9.9, 7.1], [9.4, 10.5, 7.9], "brass"))
    return els


def adjuster():
    """A hand tool: rubber grip, brass collar, instrument head with a screen, a hex tip; the dial turns."""
    els = [
        box([6.8, 0, 6.8], [9.2, 0.8, 9.2], "brass"),
        box([7, 0.8, 7], [9, 5.5, 9], "rubber"),
        box([6.7, 1.6, 6.7], [9.3, 2.2, 9.3], "rubber"),
        box([6.7, 3.6, 6.7], [9.3, 4.2, 9.3], "rubber"),
        box([6.4, 5.5, 6.4], [9.6, 6.5, 9.6], "brass"),
        box([5.5, 6.5, 6.5], [10.5, 12, 9.5], "olive"),
        box([6, 7, 9.5], [10, 9.4, 9.9], "screen"),
        box([6.2, 9.9, 9.5], [7.2, 10.9, 10], "green"),
        box([7.5, 9.9, 9.5], [8.5, 10.9, 10], "blue"),
        box([8.8, 9.9, 9.5], [9.8, 10.9, 10], "red"),
        box([6, 12, 7], [10, 13, 9], "steel_dk"),
        box([7.3, 13, 7.3], [8.7, 14.4, 8.7], "steel_md"),
        box([7.6, 14.4, 7.6], [8.4, 16, 8.4], "steel"),
        box([10.5, 7.5, 7], [11.1, 11, 9], "steel_dk"),
    ]
    return els


def adjuster_dial():
    f, t = [6.6, 7.8, 5.8], [9.4, 10.6, 6.5]
    return [
        box(f, t, "brass"), box(f, t, "brass", rot(45, "z", f, t)),
        box([7.4, 8.6, 5.4], [8.6, 9.8, 5.8], "steel_dk"),
        box([7.8, 9.4, 5.3], [8.2, 11.2, 5.5], "red"),
    ]


def connector():
    """A probe: grip, body with a light, two jaws that open and close."""
    return [
        box([7, 0, 7], [9, 0.8, 9], "brass"),
        box([6.8, 0.8, 6.8], [9.2, 5, 9.2], "rubber"),
        box([6.5, 2, 6.5], [9.5, 2.6, 9.5], "rubber"),
        box([6.2, 5, 6.2], [9.8, 6, 9.8], "brass"),
        box([5.8, 6, 6.2], [10.2, 10, 9.8], "steel_md"),
        box([6.8, 7, 9.8], [9.2, 9, 10.2], "screen"),
        box([7.4, 7.6, 10.2], [8.6, 8.4, 10.5], "cyan"),
        box([5.4, 10, 6.6], [10.6, 11, 9.4], "steel_dk"),
        box([10.2, 6.5, 7.2], [11, 9, 8.8], "copper"),
    ]


def connector_jaw(side):
    """side -1 left, +1 right; hinged just above the head."""
    x = 8 + side * 1.6
    return [
        box([x - 0.6, 11, 7.2], [x + 0.6, 14, 8.8], "steel"),
        box([x - 0.6 - side * 0.7, 14, 7.2], [x + 0.6 - side * 0.7, 15.2, 8.8], "steel"),
        box([x - 0.4 - side * 0.7, 15.2, 7.5], [x + 0.4 - side * 0.7, 16, 8.5], "copper"),
    ]


def ring(y0, y1, r, cx, cz, c, w=1.6):
    """Flat cable loop, an octagon of radius r."""
    k = r * 0.41
    els = [
        box([cx - k, y0, cz - r], [cx + k, y1, cz - r + w], c), box([cx - k, y0, cz + r - w], [cx + k, y1, cz + r], c),
        box([cx - r, y0, cz - k], [cx - r + w, y1, cz + k], c), box([cx + r - w, y0, cz - k], [cx + r, y1, cz + k], c),
    ]
    d = (r + k) / 2 - 0.55
    for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        f = [cx + sx * d - r * 0.45, y0, cz + sz * d - w / 2]
        t = [cx + sx * d + r * 0.45, y1, cz + sz * d + w / 2]
        els.append(box(f, t, c, rot_y(f, t, 45 if sx == sz else -45)))
    return els


def cable():
    """A coil standing in the hand, two turns, a plug on top and a loose tail."""
    els = []
    for dy, r in ((0, 5.4), (1.3, 4.9)):
        for e in ring(dy, dy + 1.2, r, 8, 8, "wire", 1.3):
            f, t = e["from"], e["to"]
            # stand the loop up: swap the y and z axes around the centre
            e["from"], e["to"] = [f[0], f[2], 7 + f[1]], [t[0], t[2], 7 + t[1]]
            if "rotation" in e:
                e["rotation"] = rot(-e["rotation"]["angle"], "z", e["from"], e["to"])
            els.append(e)
    els += [
        box([6.6, 12, 6.6], [9.4, 14, 10], "olive"), box([7, 14, 7.2], [9, 14.6, 9.4], "brass"),
        box([7.4, 14.6, 7.6], [8, 15.8, 8.2], "copper"), box([8.2, 14.6, 8.4], [8.8, 15.8, 9], "copper"),
        box([12.2, 2.6, 7.4], [13.6, 6, 8.8], "wire"), box([11.9, 0.6, 7.1], [13.9, 2.6, 9.1], "steel_md"),
        box([12.6, 0, 7.8], [13.2, 0.6, 8.4], "brass"),
        box([6.4, 2.4, 6.6], [9.6, 4, 10], "rubber"),
    ]
    return els


# Single tubes: radius, muzzle and breech in px (0.037 m each), tube colour. Sizes as AtgmLaunchers has them.
SINGLES = {
    "kornet": (2.5, -8, 24, "tpk_green"),
    "konkurs": (2.5, -9, 25, "khaki"),
    "tow2a": (3, -11, 27, "tow_green"),
    # 9M120 container: 1.83 m; stretched by STRETCH past what block model coordinates allow
    "ataka": (2.5, -15, 32, "ataka"),
    # Spike LR2 vehicle canister, as in a turret pod: 1.26 m
    "spike": (2.5, -10, 24, "spike"),
    # Spike ER2: 1.67 m, 170 mm
    "spike_er": (3.25, -14, 32, "spike"),
}

# Longer than 48 px: NeoForge's root transform stretches the model along the tube, about the cell's centre.
STRETCH = {"ataka": 1.106, "block/torpedo_tube": 1.5}


def single_tube(kind):
    """One bare TPK in the middle of its cell, its muzzle open; nose to -Z."""
    h, z0, z1, body = SINGLES[kind]
    ring = {"kornet": "black", "konkurs": "khaki", "tow2a": "dark", "ataka": "dark", "spike": "dark", "spike_er": "dark"}[kind]
    els = cyl(8, 8, z0 + 2.5, z1 - 3, h, body)
    els += cyl(8, 8, z0, z0 + 2.5, h + 0.5, ring) + cyl(8, 8, z1 - 3, z1, h + 0.5, ring)
    els += cyl(8, 8, z0 - 0.14, z0, h - 0.6, "black")
    top, bottom = 8 + h, 8 - h
    if kind == "konkurs":
        # thin bands, the black carrying strap on top, the mounting shoes below
        for z in (z0 + 7, z1 - 10):
            els += cyl(8, 8, z, z + 0.8, h + 0.2, "khaki_dk")
        els += [box([7.5, top + 0.8, 1], [8.5, top + 1.4, 15], "black"),
                box([7.5, top, 1], [8.5, top + 0.8, 2.5], "black"), box([7.5, top, 13.5], [8.5, top + 0.8, 15], "black")]
        els += [box([6.8, bottom - 1, z], [9.2, bottom, z + 3], "khaki_dk") for z in (-1, 14)]
        els.append(box([8 - h - 1, 7, z1 - 6], [8 - h, 9, z1 - 3], "khaki_dk"))
    elif kind == "kornet":
        for z in (z0 + 8, z1 - 9):
            els += cyl(8, 8, z, z + 1, h + 0.25, "olive2")
        els += [box([7.4, top, 2], [8.6, top + 0.8, 14], "dark"), box([6.8, bottom - 1, 4], [9.2, bottom, 12], "olive2")]
    elif kind == "spike":
        # thick muzzle collar
        els += cyl(8, 8, z0 + 2.5, z0 + 5, h + 0.25, "dark")
    elif kind == "spike_er":
        # muzzle collar, two stiffening bands, the hanger rail on top
        els += cyl(8, 8, z0 + 2.5, z0 + 5.5, h + 0.25, "dark")
        for z in (z0 + 18, z1 - 12):
            els += cyl(8, 8, z, z + 1, h + 0.2, "dark")
        els.append(box([7.3, top, -2], [8.7, top + 0.7, 24], "steel_dk"))
    elif kind == "ataka":
        # fibreglass tube: black winding bands, two raised ribs, brackets on top and below, the connector box aside
        for z in (-6.5, 2, 14):
            els += cyl(8, 8, z, z + 0.7, h + 0.05, "black")
        for z in (8.5, 25):
            els += cyl(8, 8, z, z + 0.8, h + 0.25, "ataka")
        els += [box([6.9, top, -4.5], [9.1, top + 1.3, -2], "ataka"), box([7.4, top, 16], [8.6, top + 0.7, 22], "olive2"),
                box([7.2, bottom - 0.8, 0], [8.8, bottom, 1.5], "olive2"), box([7.2, bottom - 0.8, 18], [8.8, bottom, 19.5], "olive2"),
                box([8 - h - 0.8, 7, 22], [8 - h, 9, 24], "olive2")]
    else:
        els += cyl(8, 8, z0 + 5, z0 + 7, h + 0.25, "yellow") + cyl(8, 8, z1 - 9, z1 - 8, h + 0.25, "steel_md")
        els += [box([7, top, 8], [9, top + 1, 14], "olive"), box([7, top + 1, 9], [9, top + 2, 13], "dark")]
    return els


def single_cover(kind):
    """The cap over a loaded tube's muzzle."""
    h, z0 = SINGLES[kind][:2]
    colour = {"kornet": "black", "konkurs": "khaki_dk", "tow2a": "black", "ataka": "dark", "spike": "black", "spike_er": "black"}[kind]
    return cyl(8, 8, z0 - 0.65, z0 - 0.25, h - 0.2, colour)


def ogive(cx, cy, z, dz, h, steps, c):
    """Stepped nose cone: from z towards z + dz*len, shrinking from h to a point."""
    els = []
    for s in range(steps):
        hh = h * (1 - s / steps) * 0.85 + 0.15
        z0 = z + dz * s
        els += cyl(cx, cy, min(z0, z0 + dz), max(z0, z0 + dz), hh, c)
    return els


TAIL = 17.5


def wings(z0, z1, span, thick, c, angles=(45, -45)):
    out = []
    for a in angles:
        # models only take turns up to 45 degrees: an upright wing is its own box
        w, h = (thick, span) if a == 90 else (span, thick)
        f, t = [8 - w / 2, 8 - h / 2, z0], [8 + w / 2, 8 + h / 2, z1]
        out.append(box(f, t, c, rot(a, "z", f, t) if a % 90 else None))
    return out


def missile_kornet():
    """9M133: 152 mm, 1.2 m, wings 460 mm folded out at the tail, tandem nose, laser receivers in the tail."""
    els = ogive(8, 8, -1.5, 1.0, 1.2, 3, "olive2")
    els += cyl(8, 8, 1.5, 14, 1.2, "olive")
    els += cyl(8, 8, 14, TAIL, 1.0, "dark")
    els += cyl(8, 8, 6.5, 7.2, 1.3, "yellow")
    els += wings(14.5, 17.2, 7.4, 0.25, "steel_dk")
    els += [box([7.2, 7.2, TAIL], [8.8, 8.8, TAIL + 0.3], "glass")]
    return els


def missile_konkurs():
    """9M113M: 135 mm, 1.16 m, wings in a plus at the tail, thin tandem probe, wire spool at the tail."""
    els = ogive(8, 8, 0.8, -0.8, 1.07, 2, "konkurs")
    els += cyl(8, 8, 0.8, 14, 1.07, "konkurs")
    els += cyl(8, 8, 14, TAIL - 0.5, 0.95, "dark")
    els += cyl(8, 8, 5.5, 6.2, 1.17, "blue")
    els += [box([7.75, 7.75, -2.4], [8.25, 8.25, 0.8], "steel")]
    els += wings(14, 16.8, 7.2, 0.25, "steel_dk", (0, 90))
    els += cyl(8, 8, TAIL - 0.5, TAIL, 0.6, "steel_md")
    return els


def missile_tow2a():
    """BGM-71E: 152 mm, 1.17 m, extended nose probe, four wings mid-body, tail fins, IR beacon behind."""
    els = cyl(8, 8, 0, 2, 1.15, "tow_green") + cyl(8, 8, 2, 14.2, 1.2, "tow_green")
    els += [box([7.7, 7.7, -2.2], [8.3, 8.3, 0], "steel_md"), box([7.4, 7.4, -2.5], [8.6, 8.6, -2.2], "steel")]
    els += cyl(8, 8, 14.2, TAIL - 0.5, 1.0, "black")
    els += cyl(8, 8, 4, 4.7, 1.3, "sand")
    els += wings(6.5, 8.5, 5.4, 0.25, "steel_md", (0, 90))
    els += wings(15.2, 17, 4.4, 0.22, "steel_dk", (0, 90))
    els += [box([8 - 1.5, 8 - 0.6, TAIL - 0.5], [8 - 0.6, 8 + 0.6, TAIL - 0.1], "sand"),
            box([8 + 0.6, 8 - 0.6, TAIL - 0.5], [8 + 1.5, 8 + 0.6, TAIL - 0.1], "sand"),
            box([7.6, 7.6, TAIL - 0.5], [8.4, 8.4, TAIL + 0.2], "red")]
    return els


def missile_ataka():
    """9M120: 130 mm, 2.1 m in flight: a stepped probe with the precursor, two canard rudders in one plane, four folded-out
    wings at the tail."""
    els = cyl(8, 8, -16, -14.6, 0.45, "steel_md") + cyl(8, 8, -14.6, -12.8, 0.25, "steel")
    els += cyl(8, 8, -12.8, -9.3, 0.5, "olive") + cyl(8, 8, -9.3, -7.8, 0.7, "olive") + cyl(8, 8, -7.8, -6.3, 0.9, "olive")
    els += cyl(8, 8, -6.3, TAIL, 1.05, "olive")
    els += cyl(8, 8, -6.2, -4.1, 1.1, "steel") + cyl(8, 8, 12.5, 13.5, 1.1, "steel")
    els += [box([7.88, 5.8, -2], [8.12, 10.2, -1.2], "steel_dk")]
    els += wings(14, 16, 5.8, 0.25, "steel")
    els += [box([7.3, 7.3, TAIL], [8.7, 8.7, TAIL + 0.3], "dark")]
    return els


def item_ataka():
    """The round in the hand and on the ground: the missile itself, centred in the cell."""
    els = missile_ataka()
    for e in els:
        for key in ("from", "to"):
            e[key] = [e[key][0], e[key][1], e[key][2] + 7]
        if "rotation" in e:
            o = e["rotation"]["origin"]
            e["rotation"] = e["rotation"] | {"origin": [o[0], o[1], o[2] + 7]}
    return els


def torpedo(body, nose, head):
    """A 324 mm light torpedo, 2.6 m: a blunt round nose, the cone of the tail, four fins, two propellers one behind the other."""
    els = [e for z0, z1, r, c in ((-13, -12.4, 1.2, nose), (-12.4, -11.6, 1.8, nose), (-11.6, -10.4, 2.3, nose), (-10.4, -3, 2.6, head),
                                  (-3, -2.4, 2.65, "steel_dk"), (-2.4, 11, 2.6, body), (11, 11.6, 2.65, "steel_dk"), (11.6, 20, 2.6, body),
                                  (20, 22, 2.25, body), (22, 24, 1.8, body), (24, 26, 1.3, "steel_dk"), (26, 29, 0.6, "brass"))
           for e in cyl(8, 8, z0, z1, r, c)]
    els += wings(21.5, 25.5, 6.4, 0.3, "steel_dk", (0, 90))
    els += wings(26.4, 26.9, 3.8, 0.7, "brass", (0, 90)) + wings(27.8, 28.3, 3.6, 0.7, "brass")
    return els


def torpedo_straight():
    return torpedo("steel_md", "brass", "olive")


def torpedo_acoustic():
    """The seeker's black rubber nose, a green body."""
    return torpedo("tpk_green", "rubber", "yellow")


def torpedo_modular():
    """Assembled from modules: the grey of bare sections, a red charge ring; the straight head's brass nose."""
    return torpedo("haze", "brass", "red")


def torpedo_modular_acoustic():
    return torpedo("haze", "rubber", "red")


def joint(z0, z1):
    """The bolted rings a torpedo's sections meet by."""
    return cyl(8, 8, z0 - 1, z0, 4.4, "steel_dk") + cyl(8, 8, z1, z1 + 1, 4.4, "steel_dk")


def torpedo_head(nose):
    """The head section: a blunt nose, round in steps."""
    els = cyl(8, 8, 3, 10, 4, "haze") + cyl(8, 8, 2, 3, 4.4, "steel_dk")
    for z0, z1, r in ((10, 11.6, 3.6), (11.6, 13, 2.9), (13, 14, 1.9)):
        els += cyl(8, 8, z0, z1, r, nose)
    return els


def torpedo_section(band):
    """A middle section with the colour of what is in it: red charge, blue fuel."""
    return joint(3, 13) + cyl(8, 8, 3, 13, 4, "haze") + cyl(8, 8, 5, 11, 4.2, band)


def torpedo_engine(band):
    """The tail: a cone, four fins and two propellers."""
    els = cyl(8, 8, 8, 13, 4, "haze") + cyl(8, 8, 13, 14, 4.4, "steel_dk") + cyl(8, 8, 9.5, 11, 4.2, band)
    for z0, z1, r, c in ((6, 8, 3.2, "haze"), (4, 6, 2.4, "haze_dk"), (1.5, 4, 0.8, "brass")):
        els += cyl(8, 8, z0, z1, r, c)
    return els + wings(5, 8, 9, 0.6, "steel_dk", (0, 90)) + wings(3.2, 3.9, 6.4, 1.2, "brass", (0, 90)) \
        + wings(1.8, 2.5, 6, 1.2, "brass")


def torpedo_fuse(top):
    """An exploder: a threaded plug with its booster and what sets it off on top."""
    els = cyl(8, 8, 3, 4.5, 2.4, "brass") + cyl(8, 8, 4.5, 9, 3.4, "steel_md") + cyl(8, 8, 9, 10, 3.8, "steel_dk")
    if top == "contact":
        return els + cyl(8, 8, 10, 13, 0.8, "steel") + wings(12.4, 13.2, 7, 0.8, "steel", (0, 90))
    if top == "magnetic":
        return els + cyl(8, 8, 10, 13, 2, "black") + cyl(8, 8, 10.6, 11.4, 2.6, "copper") \
            + cyl(8, 8, 12, 12.8, 2.6, "copper")
    return els + cyl(8, 8, 10, 11, 2, "black") + [box([7.6, 7.6, 11], [8.4, 8.4, 15], "steel"),
                                                  box([7.2, 7.2, 14.6], [8.8, 8.8, 15.4], "red")]


def disc(y0, y1, h, c, cx=8, cz=8):
    """An eight-sided upright disc of half-size h."""
    a = h * math.tan(math.radians(22.5))
    out = []
    for w, d, angle in ((a, h, 0), (a, h, 45), (h, a, 0), (a, h, -45)):
        f, t = [cx - w, y0, cz - d], [cx + w, y1, cz + d]
        out.append(box(f, t, c, rot(angle, "y", f, t) if angle else None) | {"round": f"{c} {cx} {cz} {y0} {h}"})
    return out


def annulus(cx, cy, z0, z1, r, w, c):
    """An eight-sided flat ring in the x-y plane, outer radius r, width w: a dish is a few of them set back."""
    s = r * math.tan(math.radians(22.5))
    top = ([cx - s, cy + r - w, z0], [cx + s, cy + r, z1])
    bottom = ([cx - s, cy - r, z0], [cx + s, cy - r + w, z1])
    out = [box(*top, c), box(*bottom, c), box([cx - r, cy - s, z0], [cx - r + w, cy + s, z1], c),
           box([cx + r - w, cy - s, z0], [cx + r, cy + s, z1], c)]
    for f, t in (top, bottom):
        out += [box(f, t, c, {"angle": a, "axis": "z", "origin": [cx, cy, (z0 + z1) / 2]}) for a in (45, -45)]
    return [e | {"round": f"{c} {cx} {cy} {r}"} for e in out]


def around(f, t, c):
    """A box on the north side of the centre and its copies on the seven other sides of an octagon."""
    out = []
    for turn in (0, 1, 2, 3):
        g, u = list(f), list(t)
        for _ in range(turn):
            g, u = [16 - u[2], g[1], g[0]], [16 - g[2], u[1], u[0]]
        out.append(box(g, u, c))
        out.append(box(g, u, c, {"angle": 45, "axis": "y", "origin": [8, (g[1] + u[1]) / 2, 8]}))
    return out


def torpedo_tube():
    """A deck tube: bolted flanges, the breech door with its hand wheel, the air flask and its piping on top, the
    firing box, saddles on feet; stretched along by STRETCH."""
    els = cyl(8, 8, -14, 29, 4.7, "haze") + cyl(8, 8, -16.14, -16, 4.1, "black")
    for z0, z1, r, c in ((-16, -14, 5.6, "haze_dk"), (-8, -7, 5.3, "haze_dk"), (5, 6, 5.3, "haze_dk"),
                         (18, 19, 5.3, "haze_dk"), (27, 29, 5.7, "haze_dk"), (29, 30.4, 5, "haze")):
        els += cyl(8, 8, z0, z1, r, c)
    # the bolts of the muzzle and breech flanges
    for z in (-14, 26.6):
        els += [box([8 + x - 0.4, 8 + y - 0.4, z], [8 + x + 0.4, 8 + y + 0.4, z + 0.4], "steel")
                for x, y in ((0, 5.2), (0, -5.2), (5.2, 0), (-5.2, 0), (3.7, 3.7), (-3.7, 3.7), (3.7, -3.7), (-3.7, -3.7))]
    # the hand wheel of the breech door and its locking dogs
    els += annulus(8, 8, 31.2, 31.8, 3.2, 0.6, "yellow") + cyl(8, 8, 30.4, 32, 0.8, "steel_dk")
    els += [box([5, 7.7, 31.2], [11, 8.3, 31.7], "steel"), box([7.7, 5, 31.2], [8.3, 11, 31.7], "steel")]
    els += [box([7, 13, 29], [9, 14, 30.6], "steel_dk"), box([12.7, 6.6, 28.4], [13.9, 9.4, 30.8], "steel_dk")]
    # compressed air flask, its straps and the pipe down to the breech
    els += cyl(8, 14.9, 8, 24, 1.5, "louver") + cyl(8, 14.9, 7.2, 8, 1, "brass") + cyl(8, 14.9, 24, 24.8, 1, "brass")
    for z in (10, 21):
        els += [box([6.2, 12.6, z], [9.8, 16.7, z + 0.7], "steel_dk")]
    els += [box([7.6, 14.5, 24.8], [8.4, 15.3, 27.5], "copper"), box([7.6, 13, 26.7], [8.4, 14.5, 27.5], "copper")]
    els += [box([2.6, 9.4, -6], [3.1, 10.1, 27], "copper"), box([2.4, 9, 2], [3.3, 10.5, 3.4], "steel_dk")]
    # firing box with its cable, a yellow arrow plate
    els += [box([12.4, 8.6, 8], [14, 11.8, 14], "haze_dk"), box([14, 9.4, 9], [14.4, 11, 13], "louver"),
            box([13, 7, 13], [13.6, 8.6, 13.6], "black")]
    els += [box([5.6, 12.5, -12], [10.4, 13.1, -9.5], "yellow")]
    for z in (-11, 21):
        els += [box([3.8, 2, z], [12.2, 3.8, z + 3], "haze_dk"), box([2.6, 0, z + 0.4], [4.8, 2.6, z + 2.6], "steel_dk"),
                box([11.2, 0, z + 0.4], [13.4, 2.6, z + 2.6], "steel_dk")]
    return els


def sonar():
    """A cylindrical hydrophone array under the hull: the bolted flange, the neck with its cable, eight columns of
    black elements between two clamp rings, the rounded bottom."""
    els = disc(15, 16, 6, "haze_dk") + disc(13, 15, 3.4, "haze")
    els += [box([8 + x - 0.5, 14.5, 8 + z - 0.5], [8 + x + 0.5, 15, 8 + z + 0.5], "steel")
            for x, z in ((4.6, 1.9), (-4.6, 1.9), (4.6, -1.9), (-4.6, -1.9), (1.9, 4.6), (-1.9, 4.6), (1.9, -4.6), (-1.9, -4.6))]
    els += [box([11, 12.6, 7.4], [12.4, 15, 8.6], "black"), box([8.6, 12.6, 7.4], [11, 13.4, 8.6], "black")]
    els += disc(12, 13, 5.6, "steel_md") + disc(5.6, 12, 3.9, "steel_dk") + disc(4.6, 5.6, 5.6, "steel_md")
    # the elements, three to a column
    for y in (6, 8, 10):
        els += around([6.5, y, 3], [9.5, y + 1.6, 4.2], "rubber")
    # tie rods between the rings
    els += around([7.6, 5.6, 2.5], [8.4, 12, 3], "brass")[1::2]
    els += disc(3.6, 4.6, 4.2, "rubber") + disc(2.9, 3.6, 2.8, "rubber") + disc(2.5, 2.9, 1.2, "steel_md")
    els += [box([7.3, 12.2, 2.3], [8.7, 12.8, 2.6], "hazard")]
    return els


def radar_search():
    """The drive of a surface search radar: a bolted flange, the gearbox, the motor beside it, the junction box with
    its cable, the rotating joint on the neck."""
    els = disc(0, 1, 5.4, "haze_dk")
    els += [box([x - 0.4, 1, z - 0.4], [x + 0.4, 1.5, z + 0.4], "steel") for x, z in
            ((3.4, 8), (12.6, 8), (8, 3.4), (8, 12.6), (4.8, 4.8), (11.2, 4.8), (4.8, 11.2), (11.2, 11.2))]
    els += disc(1, 2, 3.6, "haze_dk") + [box([4.4, 2, 4.4], [11.6, 6, 11.6], "haze")] + disc(6, 7.2, 3.6, "haze_dk")
    # gussets of the housing
    els += [box([x, 1, z], [x + 0.8, 4, z + 0.8], "haze_dk") for x in (3.8, 11.4) for z in (3.8, 11.4)]
    # motor with cooling fins on the east side, its cap
    els += [box([11.6, 2.4, 5.6], [14, 5.6, 10.4], "louver"), box([14, 2.8, 6.2], [14.8, 5.2, 9.8], "steel_dk")]
    # junction box and cable on the north side
    els += [box([5.6, 2.4, 3.4], [10.4, 5.4, 4.4], "haze_lt"), box([7.4, 3.4, 3.1], [8.6, 4.4, 3.4], "hazard"),
            box([6.2, 0.9, 3.5], [7, 2.4, 4.3], "black"), box([3.6, 2.4, 6], [4.4, 5.2, 10], "louver")]
    els += disc(7.2, 9.4, 2, "steel_md") + disc(9.4, 10, 2.6, "steel_dk") + disc(10, 11, 1.4, "steel_md")
    return els


def radar_search_antenna():
    """What turns: a wide reflector of horizontal bars curved at its ends, the feed horn on a boom in front of it,
    the counterweight behind, a thin interrogator bar on top. It looks north."""
    def bent(f, t, side):
        return box(f, t, "haze_lt", {"angle": 22.5 * side, "axis": "y", "origin": [8 + 6 * side, 13.5, 9]})

    els = []
    for y, h in ((11.2, 0.8), (12.6, 0.45), (13.7, 0.45), (14.8, 0.45), (15.9, 0.8)):
        els.append(box([2, y, 9], [14, y + h, 9.6], "haze_lt"))
        els.append(bent([-4, y, 9], [2, y + h, 9.6], -1))
        els.append(bent([14, y, 9], [20, y + h, 9.6], 1))
    for x in (2, 5.6, 10, 13.4):
        els.append(box([x, 11.2, 9.6], [x + 0.6, 16.7, 10.1], "haze_dk"))
    for x, side in ((-4, -1), (-1.2, -1), (19.4, 1), (16.6, 1)):
        els.append(bent([x, 11.2, 9.55], [x + 0.6, 16.7, 10.05], side) | {"_c": "haze_dk"})
    # the hub, the counterweight and the braces to the reflector's ends
    els += [box([6.4, 11, 6.6], [9.6, 12.2, 10.4], "steel_dk"), box([5.4, 12, 10.1], [10.6, 14.6, 12.4], "haze_dk"),
            box([6.4, 12.4, 12.4], [9.6, 14.2, 13.2], "louver"), box([2.2, 11.4, 10.1], [13.8, 11.9, 10.6], "steel_md")]
    # feed horn on its boom, the waveguide up to it
    els += [box([7.4, 11.2, 3.4], [8.6, 11.8, 6.6], "steel_md"), box([7.6, 11.8, 3.6], [8.4, 12.6, 4.4], "copper"),
            box([6.2, 12.6, 3], [9.8, 14.4, 4.4], "haze_dk"), box([6.6, 12.9, 4.4], [9.4, 14.1, 4.8], "hazard")]
    els += [box([3, 17.2, 8.8], [13, 18.2, 9.8], "haze_dk")] + [box([x, 16.7, 9], [x + 0.5, 17.2, 9.5], "steel_dk") for x in (4, 11.5)]
    return els


def radar_track():
    """A tracking radar: the turntable, the fork with its elevation bearings, a deep dish of rings with its feed on
    three struts, the transmitter and counterweights behind, a sighting camera on one arm."""
    cy, els = 9.5, disc(0, 1.2, 5.4, "haze_dk") + disc(1.2, 2, 4.2, "steel_dk")
    els += [box([1.4, 2, 7], [14.6, 3.6, 11], "haze")]
    for x in (0.9, 13.3):
        els += [box([x, 3.6, 7.4], [x + 1.8, 10.6, 10.6], "haze"), box([x + 0.2, 10.6, 7.8], [x + 1.6, 11.4, 10.2], "haze_dk")]
    for x in (0.4, 14.9):
        els += [box([x, 8.6, 8.2], [x + 0.7, 10.4, 10], "steel")]
    els += [box([2.7, 8.8, 8.4], [13.3, 10.2, 9.8], "steel_dk")]
    # the dish, deeper towards the middle
    els += annulus(8, cy, 4.6, 5.8, 6.4, 0.7, "haze_dk") + annulus(8, cy, 5.5, 6.4, 5.9, 1.9, "haze_lt")
    els += annulus(8, cy, 6.2, 7, 4.2, 1.9, "haze_lt") + cyl(8, cy, 6.8, 7.6, 2.5, "haze_lt")
    els += cyl(8, cy, 6.4, 6.8, 0.9, "steel_dk")
    # the feed horn and its struts
    els += cyl(8, cy, 1, 2.4, 1, "haze_dk") + cyl(8, cy, 2.4, 2.9, 0.65, "copper")
    for f, t, axis, angle in (([7.75, cy + 2.2, -0.4], [8.25, cy + 2.7, 6.8], "x", -45),
                              ([5.3, cy - 0.25, -0.4], [5.8, cy + 0.25, 6.8], "y", -45),
                              ([10.2, cy - 0.25, -0.4], [10.7, cy + 0.25, 6.8], "y", 45)):
        els.append(box(f, t, "steel_dk", rot(angle, axis, f, t)))
    # behind: the transmitter with its cooling slats, waveguide, two counterweights
    els += [box([4.8, 6.6, 7.6], [11.2, 12.4, 12], "haze"), box([5.4, 7.2, 12], [10.6, 11.8, 12.7], "louver"),
            box([7.3, 12.4, 8], [8.7, 13.2, 11], "copper"), box([7.3, 13.2, 7], [8.7, 14, 8.6], "copper")]
    els += [box([x, 5.2, 11.2], [x + 2, 7, 13.4], "steel_dk") for x in (3.2, 10.8)]
    # camera on the east arm
    els += [box([13.4, 11.4, 6], [15.8, 13.4, 10.4], "haze_dk"), box([13.9, 11.8, 5.4], [15.3, 13, 6], "glass")]
    els += [box([5.4, 0.3, 2.5], [10.6, 1, 2.75], "hazard"), box([7, 2.2, 11.4], [9, 3.4, 12.4], "black")]
    return els


def radar_warner():
    """A warning receiver: a mast with a junction box, four arms with a round spiral antenna each, looking four ways,
    an omnidirectional dome on top."""
    els = disc(0, 0.9, 3.4, "haze_dk") + disc(0.9, 6.6, 0.9, "haze") + [box([6, 1.4, 5.8], [10, 4.2, 7.1], "haze_lt")]
    els += [box([7.4, 2.4, 5.5], [8.6, 3.4, 5.8], "hazard"), box([9, 0.9, 6.4], [9.7, 1.4, 7.1], "black")]
    els += [box([6.4, 6.6, 6.4], [9.6, 9.8, 9.6], "haze_dk")]
    antenna = [
        ([7.4, 7.6, 4.8], [8.6, 8.8, 6.4], "steel_md"),
        # the pod, an octagon of two crossed slabs
        ([5.4, 6.6, 3.6], [10.6, 9.8, 4.8], "haze_lt"), ([6.4, 5.6, 3.6], [9.6, 6.6, 4.8], "haze_lt"),
        ([6.4, 9.8, 3.6], [9.6, 10.8, 4.8], "haze_lt"),
        # its dark face and the spiral on it
        ([6, 6.7, 3.4], [10, 9.7, 3.6], "black"), ([6.6, 6.2, 3.4], [9.4, 6.7, 3.6], "black"),
        ([6.6, 9.7, 3.4], [9.4, 10.2, 3.6], "black"),
        ([6.6, 9.1, 3.2], [9.4, 9.5, 3.4], "brass"), ([9, 6.9, 3.2], [9.4, 9.1, 3.4], "brass"),
        ([6.6, 6.9, 3.2], [9, 7.3, 3.4], "brass"), ([6.6, 7.3, 3.2], [7, 8.5, 3.4], "brass"),
        ([7, 8.1, 3.2], [8.4, 8.5, 3.4], "brass"),
    ]
    for f, t, c in antenna:
        g, u = list(f), list(t)
        for _ in range(4):
            els.append(box(g, u, c))
            g, u = [16 - u[2], g[1], g[0]], [16 - g[2], u[1], u[0]]
    els += disc(9.8, 11.4, 0.8, "steel_md") + disc(11.4, 12, 2.4, "steel_dk") + disc(12, 14, 2, "haze_lt")
    els += disc(14, 14.8, 1.2, "haze_lt") + [box([7.7, 14.8, 7.7], [8.3, 16, 8.3], "steel")]
    return els


def monitor():
    """A flat screen on the wall at z=0: a deep bezel under a hood, the glass sunk in it."""
    els = [box([0.5, 0.5, 0], [15.5, 15.5, 2.5], "steel_dk"), box([1.5, 1.5, 2.5], [14.5, 14.5, 3], "black"),
           box([0.5, 14.5, 2.5], [15.5, 15.5, 3.5], "body"), box([0.5, 0.5, 2.5], [15.5, 1.5, 3.5], "body"),
           box([0.5, 1.5, 2.5], [1.5, 14.5, 3.5], "body"), box([14.5, 1.5, 2.5], [15.5, 14.5, 3.5], "body"),
           box([0.5, 15.5, 0], [15.5, 16, 5], "steel_dk")]
    for x in (0.7, 14.7):
        els += [box([x, y, 3.5], [x + 0.6, y + 0.6, 3.75], "steel") for y in (0.7, 14.7)]
    return els


def tablet():
    """A rugged tablet lying on its back: rubber corners, a sunk screen, keys along the near edge, a stub aerial."""
    els = [box([1, 7, 2.5], [15, 8.4, 13.5], "body"), box([2, 8.4, 3.5], [14, 8.6, 11.3], "optic"),
           box([1, 8.4, 2.5], [15, 8.9, 3.5], "steel_dk"), box([1, 8.4, 11.3], [15, 8.9, 13.5], "steel_dk"),
           box([1, 8.4, 3.5], [2, 8.9, 11.3], "steel_dk"), box([14, 8.4, 3.5], [15, 8.9, 11.3], "steel_dk"),
           box([12.6, 7.2, 0.8], [13.8, 8.4, 2], "rubber"), box([3, 6.6, 4], [13, 7, 12], "rubber")]
    for x in (0.5, 13.3):
        els += [box([x, 6.7, z], [x + 2.2, 9.2, z + 2.2], "rubber") for z in (2, 11.8)]
    els += [box([x, 8.9, 11.9], [x + 1.2, 9.2, 12.9], c) for x, c in ((3.6, "steel"), (5.4, "steel"), (7.2, "steel"), (9, "green"), (10.8, "red"))]
    # a coast seen from above, the own vehicle and two marks; each layer a little higher, none shares a plane
    for x0, z0, x1, z1, y, c in ((2.4, 3.9, 6.4, 10.9, 8.64, "tpk_green"), (6.4, 3.9, 8.4, 6.9, 8.64, "tpk_green"), (6.4, 9.4, 7.4, 10.9, 8.64, "tpk_green"),
                                 (11.6, 7.9, 13.6, 10.9, 8.64, "tpk_green"), (3.4, 4.9, 5.4, 7.9, 8.68, "khaki"),
                                 (7.7, 7.4, 8.3, 8.4, 8.72, "white"), (10.2, 5, 10.9, 5.7, 8.72, "red"), (11.9, 9, 12.6, 9.7, 8.72, "yellow")):
        els.append(box([x0, 8.6, z0], [x1, y, z1], c))
    return els


def torpedo_cover():
    return cyl(8, 8, -16.5, -16.3, 4.6, "red")


def missile_spike():
    """Spike LR2: 130 mm, 1.2 m, a thick blunt seeker dome without a probe, four wings aft of the middle and four
    tail fins turned 45 degrees to them."""
    els = [box([7.5, 7.5, -1.5], [8.5, 8.5, -1.1], "glass")]
    els += cyl(8, 8, -1.1, 0, 0.85, "black") + cyl(8, 8, 0, 2.5, 1.15, "black")
    els += cyl(8, 8, 2.5, TAIL - 0.5, 1.05, "steel")
    els += wings(9, 11.2, 5.6, 0.25, "steel_dk")
    els += wings(15, 17, 4.2, 0.22, "steel_dk", (0, 90))
    els += cyl(8, 8, TAIL - 0.5, TAIL, 0.8, "dark")
    return els


def missile_spike_er():
    """Spike ER2: the LR2 shape at 170 mm and 1.67 m, its tail where the flame starts."""
    els = [box([7.4, 7.4, -8.9], [8.6, 8.6, -8.4], "glass")]
    els += cyl(8, 8, -8.4, -6.9, 1.1, "black") + cyl(8, 8, -6.9, -3.6, 1.5, "black")
    els += cyl(8, 8, -3.6, TAIL - 0.5, 1.37, "steel")
    els += wings(6.3, 9.4, 7.3, 0.3, "steel_dk")
    els += wings(14.3, 17, 5.5, 0.28, "steel_dk", (0, 90))
    els += cyl(8, 8, TAIL - 0.5, TAIL, 1.05, "dark")
    return els


def sight():
    """The gunner's sight on the wall at z=0: periscope head, one eyepiece, a brow pad, a readout and two grips."""
    els = [
        # wall plate with bolts
        box([4, 2, 0], [12, 13, 1], "steel_dk"),
        # housing, the periscope head above it, the foot below
        box([4.5, 6, 1], [11.5, 12, 5], "olive"),
        box([5.5, 12, 0], [10.5, 14, 4], "olive2"), box([6.5, 12.5, 4], [9.5, 13.5, 4.3], "glass"),
        box([6, 2, 1], [10, 6, 4], "olive2"), box([7, 1, 1.5], [9, 2, 3.5], "steel_md"),
        # eyepiece for the left eye
        box([5, 8, 5], [8, 11, 7], "steel_md"), box([4.5, 7.5, 7], [8.5, 11.5, 8.5], "rubber"),
        box([5.5, 8.5, 8.5], [7.5, 10.5, 8.7], "glass"),
        # brow pad
        box([4.5, 11.5, 5], [5.5, 12.5, 8], "steel_dk"), box([10.5, 11.5, 5], [11.5, 12.5, 8], "steel_dk"),
        box([4.5, 11.8, 8], [11.5, 13.2, 9.4], "black"),
        # readout and its buttons
        box([9, 8.5, 5], [11.5, 11, 5.6], "black"), box([9.3, 9, 5.6], [11.2, 10.6, 5.8], "screen"),
        box([9, 7, 5], [9.6, 7.6, 5.6], "red"), box([10, 7, 5], [10.6, 7.6, 5.6], "green"),
        box([11, 7, 5], [11.6, 7.6, 5.6], "yellow"),
        # yoke, grips, triggers
        box([3.5, 4, 4], [12.5, 5, 5], "steel_md"),
        box([2.5, 2.5, 5], [4, 7, 7.5], "rubber"), box([12, 2.5, 5], [13.5, 7, 7.5], "rubber"),
        box([2.8, 7, 5.5], [3.7, 7.6, 6.5], "brass"), box([12.3, 7, 5.5], [13.2, 7.6, 6.5], "red"),
        box([4, 4, 5], [4.6, 5, 6], "steel_dk"), box([11.4, 4, 5], [12, 5, 6], "steel_dk"),
        # cable back into the wall
        box([11.5, 9, 2], [12.8, 9.8, 2.8], "wire"), box([12, 3, 2], [12.8, 9, 2.8], "wire"),
        box([11.6, 2, 1], [13.2, 3, 3.2], "brass"),
    ]
    for x in (4.4, 10.8):
        for y in (2.4, 11.8):
            els.append(box([x, y, 1], [x + 0.8, y + 0.8, 1.4], "steel"))
    return els


# Reactive armour items and belt boxes.
def layered(layers, w=14, d=10, bolts=True, lugs=False):
    """Plates one on another from the bottom, the explosive drawn in a little; bolts on the lid."""
    x0, z0 = 8 - w / 2, 8 - d / 2
    y = 8 - sum(h for _, h in layers) / 2
    els = []
    for colour, h in layers:
        inset = 0.5 if colour in ("he", "he_dk") else 0
        els.append(box([x0 + inset, y, z0 + inset], [x0 + w - inset, y + h, z0 + d - inset], colour))
        y += h
    if bolts:
        els += [box([x - 0.5, y, z - 0.5], [x + 0.5, y + 0.6, z + 0.5], "steel")
                for x in (x0 + 2, x0 + w - 2) for z in (z0 + 2, z0 + d - 2)]
    return els


def era_cutter():
    els = [box([1, 5, 3], [15, 8, 13], "olive"), box([1, 8, 3], [15, 9.5, 4], "olive2"), box([1, 8, 12], [15, 9.5, 13], "olive2")]
    for x in (1.9, 5.3, 8.7, 12.1):
        els += [box([x, 8, 4.5], [x + 2, 9.4, 11.5], "copper"), box([x + 0.5, 9.4, 4.5], [x + 1.5, 10.2, 11.5], "he"),
                box([x + 0.4, 6, 2.5], [x + 1.6, 7.4, 3], "he")]
    return els


def era_volley():
    els = []
    for k in range(3):  # three leaning containers, stepped
        y, z = 3 + k * 3.4, 8.5 - k * 3
        els += [box([1, y, z], [15, y + 2, z + 5], "olive"), box([1.5, y + 2, z + 0.5], [14.5, y + 2.6, z + 4.5], "he"),
                box([1, y + 2.6, z], [15, y + 3.4, z + 5], "olive2")]
    return els


def era_element():
    """A brick in its case, bolted by the tabs at its ends."""
    els = [box([3, 5, 3], [13, 9, 13], "olive"), box([4, 9, 4], [12, 10.2, 12], "olive2")]
    for x0, x1 in ((0.5, 3), (13, 15.5)):
        els += [box([x0, 5, 5], [x1, 6, 11], "steel_dk"),
                box([(x0 + x1) / 2 - 0.6, 6, 7.4], [(x0 + x1) / 2 + 0.6, 7, 8.6], "steel")]
    return els


def era_mount():
    els = [box([3, 6, 2], [13, 8.5, 14], "steel_md"), box([4, 8.5, 3], [12, 9.5, 5], "steel_dk"),
           box([4, 8.5, 11], [12, 9.5, 13], "steel_dk")]
    for x0, x1 in ((0.5, 3), (13, 15.5)):
        els.append(box([x0, 6, 4], [x1, 7.5, 12], "steel_dk"))
        els += [box([(x0 + x1) / 2 - 0.6, 7.5, z], [(x0 + x1) / 2 + 0.6, 8.4, z + 1.2], "steel") for z in (5, 9.8)]
    return els


def explosive_mix():
    """A heap of granules."""
    els = []
    for y, side in enumerate((5, 4, 2)):
        off = 8 - side * 2.4 / 2
        for x in range(side):
            for z in range(side):
                h = (x * 5 + y * 3 + z * 7) % 4
                els.append(box([off + x * 2.4, 4 + y * 2, off + z * 2.4],
                               [off + x * 2.4 + 2.4, 6 + y * 2 + (h - 1) * 0.35, off + z * 2.4 + 2.4],
                               ("he", "he", "he_dk", "grey_dk")[h]))
    return els


def ammo_can(w, d, h, mark, round_size, length):
    """A shut belt box, the first rounds of the belt hanging out of its end."""
    x0, x1, z0, z1, y0 = 7 - w / 2, 7 + w / 2, 8 - d / 2, 8 + d / 2, 8 - (h + 3) / 2
    top = y0 + h
    els = [box([x0, y0, z0], [x1, top, z1], "olive"),
           box([x0 - 0.4, top, z0 - 0.4], [x1 + 0.4, top + 1.4, z1 + 0.4], "olive2"),
           box([x0 + 2, top + 1.4, 7.4], [x0 + 3, top + 2.4, 8.6], "steel_dk"),
           box([x1 - 3, top + 1.4, 7.4], [x1 - 2, top + 2.4, 8.6], "steel_dk"),
           box([x0 + 2, top + 2.4, 7.4], [x1 - 2, top + 3.2, 8.6], "steel_dk"),
           box([x1 + 0.4, top - 1.6, 7], [x1 + 1, top + 1, 9], "steel_md"),
           box([x0 + 1, y0 + h * 0.4, z0 - 0.2], [x1 - 1, y0 + h * 0.4 + 2, z0], mark)]
    for k in range(3):
        y = top - 2.6 - k * (round_size + 0.6)
        z = z0 + 0.8
        els += [box([x1, y, z], [x1 + round_size, y + round_size, z + length], "brass"),
                box([x1 + 0.2, y + 0.2, z - 1.6], [x1 + round_size - 0.2, y + round_size - 0.2, z], "copper"),
                box([x1 + round_size, y + 0.2, z + length * 0.45], [x1 + round_size + 0.3, y + round_size - 0.2, z + length * 0.7], "steel_dk")]
    return els


ERA_ITEMS = {
    "era_cell_plates": lambda: layered([("olive2", 1.4), ("he", 1.2), ("olive", 1.4)]),
    "era_cell_heavy": lambda: layered([("olive2", 1.4), ("he", 1.8), ("olive", 4)]),
    "era_cell_dual": lambda: layered([("olive", 2.8), ("he", 1.4), ("olive2", 0.8), ("he", 1.2), ("olive", 2.8)]),
    "era_cell_cutter": era_cutter,
    "era_cell_volley": era_volley,
    "era_element": era_element,
    "era_mount": era_mount,
    "armor_plate": lambda: layered([("steel_md", 2.6)]),
    "explosive_sheet": lambda: layered([("he", 1.6)], bolts=False),
    "incomplete_era_cell": lambda: layered([("olive2", 1.6), ("he", 1.8)], bolts=False),
    "explosive_mix": explosive_mix,
    "belt_box_7_62": lambda: ammo_can(10, 6, 8, "yellow", 1.3, 4),
    "belt_box_12_7": lambda: ammo_can(12, 8, 10, "red", 2, 6),
    "creative_belt_box": lambda: ammo_can(12, 8, 10, "pink", 2, 6),
}


# Parts the optics, guns and missiles are made of.
def lens():
    """A lens in its brass mount, seen along z."""
    return cyl(8, 8, 6.4, 9.6, 5.6, "steel_dk") + cyl(8, 8, 5.8, 6.4, 5, "brass") + cyl(8, 8, 9.6, 10.2, 5, "brass") \
        + cyl(8, 8, 5.4, 5.8, 4, "optic") + cyl(8, 8, 10.2, 10.6, 4, "optic")


def thermal_matrix(done=True):
    els = [box([2, 6, 2], [14, 7, 14], "tow_green"), box([4, 7, 4], [12, 8, 12], "brass")]
    if done:
        els += [box([5, 8, 5], [11, 9, 11], "steel_dk"), box([5.6, 9, 5.6], [10.4, 9.4, 10.4], "blue")]
        for z in (4.4, 6.8, 9.2):
            els += [box([x, 7, z], [x + 1, 7.7, z + 1.2], "steel") for x in (2.4, 12.6)]
    return els


def gun_barrel(done=True):
    if not done:
        return cyl(8, 8, 1, 15, 2, "steel_md")
    return cyl(8, 8, 1, 5, 2, "steel_dk") + cyl(8, 8, 5, 12.5, 1.3, "steel_md") + cyl(8, 8, 12.5, 15, 1.8, "steel_dk") \
        + cyl(8, 8, 15, 15.3, 0.8, "black")


def gun_receiver():
    return [box([5.5, 5.5, 1.5], [10.5, 9.5, 14.5], "steel_dk"), box([6, 9.5, 3], [10, 10.7, 12], "steel_md"),
            box([10.5, 7, 5], [11.1, 9, 9.5], "black"), box([4, 7.4, 9], [5.5, 8.4, 10], "steel"),
            box([6.8, 2.5, 11], [9.2, 5.5, 13], "black"), box([7.4, 4.2, 8], [8.6, 5.5, 8.6], "steel"),
            box([7, 6.6, 0.6], [9, 8.6, 1.5], "steel_md")]


def cartridges(length, r, tip, step, count, done=True):
    """A row of cartridges on their links."""
    els, z0 = [], 8 - length / 2
    for i in range(count):
        x = 8 + (i - (count - 1) / 2) * step
        els += cyl(x, 8, z0, z0 + length * 0.68, r, "brass")
        if done:
            els += cyl(x, 8, z0 + length * 0.68, z0 + length, r * 0.6, tip)
    if done:
        x0, x1 = 8 - (count - 1) / 2 * step, 8 + (count - 1) / 2 * step
        els.append(box([x0, 8 - r - 0.5, z0 + length * 0.3], [x1, 8 - r, z0 + length * 0.45], "steel_dk"))
    return els


def atgm_warhead():
    """A shaped charge: the case, its copper cone sunk in the front, the standoff probe."""
    return cyl(8, 8, 2, 11, 4, "olive") + cyl(8, 8, 11, 12, 4.3, "steel_dk") + cyl(8, 8, 12, 12.4, 3.4, "copper") \
        + cyl(8, 8, 12.4, 15, 0.7, "steel") + cyl(8, 8, 4, 5, 4.2, "yellow")


def atgm_motor():
    return cyl(8, 8, 4, 14, 3.8, "steel_md") + cyl(8, 8, 14, 14.8, 3.2, "steel_dk") + cyl(8, 8, 2.6, 4, 2.2, "steel_dk") \
        + cyl(8, 8, 1.2, 2.6, 3, "copper") + cyl(8, 8, 1, 1.2, 2, "black") + cyl(8, 8, 10, 11, 4, "he")


def atgm_guidance():
    els = [box([3, 5, 3], [13, 6, 13], "tow_green"), box([4, 6, 4], [8, 8.4, 8], "black"), box([9, 6, 4], [12, 9.6, 7], "brass"),
           box([4, 6, 9.4], [6.2, 8, 12], "copper"), box([7, 6, 9.4], [12, 7.2, 12], "steel_dk")]
    return els + [box([x, 7.2, 10.2], [x + 0.8, 7.7, 11.2], c) for x, c in ((7.6, "red"), (9.1, "green"), (10.6, "yellow"))]


PART_ITEMS = {
    "optical_lens": lens,
    "thermal_matrix": thermal_matrix,
    "incomplete_thermal_matrix": lambda: thermal_matrix(False),
    "gun_barrel": gun_barrel,
    "incomplete_gun_barrel": lambda: gun_barrel(False),
    "gun_receiver": gun_receiver,
    "cartridges_7_62": lambda: cartridges(10, 0.9, "copper", 2.2, 5),
    "cartridges_12_7": lambda: cartridges(14, 1.5, "steel_dk", 3.6, 3),
    "incomplete_cartridges": lambda: cartridges(12, 1.2, "copper", 3, 4, False),
    "atgm_warhead": atgm_warhead,
    "atgm_motor": atgm_motor,
    "atgm_guidance": atgm_guidance,
    "torpedo_head_straight": lambda: torpedo_head("brass"),
    "torpedo_head_acoustic": lambda: torpedo_head("rubber"),
    "torpedo_fuse_contact": lambda: torpedo_fuse("contact"),
    "torpedo_fuse_magnetic": lambda: torpedo_fuse("magnetic"),
    "torpedo_fuse_remote": lambda: torpedo_fuse("remote"),
    "torpedo_charge": lambda: torpedo_section("red"),
    "torpedo_fuel": lambda: torpedo_section("blue"),
    "torpedo_engine_gas": lambda: torpedo_engine("he"),
    "torpedo_engine_electric": lambda: torpedo_engine("cyan"),
}


def tpk(h, z1, body, tag, handle=True, window=True):
    """TPK container at 1:1 width/length ratio squeezed into 16 px: tube, caps, rail, tag ring."""
    els = cyl(8, 8, 1.5, z1 - 1, h, body)
    els += cyl(8, 8, 0.4, 1.5, h * 1.05, "dark") + cyl(8, 8, z1 - 1, z1, h * 1.12, "dark")
    els += cyl(8, 8, 5, 5.7, h * 1.08, tag) + cyl(8, 8, 10, 10.7, h * 1.08, tag)
    els.append(box([8 - 0.5, 8 + h, 3], [8 + 0.5, 8 + h + 0.5, z1 - 3], "steel_dk"))
    if handle:
        els.append(box([8 - 0.5, 8 - h - 0.5, 6.5], [8 + 0.5, 8 - h, 9.5], "grey_dk"))
    if window:
        els.append(box([8 - 0.8, 8 - 0.5, z1 - 0.05], [8 + 0.8, 8 + 0.5, z1 + 0.2], "glass"))
    return els


def tpk_kornet():
    return tpk(1.55, 16, "tpk_green", "olive2")


def tpk_konkurs():
    return tpk(1.4, 15, "khaki", "khaki_dk", window=False)


def tpk_spike():
    return tpk(1.35, 16, "spike", "dark")


def tpk_spike_er():
    return tpk(1.75, 16, "spike", "dark")


def tpk_spike_direct():
    """The direct-attack round: the same container with yellow rings instead of dark ones."""
    return tpk(1.35, 16, "spike", "yellow")


def tpk_spike_er_direct():
    return tpk(1.75, 16, "spike", "yellow")


def tpk_tow2a():
    return tpk(1.45, 16, "tow_green", "sand")



def mount_base():
    """The ring bolted to the hull."""
    els = [box([2, 0, 1], [14, 3, 15], "steel_dk"), box([1, 0, 2], [2, 3, 14], "steel_dk"), box([14, 0, 2], [15, 3, 14], "steel_dk")]
    for x, z in ((3, 2), (12, 2), (3, 13), (12, 13), (7.5, 1.2), (7.5, 13.8)):
        els.append(box([x, 3, z], [x + 1, 3.4, z + 1], "steel_md"))
    return els


def mount_turret():
    """Turns on the ring: the table, two cheeks with trunnion caps, the yaw drive behind."""
    return [
        box([3, 3, 3], [13, 4.6, 13], "olive"),
        box([2.6, 4.6, 5.5], [4.4, 10.5, 10.5], "olive2"), box([11.6, 4.6, 5.5], [13.4, 10.5, 10.5], "olive2"),
        box([2, 6.6, 6.6], [2.6, 9.4, 9.4], "steel_md"), box([13.4, 6.6, 6.6], [14, 9.4, 9.4], "steel_md"),
        box([5.4, 4.6, 10.4], [10.6, 6.8, 12.6], "steel_dk"),
    ]


def mount_cradle():
    """Lifts in the cheeks: the trunnion shaft through the block's centre and the bed on it, looking north."""
    return [
        box([4.4, 7, 7], [11.6, 9, 9], "steel_md"),
        box([5.6, 6.4, 4.6], [10.4, 7, 9.8], "olive"), box([5.6, 9, 4.6], [10.4, 9.6, 9.8], "olive"),
        box([7.2, 7.4, 3.4], [8.8, 8.6, 7], "steel_dk"),
    ]


def mount_feet():
    """Under a mount that only lifts: a plate on two rails."""
    return [box([3, 0, 2], [5.5, 3, 14], "steel_dk"), box([10.5, 0, 2], [13, 3, 14], "steel_dk"), box([5.5, 1, 6], [10.5, 3, 10], "steel_md")]


def full_mount():
    return mount_base() + mount_turret() + mount_cradle()


def vertical_mount():
    return mount_feet() + mount_turret() + mount_cradle()


DISPLAY_TPK = {
    "gui": {"rotation": [25, 215, 0], "translation": [0, 0, 0], "scale": [0.85, 0.85, 0.85]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [70, 0, 0], "translation": [0, 2, 1], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [70, 0, 0], "translation": [0, 3, 2], "scale": [0.55, 0.55, 0.55]},
}
DISPLAY_BLOCK = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.42, 0.42, 0.42]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
}


# Seen from the eyepiece side (+Z).
DISPLAY_SIGHT = {k: dict(v, rotation=[30, 45, 0], scale=[0.65, 0.65, 0.65]) if k == "gui" else v
                 for k, v in DISPLAY_BLOCK.items()}


DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
}
# A small thing seen as a block item is: from above a corner.
DISPLAY_ITEM = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.72, 0.72, 0.72]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.4, 0.4, 0.4]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.7, 0.7, 0.7]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.45, 0.45, 0.45]},
}
DISPLAY_FLAT = {
    "gui": {"rotation": [90, 0, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [90, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.6, 0.6, 0.6]},
    "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 2], "scale": [0.6, 0.6, 0.6]},
}
DISPLAY_BINO = {
    "gui": {"rotation": [25, 215, 0], "translation": [0, 0, 0], "scale": [0.85, 0.85, 0.85]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.6, 0.6, 0.6]},
    "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 2], "scale": [0.6, 0.6, 0.6]},
}
DISPLAY_TABLET = {
    "gui": {"rotation": [55, 0, 0], "translation": [0, 1, 0], "scale": [1, 1, 1]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [90, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [20, 0, 0], "translation": [0, 3, 1], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [35, 0, 0], "translation": [0, 3.5, 1], "scale": [0.7, 0.7, 0.7]},
}


def display(scale):
    return {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [scale] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [scale * 0.8] * 3},
        "fixed": {"rotation": [0, 90, 0], "translation": [0, 0, 0], "scale": [scale] * 3},
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [scale] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [scale * 0.8] * 3},
    }


DISPLAY_LONG, DISPLAY_TUBE = display(0.5), display(0.28)

MODELS = {
    "item/binoculars": (binoculars, DISPLAY_BINO),
    "item/optics_adjuster": (adjuster, DISPLAY),
    "item/optics_connector": (connector, DISPLAY),
    "item/luacuit_cable": (cable, DISPLAY),
    "item/tablet": (tablet, DISPLAY_TABLET),
    "item/tool/binoculars": (binoculars, None),
    "item/tool/binoculars_wheel": (binoculars_wheel, None),
    "item/tool/optics_adjuster": (adjuster, None),
    "item/tool/optics_adjuster_dial": (adjuster_dial, None),
    "item/tool/optics_connector": (connector, None),
    "item/tool/optics_connector_jaw_l": (lambda: connector_jaw(-1), None),
    "item/tool/optics_connector_jaw_r": (lambda: connector_jaw(1), None),
    "entity/atgm_missile": (missile_kornet, None),
    "entity/atgm_missile_kornet": (missile_kornet, None),
    "entity/atgm_missile_konkurs": (missile_konkurs, None),
    "entity/atgm_missile_ataka": (missile_ataka, None),
    "entity/atgm_missile_tow2a": (missile_tow2a, None),
    "entity/atgm_missile_spike": (missile_spike, None),
    "entity/atgm_missile_spike_er": (missile_spike_er, None),
    "item/atgm_9m133": (tpk_kornet, DISPLAY_TPK),
    "item/atgm_9m113m": (tpk_konkurs, DISPLAY_TPK),
    "item/atgm_9m120": (item_ataka, DISPLAY_TPK),
    "item/atgm_bgm71e": (tpk_tow2a, DISPLAY_TPK),
    "item/atgm_spike": (tpk_spike, DISPLAY_TPK),
    "item/atgm_spike_er": (tpk_spike_er, DISPLAY_TPK),
    "item/atgm_spike_direct": (tpk_spike_direct, DISPLAY_TPK),
    "item/atgm_spike_er_direct": (tpk_spike_er_direct, DISPLAY_TPK),
    "entity/atgm_missile_torpedo_straight": (torpedo_straight, None),
    "entity/atgm_missile_torpedo_acoustic": (torpedo_acoustic, None),
    "item/torpedo_straight": (torpedo_straight, DISPLAY_LONG),
    "item/torpedo_acoustic": (torpedo_acoustic, DISPLAY_LONG),
    "entity/atgm_missile_torpedo_modular": (torpedo_modular, None),
    "entity/atgm_missile_torpedo_modular_acoustic": (torpedo_modular_acoustic, None),
    "item/torpedo_modular": (torpedo_modular, DISPLAY_LONG),
    "item/torpedo_modular_acoustic": (torpedo_modular_acoustic, DISPLAY_LONG),
    "block/torpedo_tube": (torpedo_tube, DISPLAY_TUBE),
    "block/torpedo_tube_loaded": (lambda: torpedo_tube() + torpedo_cover(), DISPLAY_TUBE),
    "block/sonar": (sonar, DISPLAY_SIGHT),
    "block/radar_search": (radar_search, None),
    "block/radar_search_antenna": (radar_search_antenna, None),
    "block/radar_search_whole": (lambda: radar_search() + radar_search_antenna(), DISPLAY_SIGHT),
    "block/radar_track": (radar_track, DISPLAY_SIGHT),
    "block/radar_warner": (radar_warner, DISPLAY_SIGHT),
    "block/monitor": (monitor, DISPLAY_SIGHT),
    "block/sight": (sight, DISPLAY_SIGHT),
    "block/full_mount": (full_mount, DISPLAY),
    "block/vertical_mount": (vertical_mount, DISPLAY),
    "block/mount_base": (mount_base, None),
    "block/mount_feet": (mount_feet, None),
    "block/mount_turret": (mount_turret, None),
    "block/mount_cradle": (mount_cradle, None),
}
for _name, _shape in (ERA_ITEMS | PART_ITEMS).items():
    MODELS[f"item/{_name}"] = (_shape, DISPLAY_ITEM)
# Items drawn by ToolItemRenderer: their own model only carries the display transforms.
ANIMATED = ("item/binoculars", "item/optics_adjuster", "item/optics_connector")
for _kind in SINGLES:
    MODELS[f"block/atgm_tube_{_kind}"] = (lambda k=_kind: single_tube(k), DISPLAY_BLOCK)
    MODELS[f"block/atgm_tube_{_kind}_loaded"] = (lambda k=_kind: single_tube(k) + single_cover(k), DISPLAY_BLOCK)
EXTRA = {
    "item/torpedo_tube": {"parent": "modernarsenal:block/torpedo_tube_loaded"},
    "item/sonar": {"parent": "modernarsenal:block/sonar"},
    "item/radar_search": {"parent": "modernarsenal:block/radar_search_whole"},
    "item/radar_track": {"parent": "modernarsenal:block/radar_track"},
    "item/radar_warner": {"parent": "modernarsenal:block/radar_warner"},
    "item/monitor": {"parent": "modernarsenal:block/monitor"},
    "item/sight": {"parent": "modernarsenal:block/sight"},
    "item/full_mount": {"parent": "modernarsenal:block/full_mount"},
    "item/vertical_mount": {"parent": "modernarsenal:block/vertical_mount"},
}
def facing_parts(entries):
    """A multipart blockstate: each (model, extra condition) turned to every facing."""
    parts = []
    for model, when in entries:
        for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            apply = {"model": f"modernarsenal:block/{model}"}
            if y:
                apply["y"] = y
            parts.append({"when": {"facing": d, **when}, "apply": apply})
    return {"multipart": parts}


BLOCKSTATES = {
    "full_mount": {"variants": {"": {"model": "modernarsenal:block/full_mount"}}},
    "vertical_mount": {"variants": {"": {"model": "modernarsenal:block/vertical_mount"}}},
} | {k: {"variants": {f"facing={d}": {"model": f"modernarsenal:block/{k}"} | ({"y": y} if y else {})
                      for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}} for k in ("sight", "sonar", "radar_search", "radar_track", "radar_warner", "monitor")
} | {f"atgm_tube_{k}": facing_parts([(f"atgm_tube_{k}", {"ammo": "0"}), (f"atgm_tube_{k}_loaded", {"ammo": "1"})])
     for k in SINGLES}


# Item models another one stands in for, by a property of the stack (AtgmClient).
OVERRIDES = {"item/torpedo_modular": [
    {"predicate": {"modernarsenal:acoustic": 1}, "model": "modernarsenal:item/torpedo_modular_acoustic"}]}

FACES = ("north", "south", "west", "east", "up", "down")


def corners(e, d):
    """Face corners as the texture sees them: top left, top right, bottom right, bottom left."""
    (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
    return {
        "north": ((x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)),
        "south": ((x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)),
        "west": ((x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)),
        "east": ((x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)),
        "up": ((x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)),
        "down": ((x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)),
    }[d]


def face_size(e, d):
    s = [e["to"][i] - e["from"][i] for i in range(3)]
    w, h = {"north": (s[0], s[1]), "south": (s[0], s[1]), "west": (s[2], s[1]), "east": (s[2], s[1]),
            "up": (s[0], s[2]), "down": (s[0], s[2])}[d]
    return max(1, round(w)), max(1, round(h))


def paint(c, w, h):
    """One face, 1 texel per model unit: material grain plus a lit and a shaded edge."""
    base, kind = PALETTE[c], KIND.get(c, "glow")
    im = Image.new("RGBA", (w, h))
    for y in range(h):
        for x in range(w):
            d = 0
            if kind == "paint":
                d = {0: 4, 2: -3}.get((x + y) % 4, 0)
            elif kind == "louver":
                d = -38 if y % 2 else 12
            elif kind == "hazard":
                d = -190 if (x + y) // 2 % 2 else 0
            elif kind == "metal":
                d = 7 if y % 3 == 0 else -5 if y % 3 == 2 else 0
            elif kind == "rubber":
                d = -8 if y % 2 else 3
            elif kind == "braid":
                d = 10 if (x + y) % 2 else -9
            elif kind == "glass":
                d = 80 if (x + y == 1 and w > 2) else 34 if x + y < (w + h) / 2 - 1 else -6
            if kind in ("paint", "metal") and w >= 4 and h >= 4:
                d += 14 if y == 0 else -16 if y == h - 1 else 0
                if w >= 8 and h >= 8 and x in (1, w - 2) and y in (1, h - 2):
                    d -= 30
            im.putpixel((x, y), tuple(max(0, min(255, v + d)) for v in base) + (255,))
    return im


def atlas(els):
    """Packs one painted rectangle per distinct (colour, width, height) into a square texture."""
    keys = sorted({(e["_c"],) + face_size(e, d) for e in els for d in FACES}, key=lambda k: (-k[2], -k[1], k[0]))
    size = 32
    while True:
        spots, x, y, row = {}, 0, 0, 0
        for k in keys:
            _, w, h = k
            if x + w > size:
                x, y, row = 0, y + row, 0
            spots[k] = (x, y)
            x, row = x + w, max(row, h)
        if y + row <= size:
            break
        size *= 2
    tex = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for k, at in spots.items():
        tex.paste(paint(*k), at)
    return tex, spots


# Models drawn together: their faces must not share a plane with each other either.
ASSEMBLIES = [
    ["item/tool/binoculars", "item/tool/binoculars_wheel"],
    ["item/tool/optics_adjuster", "item/tool/optics_adjuster_dial"],
    ["item/tool/optics_connector", "item/tool/optics_connector_jaw_l", "item/tool/optics_connector_jaw_r"],
    ["block/radar_search", "block/radar_search_antenna"],
] + [[f"entity/atgm_missile_{k}"] for k in ("kornet", "konkurs", "tow2a", "ataka", "spike", "spike_er", "torpedo_straight", "torpedo_acoustic",
                                                "torpedo_modular", "torpedo_modular_acoustic")]


def built():
    """Every model's boxes, moved apart where faces would flicker."""
    models = {name: fn() for name, (fn, _) in MODELS.items()}
    for group in ASSEMBLIES:
        zfight.separate([e for name in group for e in models[name]])
    for els in models.values():
        zfight.separate(els)
    models["entity/atgm_missile"] = models["entity/atgm_missile_kornet"]
    return models


def write_models():
    os.makedirs(os.path.join(ASSETS, "textures/item/gen"), exist_ok=True)
    models = built()
    for name, (_, disp) in MODELS.items():
        els = models[name]
        texture = name.split("/", 1)[1].replace("/", "_")
        tex = f"modernarsenal:item/gen/{texture}"
        data = {}
        if name in ANIMATED:
            data["parent"] = "builtin/entity"
        else:
            image, spots = atlas(els)
            image.save(os.path.join(ASSETS, f"textures/item/gen/{texture}.png"))
            k = 16 / image.width
            out = []
            for e in els:
                faces = {}
                for d in FACES:
                    w, h = face_size(e, d)
                    x, y = spots[(e["_c"], w, h)]
                    faces[d] = {"uv": [x * k, y * k, (x + w) * k, (y + h) * k], "texture": "#0"}
                out.append({key: v for key, v in e.items() if key != "_c"} | {"faces": faces})
            data = {"textures": {"0": tex, "particle": tex}, "elements": out}
            stretch = STRETCH.get(name.removesuffix("_loaded")) or STRETCH.get(name.removeprefix("block/atgm_tube_").removesuffix("_loaded"))
            if stretch:
                data["transform"] = {"origin": "center", "scale": [1, 1, stretch]}
        if disp:
            data["display"] = disp
            data["gui_light"] = "side"
        if name in OVERRIDES:
            data["overrides"] = OVERRIDES[name]
        path = os.path.join(ASSETS, f"models/{name}.json")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
    for name, data in (EXTRA | {f"item/atgm_tube_{k}": {"parent": f"modernarsenal:block/atgm_tube_{k}_loaded"} for k in SINGLES}).items():
        with open(os.path.join(ASSETS, f"models/{name}.json"), "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
    for name, data in BLOCKSTATES.items():
        with open(os.path.join(ASSETS, f"blockstates/{name}.json"), "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)


def preview(els, size=420, yaw_deg=225, pitch_deg=-28, span=24):
    """Textured orthographic view with a depth buffer."""
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    light = {"up": 1.0, "down": 0.55, "north": 0.85, "south": 0.85, "east": 0.68, "west": 0.68}

    def project(p, r):
        x, y, z = p
        if r:
            o = r["origin"]
            a = math.radians(r["angle"])
            v = [x - o[0], y - o[1], z - o[2]]
            i, j = {"x": (1, 2), "y": (2, 0), "z": (0, 1)}[r["axis"]]
            v[i], v[j] = v[i] * math.cos(a) - v[j] * math.sin(a), v[i] * math.sin(a) + v[j] * math.cos(a)
            x, y, z = o[0] + v[0], o[1] + v[1], o[2] + v[2]
        x, y, z = x - 8, y - 8, z - 8
        xr, zr = x * math.cos(yaw) - z * math.sin(yaw), x * math.sin(yaw) + z * math.cos(yaw)
        return xr, y * math.cos(pitch) - zr * math.sin(pitch), y * math.sin(pitch) + zr * math.cos(pitch)

    s = size / span
    im = Image.new("RGB", (size, size), (206, 214, 222))
    px, depth = im.load(), [1e9] * (size * size)
    for e in els:
        for d in FACES:
            a, b, _, dd = (project(p, e.get("rotation")) for p in corners(e, d))
            a, b, dd = [(size / 2 + p[0] * s, size / 2 - p[1] * s, p[2]) for p in (a, b, dd)]
            ux, uy, vx, vy = b[0] - a[0], b[1] - a[1], dd[0] - a[0], dd[1] - a[1]
            det = ux * vy - uy * vx
            if abs(det) < 1e-6:
                continue
            w, h = face_size(e, d)
            tex = paint(e["_c"], w, h).load()
            xs, ys = (a[0], b[0], dd[0], b[0] + vx), (a[1], b[1], dd[1], b[1] + vy)
            for y in range(max(0, int(min(ys))), min(size, int(max(ys)) + 1)):
                for x in range(max(0, int(min(xs))), min(size, int(max(xs)) + 1)):
                    rx, ry = x + 0.5 - a[0], y + 0.5 - a[1]
                    u, v = (rx * vy - ry * vx) / det, (ux * ry - uy * rx) / det
                    if 0 <= u < 1 and 0 <= v < 1:
                        z = a[2] + (b[2] - a[2]) * u + (dd[2] - a[2]) * v
                        if z < depth[y * size + x]:
                            depth[y * size + x] = z
                            px[x, y] = tuple(int(c * light[d]) for c in tex[int(u * w), int(v * h)][:3])
    return im


def sheet(path):
    shots = [
        single_tube("kornet"), single_tube("tow2a") + single_cover("tow2a"), binoculars() + binoculars_wheel(), adjuster() + adjuster_dial(),
        connector() + connector_jaw(-1) + connector_jaw(1), cable(), tpk_kornet(), missile_kornet(),
    ]
    views = [200, 40, 215, 40, 40, 20, 215, 225]
    im = Image.new("RGB", (420 * 4, 420 * 2), (206, 214, 222))
    for i, (els, yaw) in enumerate(zip(shots, views)):
        im.paste(preview(els, yaw_deg=yaw, span=38 if i < 2 else 24), ((i % 4) * 420, (i // 4) * 420))
    im.save(path)
    singles = Image.new("RGB", (420 * len(SINGLES), 420 * 2), (206, 214, 222))
    for i, kind in enumerate(SINGLES):
        singles.paste(preview(single_tube(kind) + single_cover(kind), yaw_deg=40, span=46), (i * 420, 0))
        singles.paste(preview(single_tube(kind), yaw_deg=140, span=46), (i * 420, 420))
    singles.save(os.path.join(os.path.dirname(path), "tubes.png"))
    items = Image.new("RGB", (300 * 5, 300 * 3), (139, 139, 139))
    for i, shape in enumerate(ERA_ITEMS.values()):
        items.paste(preview(shape(), size=300, yaw_deg=315, pitch_deg=-30, span=22), (i % 5 * 300, i // 5 * 300))
    items.save(os.path.join(os.path.dirname(path), "era_items.png"))
    items = Image.new("RGB", (300 * 4, 300 * 3), (139, 139, 139))
    for i, shape in enumerate(PART_ITEMS.values()):
        items.paste(preview(shape(), size=300, yaw_deg=225, pitch_deg=-30, span=22), (i % 4 * 300, i // 4 * 300))
    items.save(os.path.join(os.path.dirname(path), "parts.png"))
    views = Image.new("RGB", (600 * 3, 600), (206, 214, 222))
    for i, yaw in enumerate((215, 145, 270)):
        views.paste(preview(sight(), size=600, yaw_deg=yaw, span=19), (i * 600, 0))
    views.save(os.path.join(os.path.dirname(path), "sight.png"))
    views = Image.new("RGB", (600 * 2, 600), (206, 214, 222))
    for i, shape in enumerate((full_mount, vertical_mount)):
        views.paste(preview(shape(), size=600, yaw_deg=215, span=22), (i * 600, 0))
    views.save(os.path.join(os.path.dirname(path), "mounts.png"))


if __name__ == "__main__":
    write_models()
    if "--preview" in sys.argv:
        out = os.path.join(ROOT, "renders/items")
        os.makedirs(out, exist_ok=True)
        sheet(os.path.join(out, "all.png"))
    print("ok")
