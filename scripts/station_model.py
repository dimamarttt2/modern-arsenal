"""The 12.7 mm remote weapon station, drawn from photographs of real ones; no other model is used.

Writes assets/modernarsenal/gun_models/station_12_7.json. Millimetres, x right, y up, z back, origin on the trunnion.
Parts with `when` show only with that fitting. Usage: python scripts/station_model.py
"""
import json
import math
from pathlib import Path

import numpy as np

V = lambda *a: np.array(a, float)


def mesh(verts, faces, color):
    return {"color": color, "closed": True, "vertices": [[round(float(c), 1) for c in v] for v in verts], "faces": faces}


def outward(verts, faces):
    """Winds each face away from the centre of a convex body."""
    c = np.mean(verts, 0)
    out = []
    for f in faces:
        p = [np.asarray(verts[i]) for i in f]
        n = np.cross(p[1] - p[0], p[2] - p[0])
        out.append(list(f) if np.dot(n, np.mean(p, 0) - c) >= 0 else list(f)[::-1])
    return out


def turn(part, deg, about, axis=0):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    i, j = [(1, 2), (2, 0), (0, 1)][axis]
    for v in part["vertices"]:
        p, q = v[i] - about[i], v[j] - about[j]
        v[i], v[j] = round(about[i] + c * p - s * q, 1), round(about[j] + s * p + c * q, 1)
    return part


def slab(poly, axis, lo, hi, color, ch=10):
    """A convex outline (two coordinates, in the order of the other axes) extruded along `axis`, both rims chamfered."""
    poly = [np.array(p, float) for p in poly]
    if sum(a[0] * b[1] - a[1] * b[0] for a, b in zip(poly, poly[1:] + poly[:1])) < 0:
        poly = poly[::-1]
    n = len(poly)
    inner = []
    for k in range(n):
        a, b, c = poly[k - 1], poly[k], poly[(k + 1) % n]
        e, f = (b - a) / np.linalg.norm(b - a), (c - b) / np.linalg.norm(c - b)
        ne, nf = V(-e[1], e[0]), V(-f[1], f[0])
        inner.append(b + (ne + nf) * ch / (1 + np.dot(ne, nf)))
    others = [i for i in range(3) if i != axis]

    def at(p, t):
        v = [0, 0, 0]; v[axis] = t; v[others[0]], v[others[1]] = p
        return V(*v)
    lo, hi = min(lo, hi), max(lo, hi)
    c = min(ch, (hi - lo) / 2.5)
    rings = [[at(p, lo) for p in inner], [at(p, lo + c) for p in poly], [at(p, hi - c) for p in poly], [at(p, hi) for p in inner]]
    verts = [v for r in rings for v in r]
    faces = [[r * n + k, r * n + (k + 1) % n, (r + 1) * n + (k + 1) % n, (r + 1) * n + k] for r in range(3) for k in range(n)]
    for r in (0, 3):
        faces += [[r * n, r * n + k, r * n + min(k + 1, n - 1)] if k + 1 >= n - 0 else [r * n, r * n + k, r * n + k + 1] for k in range(1, n - 1)] if n != 4 else [[r * n + k for k in range(4)]]
    return mesh(verts, outward(verts, faces), color)


def box(x, y, z, color, ch=10, cut=0):
    """A box; `cut` slants the four edges along x."""
    a, b, c, d = y[0], y[1], z[0], z[1]
    if cut:
        poly = [(a + cut, c), (b - cut, c), (b, c + cut), (b, d - cut), (b - cut, d), (a + cut, d), (a, d - cut), (a, c + cut)]
    else:
        poly = [(a, c), (b, c), (b, d), (a, d)]
    return slab(poly, 0, x[0], x[1], color, ch)


def lathe(profile, centre, color, axis=2, sides=16, arc=None, loop=False):
    """(position along axis, radius) points turned about the axis; `loop` closes the profile (a tube), `arc` = (from, to) degrees."""
    e = [i for i in range(3) if i != axis]
    full = arc is None
    a0, a1 = (0, 360) if full else arc
    m = sides if full else sides + 1
    verts, idx = [], []
    for t, r in profile:
        row = []
        for k in range(m):
            if r < 1e-6 and k: row.append(row[0]); continue
            w = math.radians(a0 + (a1 - a0) * (k + (.5 if full else 0)) / sides)
            v = V(*centre); v[axis] += t; v[e[0]] += r * math.sin(w); v[e[1]] += r * math.cos(w)
            row.append(len(verts)); verts.append(v)
        idx.append(row)
    faces = []
    rows = list(zip(idx, idx[1:])) + ([(idx[-1], idx[0])] if loop else [])
    for p, q in rows:
        for k in range(sides):
            j = (k + 1) % m
            f = [p[k], p[j], q[j], q[k]]
            f = [v for i, v in enumerate(f) if v not in f[:i]]
            if len(f) > 2: faces.append(f)
    if not full and loop:
        for col in (0, m - 1):
            r = [row[col] for row in idx]
            faces += [[r[0], r[k], r[k + 1]] for k in range(1, len(r) - 1)]
    # the winding follows the profile; a solid's volume says which way it goes
    # measured from the axis at the open end, where the missing cap adds nothing
    ref = V(*centre); ref[axis] += next((t for t, r in (profile[0], profile[-1]) if r > 1e-6), profile[0][0])
    vol = sum(np.dot(verts[f[0]] - ref, np.cross(verts[f[i]] - ref, verts[f[i + 1]] - ref)) for f in faces for i in range(1, len(f) - 1))
    if not full: # caps may disagree with the walls: wind each by its neighbours
        faces = consistent(faces)
        vol = sum(np.dot(verts[f[0]], np.cross(verts[f[i]], verts[f[i + 1]])) for f in faces for i in range(1, len(f) - 1))
    if vol < 0: faces = [f[::-1] for f in faces]
    return mesh(verts, faces, color)


def consistent(faces):
    edges = {}
    for i, f in enumerate(faces):
        for a, b in zip(f, f[1:] + f[:1]): edges.setdefault(frozenset((a, b)), []).append(i)
    done, todo = {0}, [0]
    faces = [list(f) for f in faces]
    while todo:
        i = todo.pop(); f = faces[i]
        for a, b in zip(f, f[1:] + f[:1]):
            for j in edges[frozenset((a, b))]:
                if j in done: continue
                g = faces[j]
                if (a, b) in list(zip(g, g[1:] + g[:1])): faces[j] = g[::-1]
                done.add(j); todo.append(j)
    return faces


def tube(z0, z1, r, wall, centre, color, axis=2, sides=16, ch=6, floor=None):
    """An open tube with a bottom at `floor`: a lens hood. z0 is the open end."""
    d = 1 if z1 > z0 else -1
    f = floor if floor is not None else z0 + d * wall * 2
    return lathe([(f, 0), (f, r - wall), (z0, r - wall), (z0, r - ch), (z0 + d * ch, r), (z1 - d * ch, r), (z1, r - ch), (z1, 0)],
                 centre, color, axis, sides)


def bolt(p, axis, side, color="dark", r=9, h=7):
    return lathe([(0, r), (side * h, r * .8), (side * h, 0)], p, color, axis, 6) | {"_bolt": 1}


def hose(points, r, color, sides=6):
    """A cable through the points, its corners mitred."""
    pts = [np.array(p, float) for p in points]
    verts, faces = [], []
    for i, p in enumerate(pts):
        a = pts[i] - pts[i - 1] if i else pts[1] - pts[0]
        b = pts[i + 1] - pts[i] if i + 1 < len(pts) else a
        d = a / np.linalg.norm(a) + b / np.linalg.norm(b); d /= np.linalg.norm(d)
        # the ring is carried on from the last one, so the cable does not twist
        u = np.cross(d, V(0.31, 0.95, 0.07)) if i == 0 else u - d * np.dot(u, d)
        u /= np.linalg.norm(u); w = np.cross(d, u)
        for k in range(sides):
            t = 2 * math.pi * k / sides
            verts.append(p + r * (u * math.cos(t) + w * math.sin(t)))
    for i in range(len(pts) - 1):
        for k in range(sides):
            j = (k + 1) % sides
            faces.append([i * sides + k, i * sides + j, (i + 1) * sides + j, (i + 1) * sides + k])
    for i in (0, len(pts) - 1):
        faces += [[i * sides, i * sides + k, i * sides + k + 1] for k in range(1, sides - 1)]
    faces = consistent(faces)
    vol = sum(np.dot(verts[f[0]], np.cross(verts[f[i]], verts[f[i + 1]])) for f in faces for i in range(1, len(f) - 1))
    if vol < 0: faces = [f[::-1] for f in faces]
    return mesh(verts, faces, color)


def smooth(points, n=4):
    """Catmull-Rom through the points."""
    p = [2 * V(*points[0]) - V(*points[1])] + [V(*q) for q in points] + [2 * V(*points[-1]) - V(*points[-2])]
    out = []
    for i in range(1, len(p) - 2):
        for k in range(n):
            t = k / n
            out.append(.5 * (2 * p[i] + (p[i + 1] - p[i - 1]) * t + (2 * p[i - 1] - 5 * p[i] + 4 * p[i + 1] - p[i + 2]) * t * t
                             + (3 * p[i] - p[i - 1] - 3 * p[i + 1] + p[i + 2]) * t ** 3))
    return out + [p[-2]]


def m2():
    """M2HB, trunnion at the front of the receiver."""
    p = [box((-47, 47), (-78, 60), (-150, 430), "gunmetal", 7),
         box((-43, 43), (60, 84), (-135, 210), "gunmetal", 9),
         box((-36, 36), (60, 74), (215, 420), "gunmetal", 6),
         box((-52, 52), (-84, 66), (430, 456), "dark", 6),
         box((-20, 20), (-40, 20), (456, 500), "dark", 8),
         box((-54, -47), (-6, 46), (-70, 60), "black", 3),
         box((47, 60), (-30, 6), (20, 330), "dark", 4),
         lathe([(0, 12), (46, 12), (52, 8), (52, 0)], (58, -12, 60), "steel", 0, 8),
         box((-26, 26), (84, 92), (-120, -40), "dark", 3),
         box((-10, 10), (74, 104), (330, 352), "dark", 3),
         lathe([(-150, 0), (-150, 43), (-162, 46), (-186, 46), (-192, 40), (-330, 38), (-342, 34), (-342, 0)], (0, 0, 0), "gunmetal", 2, 12),
         lathe([(-342, 31), (-420, 27), (-1215, 19.5), (-1215, 0)], (0, 0, 0), "barrel", 2, 12) ,
         lathe([(-1200, 0), (-1200, 24), (-1240, 25), (-1330, 31), (-1330, 15), (-1300, 12), (-1300, 0)], (0, 0, 0), "dark", 2, 12),
         box((-7, 7), (24, 62), (-420, -404), "dark", 3)]
    for z in (-215, -255, -295):
        for a in range(4):
            c = math.radians(45 + a * 90)
            p.append(lathe([(-9, 0), (-9, 0.1), (-8, 9), (8, 9), (9, 0.1), (9, 0)], (36 * math.cos(c), 36 * math.sin(c), z), "black", 2, 6) | {"_bolt": 1})
    for z in (-110, 20, 150, 280, 400):
        for x in (-1, 1): p.append(bolt((47 * x, -58, z), 0, x, "dark", 7, 4))
    return p


def optics(s):
    """The sight head under the gun, turning with it: thermal imager, day camera, rangefinder. s = side of the day camera."""
    cx = 0
    g = [slab([(-150, -345), (150, -345), (178, -300), (178, -150), (120, -108), (-120, -108), (-178, -150), (-178, -300)], 2, -120, 130, "paint", 14)]
    # thermal imager
    g += [tube(-318, -100, 128, 16, (cx, -232, 0), "paint", sides=18, floor=-250),
          lathe([(-262, 0), (-261, 60), (-254, 108), (-240, 110), (-240, 0)], (cx, -232, 0), "lens", 2, 18),
          lathe([(-270, 110), (-262, 98), (-250, 98), (-250, 112)], (cx, -232, 0), "dark", 2, 18, loop=True),
          lathe([(-385, 130), (-385, 138), (-250, 141), (-250, 129)], (cx, -232, 0), "paint", 2, 10, arc=(-78, 78), loop=True)]
    for a in range(8):
        w = math.radians(22.5 + a * 45); g.append(bolt((cx + 119 * math.sin(w), -232 + 119 * math.cos(w), -318), 2, -1, "dark", 6, 4))
    # day camera
    x = -s * 128
    g += [tube(-262, 40, 58, 10, (x, -82, 0), "paint", sides=14, floor=-222),
          lathe([(-228, 0), (-226, 28), (-220, 47), (-212, 48), (-212, 0)], (x, -82, 0), "lens", 2, 14),
          lathe([(-318, 59), (-318, 65), (-215, 67), (-215, 58)], (x, -82, 0), "paint", 2, 8, arc=(-80, 80), loop=True),
          lathe([(40, 44), (66, 44), (72, 38), (72, 0)], (x, -82, 0), "dark", 2, 10)]
    # rangefinder: a bevelled head with a wide window
    x = s * 126
    w = [(x - 62, -122), (x + 62, -122), (x + 62, -62), (x + 40, -34), (x - 40, -34), (x - 62, -62)]
    g += [slab(w, 2, -235, 20, "paint", 9),
          slab([(x - 48, -110), (x + 48, -110), (x + 48, -68), (x + 32, -48), (x - 32, -48), (x - 48, -68)], 2, -243, -232, "dark", 2),
          slab([(x - 41, -103), (x + 10, -103), (x + 10, -56), (x - 28, -56), (x - 41, -72)], 2, -247, -240, "lens", 2),
          lathe([(-247, 0), (-246, 12), (-240, 12), (-240, 0)], (x + 30, -84, 0), "lens", 2, 8),
          box((x - 60, x + 60), (-34, -26), (-300, -60), "paint", 3)]
    # cradle: the gun lies in it, the trunnions come out of it
    g += [box((-190, 190), (-112, -84), (-70, 210), "paint", 8),
          box((-74, -54), (-90, -22), (-60, 190), "paint", 6), box((54, 74), (-90, -22), (-60, 190), "paint", 6),
          box((-190, -74), (-60, 42), (30, 120), "paint", 14), box((74, 190), (-60, 42), (30, 120), "paint", 14),
          lathe([(185, 0), (185, 52), (262, 52), (262, 0)], (0, 0, 0), "steel", 0, 14),
          lathe([(-262, 0), (-262, 52), (-185, 52), (-185, 0)], (0, 0, 0), "steel", 0, 14)]
    for z in (-30, 60, 150):
        for k in (-1, 1): g.append(bolt((k * 74, -50, z), 0, k))
    g.append(hose(smooth([(-s * 128, -82, 70), (-s * 128, -90, 130), (-s * 90, -170, 170), (-s * 60, -240, 128)], 3), 11, "black"))
    g.append(hose(smooth([(s * 126, -80, 18), (s * 130, -80, 90), (s * 100, -160, 165), (s * 50, -230, 128)], 3), 11, "black"))
    return g


def yoke(s):
    """Turntable, arms and drives; the elevation drive on side -s, the ammunition on side s."""
    b, m = [], -s
    b += [slab([(-262, -470), (262, -470), (292, -500), (292, -556), (262, -586), (-262, -586), (-292, -556), (-292, -500)], 2, -150, 175, "paint", 16),
          box((-200, 200), (-470, -452), (-120, 150), "paint", 6)]
    # arms: foot, waist and a round head on the trunnion
    head = [(97 * math.cos(math.radians(a)), 97 * math.sin(math.radians(a))) for a in range(-20, 201, 22)]
    outline = [(y, z) for z, y in head]
    arm = [(-500, -140)] + [(y, z) for y, z in sorted(outline, key=lambda q: q[1]) if y > 20] + [(-500, 165)]
    for k in (-1, 1):
        b.append(slab(arm, 0, k * 204, k * 250, "paint", 12))
        for y, z in ((-430, -95), (-430, 110), (-330, 80), (-330, -75)): b.append(bolt((k * 250, y, z), 0, k))
    # elevation drive
    d = lambda pr: [(m * t, r) for t, r in pr]
    b += [lathe(d([(250, 0), (250, 108), (272, 108), (278, 100), (278, 0)]), (0, 0, 0), "paint", 0, 16),
          lathe(d([(276, 0), (276, 86), (418, 86), (432, 72), (432, 0)]), (0, 0, 0), "paint", 0, 16),
          lathe(d([(430, 0), (430, 44), (440, 44), (446, 36), (446, 0)]), (0, 0, 0), "dark", 0, 12),
          box((m * 276, m * 392), (-150, -70), (-46, 46), "paint", 10),
          lathe(d([(-250, 0), (-250, 88), (-268, 88), (-276, 78), (-276, 0)]), (0, 0, 0), "paint", 0, 16)]
    for a in range(8):
        w = math.radians(22.5 + a * 45); b.append(bolt((m * 276, 97 * math.cos(w), 97 * math.sin(w)), 0, m, "dark", 7, 5))
    # electronics under the elevation drive, cables behind
    b += [slab([(-566, -190), (-436, -190), (-410, -160), (-410, 130), (-436, 165), (-566, 165), (-590, 130), (-590, -160)], 0, m * 296, m * 430, "paint", 14),
          box((m * 430, m * 438), (-560, -445), (-140, 110), "paint", 4)]
    for z in (-60, 0, 60): b.append(lathe([(0, 17), (26, 17), (30, 13), (30, 0)] if z == 0 else [(0, 13), (22, 13), (22, 0)],
                       (m * (362 + z * .7), -500 if z == 0 else -470, 163), "dark", 2, 8))
    b += [hose(smooth([(m * 362, -500, 190), (m * 350, -490, 250), (m * 270, -430, 262), (m * 235, -350, 190), (m * 227, -345, 90)], 4), 13, "black"),
          hose(smooth([(m * 404, -470, 183), (m * 400, -420, 232), (m * 372, -250, 190), (m * 350, -150, 60)], 4), 10, "black")]
    for x in (-230, -115, 0, 115, 230):
        b.append(bolt((x, -528, -150), 2, -1))
    # azimuth: ring, column, foot
    b.append(lathe([(-586, 0), (-586, 196), (-602, 204), (-628, 204), (-640, 190), (-640, 0)], (0, 0, 0), "dark", 1, 20))
    return b


def column(high):
    """The column under the azimuth ring and its bolted foot."""
    floor = -1000 if high else -700
    r = 150 if high else 172
    b = [lathe([(-636, 0), (-636, 172), (floor + 34, r), (floor + 34, 0)], (0, 0, 0), "paint", 1, 20),
         lathe([(floor + 36, 0), (floor + 36, 252), (floor + 28, 260), (floor, 260), (floor, 0)], (0, 0, 0), "paint", 1, 20)]
    for a in range(10):
        w = math.radians(a * 36)
        b.append(bolt((226 * math.cos(w), floor + 36, 226 * math.sin(w)), 1, 1, "dark", 12, 9))
    if high:
        for a in range(4):
            rib = slab([(150, floor + 34), (238, floor + 34), (238, floor + 60), (168, -660), (150, -660)], 2, -9, 9, "paint", 4)
            b.append(turn(rib, 45 + a * 90, (0, 0, 0), 1))
    return b


def ammo(s, big):
    """The box on its bracket and the belt over to the feed; both hang on the arm and do not elevate."""
    x0, x1 = (278, 478) if big else (278, 432)
    y0, y1 = (-330, 96) if big else (-170, 70)
    z0, z1 = (-150, 270) if big else (-110, 190)
    b = [box((s * x0, s * x1), (y0, y1 - 62), (z0, z1), "paint", 14, 0),
         box((s * (x0 - 6), s * (x1 + 7)), (y1 - 58, y1), (z0 - 7, z1 + 7), "paint", 16),
         box((s * 250, s * 282), (y0 + 40, y0 + 90), (z0 + 40, z1 - 40), "dark", 6)]
    xm = s * x1
    # pressed frame and cross on the outer side, latches, handle
    h0, h1 = y0 + 34, y1 - 92
    for y in (h0, h1): b.append(box((xm, xm + s * 9), (y - 9, y + 9), (z0 + 34, z1 - 34), "paint", 4))
    for z in (z0 + 34, z1 - 34): b.append(box((xm, xm + s * 9), (h0, h1), (z - 9, z + 9), "paint", 4))
    zc, hc, L = (z0 + z1) / 2, (h0 + h1) / 2, math.hypot(h1 - h0, z1 - z0 - 68) / 2 - 14
    ang = math.degrees(math.atan2(h1 - h0, z1 - z0 - 68))
    for k in (-1, 1): b.append(turn(box((xm, xm + s * 7), (hc - 7, hc + 7), (zc - L, zc + L), "paint", 3), k * ang, (0, hc, zc), 0))
    for z in (z0 + 70, z1 - 70):
        b.append(box((xm + s * 2, xm + s * 16), (y1 - 88, y1 - 34), (z - 13, z + 13), "steel", 4))
    b.append(hose([(xm - s * 50, y1 - 4, zc - 60), (xm - s * 50, y1 + 34, zc - 50), (xm - s * 50, y1 + 34, zc + 50), (xm - s * 50, y1 - 4, zc + 60)], 8, "dark"))
    return b


def belt(s, big, phase):
    """Rounds on links from the box's lid to the feed on the side s, moved on by `phase` of a link."""
    y1 = 96 if big else 70
    path = smooth([(s * 330, y1 - 10, -5), (s * 290, y1 + 62, -5), (s * 200, y1 + 60, -5), (s * 120, 66, -5), (s * 50, 26, -5)], 12)
    d = [0.0]
    for a, c in zip(path, path[1:]): d.append(d[-1] + float(np.linalg.norm(c - a)))
    out, step = [], 27
    for k in range(int(d[-1] // step)):
        i = max(0, min(len(d) - 2, int(np.searchsorted(d, (k + phase) * step)) - 1))
        t = ((k + phase) * step - d[i]) / max(1e-6, d[i + 1] - d[i]); q = path[i] + (path[i + 1] - path[i]) * t
        out.append(lathe([(-72, 0), (-34, 6.5), (-14, 7), (-4, 10.5), (62, 11), (66, 11), (66, 0)], q, "brass", 2, 6))
        out.append(box((q[0] - 12.5, q[0] + 12.5), (q[1] - 12.5, q[1] - 2), (q[2] + 4, q[2] + 40), "dark", 2))
    return out


def shield(s):
    """Plates on standoffs from the arms; the one on the ammunition's side is cut low for the belt."""
    out = []
    for k in (-1, 1):
        low = k == s
        top, back, front = (98, 130, 64) if low else (165, 90, 130)
        poly = [(-395, -250), (-430, -205), (-430, 150), (-395, 185), (40 if low else 60, 185), (top, back), (top, -215), (front, -250)]
        out.append(slab(poly, 0, k * 254, k * 272, "paint", 5))
        for y, z in ((-395, -205), (-395, 140), (-130, -222), (58 if low else 120, -205), (62 if low else 128, 120 if low else 60), (-130, 160)):
            out.append(bolt((k * 272, y, z), 0, k, "dark", 11, 7))
    return out


FRAMES = 3


def when(condition, parts):
    return [dict(p, when=condition) for p in parts]


def model():
    """The camera on the left, the belt from the right; the game mirrors it for the other hand."""
    def clean(parts):
        return [{k: v for k, v in p.items() if k != "_bolt"} for p in parts]
    return {"muzzle": 1330, "parts": clean(m2() + optics(1)),
            "base": clean(yoke(1) + when("low", column(False)) + when("tall", column(True)) + when("shield", shield(1))
                          + when("big_box", ammo(1, True)) + when("small_box", ammo(1, False))),
            "belt": [clean(when("big_box", belt(1, True, f / FRAMES)) + when("small_box", belt(1, False, f / FRAMES)))
                     for f in range(FRAMES)]}


if __name__ == "__main__":
    out = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/gun_models/station_12_7.json"
    out.write_text(json.dumps(model(), separators=(",", ":")), encoding="utf-8")
    print(out.name, out.stat().st_size // 1024, "KB")
