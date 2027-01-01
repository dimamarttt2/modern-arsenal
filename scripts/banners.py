# Animated 162x18 banners of the creative tab sections. `python scripts/banners.py [preview.gif]`
import json
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

W, H, N, FRAMETIME = 162, 18, 48, 2
OUT = Path(__file__).parents[1] / "src/main/resources/assets/modernarsenal/textures/gui/sprites/section"


def rgb(c):
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4))


def put(im, x, y, c, a=255):
    if 0 <= x < W and 0 <= y < H:
        base = im.getpixel((x, y))
        col = rgb(c) if isinstance(c, str) else c
        im.putpixel((x, y), tuple(round(b + (n - b) * a / 255) for b, n in zip(base[:3], col)) + (255,))


def rect(im, x, y, w, h, c, a=255):
    for j in range(h):
        for i in range(w):
            put(im, x + i, y + j, c, a)


def art(im, x, y, rows, pal):
    for j, row in enumerate(rows):
        for i, ch in enumerate(row):
            if ch in pal:
                put(im, x + i, y + j, pal[ch])


def sky(top, bottom):
    im = Image.new("RGBA", (W, H))
    a, b = rgb(top), rgb(bottom)
    for y in range(H):
        for x in range(W):
            im.putpixel((x, y), tuple(round(p + (q - p) * y / (H - 1)) for p, q in zip(a, b)) + (255,))
    return im


def frame_border(im):
    for x in range(W):
        put(im, x, 0, "ffffff", 40)
        put(im, x, H - 1, "000000", 130)
    for y in range(H):
        put(im, 0, y, "ffffff", 30)
        put(im, W - 1, y, "000000", 110)


TANK = [  # side view, gun to the left
    "............hh..........",
    "...........tttttt.......",
    "ggggggggggTTTTTTTTt.....",
    ".........TTTTTTTTTTT....",
    "....hhhhhhhhhhhhhhhhhh..",
    "..hHHHHHHHHHHHHHHHHHHHd.",
    "..dkkkkkkkkkkkkkkkkkkkd.",
    "...kwkwkkwkwkkwkwkkwkk..",
    "....kkkkkkkkkkkkkkkkk...",
]


def tank(im, x, y, pal, wheel=0):
    art(im, x, y, TANK, pal)
    for i in range(5):  # spinning road wheels
        cx = x + 4 + i * 4
        put(im, cx + (0, 1, 1, 0)[wheel % 4], y + 7 + (0, 0, 1, 1)[wheel % 4], "b9b49a")


def burst(im, cx, cy, t, size=6):
    """t 0..1: flash, fireball, smoke."""
    rnd = random.Random(int(cx * 31 + cy))
    for _ in range(46):
        ang, r = rnd.random() * math.tau, rnd.random() ** .5
        x = cx + math.cos(ang) * r * size * (.35 + t)
        y = cy + math.sin(ang) * r * size * (.35 + t) * .7 - t * 3
        col = "fff6c8" if t < .2 else ("ffb02e" if r < .6 else "e2531b") if t < .55 else "5c5650"
        put(im, round(x), round(y), col, 255 if t < .55 else int(230 * (1 - t)))


def optics(f):
    """Night thermal: the gunner's reticle sweeps onto a hot target, the laser ranges it."""
    im = sky("04130c", "0d2a1b")
    for x in range(W):  # horizon
        h = 13 + round(1.2 * math.sin(x / 11) + .8 * math.sin(x / 4.3))
        rect(im, x, h, 1, H - h, "123822")
    cold = {"h": "8fd8a0", "t": "c9f7d2", "T": "a8eeb8", "g": "79c98e", "H": "6cbd84", "d": "3f7d55", "k": "28563a", "w": "4d9466"}
    tank(im, 112, 7, cold)
    rect(im, 132, 11, 3, 2, "f4fff2")  # engine heat
    for x, h in ((8, 6), (13, 8), (19, 5), (146, 7), (153, 5)):  # cold trees
        for i in range(h):
            rect(im, x - i // 3, 14 - h + i, 1 + 2 * (i // 3), 1, "1f5a35")
    for i, x in enumerate((44, 49)):  # warm infantry
        rect(im, x, 10 + i, 2, 2, "e8ffe0")
        rect(im, x, 12 + i, 2, 3 - i, "8fd8a0")
    for x in range(4, W - 4, 6):  # azimuth scale
        rect(im, (x + f // 6) % W, 1, 1, 3 if x % 30 == 4 else 2, "7fc890")
    p = f / N
    ease = lambda t: t * t * (3 - 2 * t)
    cx = round(30 + (123 - 30) * ease(min(p / .4, 1)) - (123 - 30) * ease(max((p - .82) / .18, 0)))
    cy = 10
    col = "d8ffd0"
    for d in range(3, 8):
        for dx, dy in ((d, 0), (-d, 0), (0, d), (0, -d)):
            put(im, cx + dx, cy + dy, col)
    put(im, cx, cy, "ff4b3a")
    if .42 <= p < .82:  # lock brackets close in
        g = max(0, round((.52 - p) * 60))
        x0, x1, y0, y1 = 110 - g, 137 + g, max(1, 5 - g // 2), min(H - 2, 16 + g // 2)
        lock = "ff4b3a" if p > .52 else col
        for x, sx in ((x0, 1), (x1, -1)):
            for y, sy in ((y0, 1), (y1, -1)):
                for i in range(4):
                    put(im, x + sx * i, y, lock)
                    put(im, x, y + sy * min(i, 2), lock)
    if .55 <= p < .62:  # laser pulse
        for x in range(4, cx - 2, 2):
            put(im, x, cy, "ff6a55", 220)
    if .62 <= p < .82:  # range readout
        digits = {"1": ["010", "110", "010", "010", "111"], "2": ["111", "001", "111", "100", "111"],
                  "4": ["101", "101", "111", "001", "001"], "0": ["111", "101", "101", "101", "111"],
                  "m": ["000", "000", "111", "111", "101"]}
        for i, ch in enumerate("1240m"):
            art(im, 84 + i * 4, 5, digits[ch], {"1": "d8ffd0"})
    for y in range((f % 4), H, 4):  # scanlines
        rect(im, 0, y, W, 1, "000000", 45)
    return im


def machine_guns(f):
    """A machine gun on its pintle: flash, tracers, the belt moving, cases falling."""
    im = sky("2b1a12", "5a3418")
    rect(im, 0, 15, W, 3, "2a1c10")
    fire = (f % 24) < 18
    for i, x in enumerate(range(96, 134, 7)):  # sandbags
        rect(im, x, 12, 6, 3, "8a7448")
        rect(im, x, 12, 6, 1, "a8905c")
        if i < 4:
            rect(im, x + 3, 9, 6, 3, "7d693f")
            rect(im, x + 3, 9, 6, 1, "a8905c")
    rect(im, 146, 3, 4, 12, "565b60")   # steel target
    rect(im, 146, 3, 1, 12, "8b9197")
    kick = 1 if fire and f % 2 else 0
    gx, gy = 24 - kick, 6
    rect(im, gx, gy + 1, 20, 5, "3b3f42")     # receiver
    rect(im, gx, gy + 1, 20, 1, "6a7075")
    rect(im, gx - 4, gy + 2, 4, 2, "24272a")  # spade grips
    rect(im, gx - 4, gy + 5, 4, 1, "24272a")
    rect(im, gx + 20, gy + 2, 22, 2, "4a4f53")  # barrel
    for x in range(gx + 22, gx + 34, 2):
        put(im, x, gy + 2, "1c1e20")
    rect(im, gx + 41, gy + 1, 3, 4, "2a2d30")   # muzzle brake
    rect(im, gx + 8, gy + 6, 3, 3, "2a2d30")    # pintle
    rect(im, gx + 5, gy + 9, 9, 1, "24272a")
    rect(im, gx + 6, gy + 6, 8, 3, "4b5531")    # belt box
    for i in range(6):                          # belt feeding in
        x = gx + 4 - i * 3 + (f % 3 if fire else 0)
        y = gy + 5 + round(3.5 * math.sin(i / 5 * math.pi / 1.6))
        rect(im, x, y, 2, 3, "c79a3b")
        put(im, x, y, "f1d27a")
    if fire:
        mx, my = gx + 44, gy + 2
        for dx, dy, c in ((0, 0, "fff6c8"), (1, 0, "fff6c8"), (2, 0, "ffd34d"), (3, 0, "ff9a20"), (0, -1, "ffd34d"),
                          (0, 1, "ffd34d"), (1, -2, "ff9a20"), (1, 3, "ff9a20"), (4, 1, "ff9a20"), (2, 1, "ffd34d")):
            if f % 2 == 0 or abs(dx) < 3:
                put(im, mx + dx, my + dy, c)
    for k in range(4):  # tracers
        born = k * 6
        t = (f - born) % 24
        if born < 18 and t < 10:
            x, y = gx + 46 + t * 9, gy + 2 + t // 4 + k % 2
            if x < 146:
                for i in range(12):
                    put(im, x - i, y, "ffd34d" if i < 4 else "ff6a1f", 255 - i * 20)
            else:  # sparks off the plate
                for dx, dy in ((-2, -2), (-4, 0), (-2, 3), (-6, -3), (-1, 1), (-5, 4)):
                    d = (t - 8) + 1
                    put(im, 146 + dx * d // 2, y + dy * d // 2, "ffd34d" if d < 2 else "ff8a1f")
    for k in range(3):  # ejected cases
        t = (f + k * 8) % 24
        if (f - t) % 24 < 18 and t < 9:
            x, y = gx + 12 - t, gy + 6 + round(t * t / 7)
            rect(im, x, y, 2 if t % 2 else 1, 1 if t % 2 else 2, "e8bd55")
    if not fire:  # smoke off the barrel
        for i in range(6):
            t = (f % 24) - 18
            put(im, gx + 43 + round(math.sin(i + t)), gy - i + 1, "b8aa9a", max(0, 150 - i * 22 - t * 10))
    return im


def puff(im, cx, cy, r, c, a):
    for y in range(int(cy - r) - 1, int(cy + r) + 2):
        for x in range(int(cx - r) - 1, int(cx + r) + 2):
            if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                put(im, x, y, c, a)


SS = 4  # supersampling of the 3D missile


def norm(v):
    length = math.sqrt(sum(c * c for c in v))
    return tuple(c / length for c in v)


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


# camera space: x right, y up, z away from the viewer; the chase view from behind the tail, the nose going right and away
AXIS = norm((.78, .06, .62))
SIDE = norm(cross(AXIS, (0, 1, 0)))
UP = cross(SIDE, AXIS)
DIST = 120
LIGHT = norm((-.2, .85, -.5))


def along(t, r=0.0, ang=0.0):
    """A point t along the missile from its middle, r off the axis at angle ang."""
    c, s = math.cos(ang) * r, math.sin(ang) * r
    return tuple(AXIS[i] * t + UP[i] * c + SIDE[i] * s for i in range(3))


def screen(p, cx, cy):
    k = DIST / (DIST + p[2])
    return cx + p[0] * k, cy - p[1] * k, k


def missile_faces(roll):
    faces = []  # (points, colour)
    sides = 14
    profile = [(-34, 3.0), (-30, 4.0), (-8, 4.0), (-5, 4.0), (17, 4.0), (26, 3.0), (31, 1.4), (33, .5), (39, .5)]
    for (t0, r0), (t1, r1) in zip(profile, profile[1:]):
        colour = "f2c230" if t0 == -8 else "b9c0c7" if t0 >= 31 else "4b5530" if t0 >= 17 else "7f9150"
        for k in range(sides):
            a0, a1 = k / sides * math.tau, (k + 1) / sides * math.tau
            faces.append(([along(t0, r0, a0), along(t1, r1, a0), along(t1, r1, a1), along(t0, r0, a1)], colour))
    faces.append(([along(-34, 3.0, k / sides * math.tau) for k in range(sides)], "2a2d20"))
    faces.append(([along(-34.3, 1.9, k / sides * math.tau) for k in range(sides)], "ffb02e"))
    for k in range(4):  # tail wings and nose canards, spinning with the body
        a = roll + k * math.pi / 2
        faces.append(([along(-20, 3.6, a), along(-31, 11, a), along(-36, 11, a), along(-32, 3.6, a)], "c2c9a6"))
        a += math.pi / 4
        faces.append(([along(16, 3.6, a), along(11, 7.5, a), along(8, 7.5, a), along(9, 3.6, a)], "aab488"))
    return faces


def missile_layer(cx, cy, roll):
    layer = Image.new("RGBA", (W * SS, H * SS))
    d = ImageDraw.Draw(layer)
    faces = sorted(missile_faces(roll), key=lambda f: -sum(p[2] for p in f[0]) / len(f[0]))
    for points, colour in faces:
        u = [points[1][i] - points[0][i] for i in range(3)]
        v = [points[2][i] - points[0][i] for i in range(3)]
        n = cross(u, v)
        lit = .45 + .75 * abs(sum(a * b for a, b in zip(norm(n), LIGHT))) if any(n) else 1
        fill = tuple(min(255, round(c * lit)) for c in rgb(colour)) + (255,)
        d.polygon([(x * SS, y * SS) for x, y, _ in (screen(p, cx, cy) for p in points)], fill=fill)
    small = layer.resize((W, H), Image.BOX)
    alpha = small.getchannel("A")
    solid = alpha.point(lambda a: 255 if a > 90 else 0)
    outline = Image.new("RGBA", (W, H), (14, 18, 12, 0))
    outline.putalpha(solid.filter(ImageFilter.MaxFilter(3)).point(lambda a: a * 3 // 4))
    colour = small.convert("RGB").convert("RGBA")
    colour.putalpha(solid)
    outline.alpha_composite(colour)
    return outline


def atgm(f):
    """The camera flies beside the missile: ground and clouds rush past, the smoke falls away behind."""
    im = sky("1d3f73", "a9c6e0")
    rect(im, 0, 13, W, 5, "6d7a45")
    rect(im, 0, 13, W, 1, "9aa468")
    rnd = random.Random(5)
    for y, speed, length, colour in ((13, 1, 2, "58643a"), (14, 2, 4, "87914f"), (15, 3, 7, "4d5832"), (17, 5, 12, "8c9654")):
        for _ in range(9):  # the ground streaks, faster the nearer
            x = (rnd.randrange(W) - f * speed * W // N) % W
            rect(im, x, y, length, 1 + (y > 14), colour)
    for _ in range(5):  # clouds
        x, y, speed = rnd.randrange(W), rnd.randrange(2, 9), rnd.choice((1, 2))
        x = (x - f * speed * W // N) % (W + 30) - 15
        for dx, r in ((0, 1.6), (3, 2.4), (7, 1.8), (10, 1.1)):
            puff(im, x + dx, y, r, "eaf2fa", 90)
    for _ in range(7):  # speed lines
        x, y = rnd.randrange(W), rnd.randrange(1, 13)
        rect(im, (x - f * 3 * W // N) % W, y, rnd.randrange(8, 18), 1, "ffffff", 60)
    cx, cy = 104, 9 + .8 * math.sin(f / N * math.tau * 2)
    spacing, travel = 4, (f % 6) / 6
    for i in range(40, -1, -1):  # exhaust smoke coming towards the viewer, far puffs first
        back = 40 + (i + travel) * spacing
        p = along(-back)
        if p[2] < -.6 * DIST:
            continue  # behind the camera
        wobble = math.sin((i + travel) * 1.7 - f * math.pi / 8)
        x, y, k = screen((p[0], p[1] + back * .06 + wobble * min(i, 8) * .25, p[2]), cx, cy)
        if x > -12:
            puff(im, x, y, (1.6 + min(i, 12) * .2) * k, "f3efe6" if i % 3 else "d3cec3", max(40, 190 - i * 7))
    for i, (r, colour) in enumerate(((4.6, "ff7a1a"), (3.6, "ffb02e"), (2.4, "fff0a0"), (1.4, "ffffff"))):
        for step in range(8 - i):
            x, y, k = screen(along(-35 - step * (1.9 + .5 * (f % 3))), cx, cy)
            puff(im, x, y, r * k * (1 - step / 10), colour, 235 - step * 20)
    im.alpha_composite(missile_layer(cx, cy, f / N * math.tau * 2))
    return im


def armor(f):
    """A shaped charge meets reactive armour: the brick blows outward, the plate behind holds."""
    im = sky("2a2e33", "4a5058")
    ex = 104  # front face of the bricks
    rect(im, ex + 9, 1, W - ex - 10, 16, "4c5434")   # hull plate
    rect(im, ex + 9, 1, 2, 16, "737d4e")
    for x in range(ex + 16, W - 4, 12):              # bolts
        for y in (3, 14):
            put(im, x, y, "9aa56b")
            put(im, x + 1, y + 1, "2c3020")
    hit, back = 14, 40
    for row, y in enumerate((1, 7, 13)):
        if row == 1 and hit <= f < back:
            continue
        h = 4 if row == 2 else 5
        slide = 0
        if row == 1 and f >= back:
            slide = max(0, 8 - (f - back) * 2)
        rect(im, ex + slide, y, 9, h, "66703f")
        rect(im, ex + slide, y, 9, 1, "8f9b5c")
        rect(im, ex + slide, y, 1, h, "8f9b5c")
        rect(im, ex + slide + 8, y, 1, h, "3a4125")
        put(im, ex + slide + 4, y + 2, "2c3020")
    if f < hit:  # incoming round
        x = ex - 14 - (hit - f) * 7
        rect(im, x, 8, 12, 3, "8a8f96")
        rect(im, x, 8, 12, 1, "c9ced4")
        rect(im, x + 12, 9, 2, 1, "c9ced4")
        for i in range(1, 30):
            put(im, x - i, 9, "ffcf66", max(0, 200 - i * 7))
    elif f < back:
        t = (f - hit) / (back - hit)
        burst(im, ex - 1, 9, t, 13)
        rnd = random.Random(7)
        for _ in range(9):  # plate and fragments fly back
            vx, vy = -rnd.uniform(1.5, 5.5), rnd.uniform(-1.4, 1.4)
            d = f - hit
            x, y = round(ex + vx * d), round(9 + vy * d + d * d * .05)
            rect(im, x, y, 2, 1 + (d % 2), "8f9b5c" if rnd.random() < .6 else "ffb02e")
        put(im, ex + 9, 9, "1a1a16")
        rect(im, ex + 9, 8, 2, 3, "1a1a16")          # scorch on the plate
    return im


def sensors(f):
    """A radar sweeps the coast: the land comes up on the scope behind the beam, aircraft and a ship light as it passes."""
    im = sky("04110f", "0a201b")
    for x in range(0, W, 9):
        rect(im, x, 0, 1, H, "1d433a", 70)
    for y in (4, 13):
        rect(im, 0, y, W, 1, "1d433a", 70)
    cx, cy, turn = 81, 20, f / N * math.tau
    land = lambda x, y: math.sin(x / 13) + .8 * math.sin(y / 4.5 + x / 23) + .4 * math.sin(x / 5.3 - y / 3)
    for y in range(1, H - 1):
        for x in range(1, W - 1):
            dx, dy = x - cx, (y - cy) * 2.6
            age = ((turn - math.atan2(dx, -dy) * 2) % math.tau) / math.tau  # the beam crosses the strip twice as fast
            h = land(x, y)
            colour = "2f6f9c" if h < -.25 else "b9a96a" if h < -.05 else "5c8f3f" if h < .9 else "7d8580"
            put(im, x, y, colour, round(150 - 95 * age))
            if age < .07:
                put(im, x, y, "9dffd8", round(150 * (1 - age / .07)))
    for r in (30, 55, 80):
        for i in range(200):
            a = -math.pi / 2 + math.pi * i / 200
            put(im, round(cx + math.sin(a) * r), round(cy - math.cos(a) * r / 2.6), "35685a", 200)
    shapes = {"air": ((0, -1), (-1, 0), (0, 0), (1, 0), (-2, 1), (2, 1), (0, 1)), "ship": ((-2, 0), (-1, 0), (0, 0), (1, 0), (2, 0), (-1, 1), (0, 1), (1, 1), (0, -1))}
    for kind, x, y, colour in (("air", 34 + f // 6, 6, "ff7a5a"), ("air", 41 + f // 6, 9, "ff7a5a"), ("ship", 122 - f // 12, 10, "ffd34d"), ("air", 142, 5, "6be07a")):
        age = ((turn - math.atan2(x - cx, -(y - cy) * 2.6) * 2) % math.tau) / math.tau
        for dx, dy in shapes[kind]:
            put(im, x + dx, y + dy, colour, round(255 - 130 * age))
    k = 2 + (f // 3) % 4  # the one that is tracked
    for sx in (-1, 1):
        for sy in (-1, 1):
            put(im, 34 + f // 6 + sx * (k + 2), 6 + sy * 4, "ffffff", 220)
    rect(im, cx - 1, 14, 3, 3, "cdf5e6")
    return im


def vehicle(f):
    """What the section holds: a wheel on its mount over bumps, a cable carrying a signal, the adjusting key."""
    im = sky("232c33", "3d4a52")
    for x in range(0, W, 9):  # blueprint grid
        rect(im, x, 0, 1, H, "ffffff", 12)
    ground = lambda x: 16 - round(3 * max(0, math.sin((x + f * 3) / 24 * math.tau)) ** 4)
    for x in range(1, 56):
        rect(im, x, ground(x), 1, H - ground(x), "8b7650")
        if (x + f * 3) % 7 == 0:
            put(im, x, 17, "4a3d28")
    wx, wy = 27, min(ground(x) for x in range(24, 31)) - 5
    for y in range(2, wy):  # spring from the mount to the hub
        x = wx - 2 + (0, 2, 4, 2)[(y - 2) * 4 // max(1, wy - 2) % 4]
        rect(im, x, y, 2, 1, "e05a3a")
    rect(im, wx - 8, 0, 17, 3, "8a9096")
    rect(im, wx - 8, 0, 17, 1, "c3c8cd")
    puff(im, wx, wy, 5.4, "17181a", 255)
    puff(im, wx, wy, 2.6, "a7adb3", 255)
    for k in range(3):
        a = f * .45 + k * math.tau / 3
        put(im, round(wx + math.cos(a) * 2), round(wy + math.sin(a) * 2), "33383d")
    for k in range(8):  # tread
        a = f * .45 + k * math.tau / 8
        put(im, round(wx + math.cos(a) * 5), round(wy + math.sin(a) * 5), "55595f")
    path = [(x, 9 + round(4.5 * math.sin((x - 67) / 56 * math.pi))) for x in range(67, 124)]
    rect(im, 63, 5, 5, 9, "5e646a")   # computer end
    rect(im, 122, 5, 5, 9, "5e646a")  # device end
    for x, y in path:
        rect(im, x, y, 1, 2, "1c2024")
    for k in range(3):
        i = (f * 2 + k * 19) % len(path)
        for j in range(4):
            x, y = path[max(0, i - j)]
            rect(im, x, y, 1, 2, "6fe8ff", 255 - j * 60)
    put(im, 65, 7, "6bff7a" if f % 12 < 6 else "24502a")
    put(im, 124, 7, "6bff7a" if (f + 6) % 12 < 6 else "24502a")
    # the key turns a bolt back and forth
    bx, by, ang = 143, 11, -1.1 + .55 * math.sin(f / N * math.tau * 2)
    for r in range(3, 13):
        x, y = bx + math.cos(ang) * r, by + math.sin(ang) * r
        rect(im, round(x) - 1, round(y) - 1, 2, 2, "d8a93c" if r > 7 else "b9c0c7")
    puff(im, bx, by, 3.6, "c3c8cd", 255)
    puff(im, bx, by, 1.4, "3a4046", 255)
    put(im, bx - round(math.cos(ang) * 3), by - round(math.sin(ang) * 3), "3a4046")
    return im


SCENES = {"optics": optics, "machine_guns": machine_guns, "atgm": atgm, "sensors": sensors, "armor": armor, "vehicle": vehicle}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    frames = {}
    for name, scene in SCENES.items():
        frames[name] = [scene(f) for f in range(N)]
        for im in frames[name]:
            frame_border(im)
        strip = Image.new("RGBA", (W, H * N))
        for i, im in enumerate(frames[name]):
            strip.paste(im, (0, i * H))
        strip.save(OUT / f"{name}.png")
        (OUT / f"{name}.png.mcmeta").write_text(json.dumps({"animation": {"frametime": FRAMETIME, "height": H}}, indent=2) + "\n")
    if len(sys.argv) > 1:
        preview(frames, sys.argv[1])


def preview(frames, path):
    scale, gap = 5, 8
    out = []
    for f in range(N):
        sheet = Image.new("RGB", (W * scale + 2 * gap, len(frames) * (H * scale + gap) + gap), rgb("c6c6c6"))
        for i, (name, list_) in enumerate(frames.items()):
            im = list_[f].resize((W * scale, H * scale), Image.NEAREST)
            sheet.paste(im, (gap, gap + i * (H * scale + gap)))
        out.append(sheet)
    out[0].save(path, save_all=True, append_images=out[1:], duration=FRAMETIME * 50, loop=0)
    stills = Image.new("RGB", (out[0].width * 2 + gap, out[0].height), rgb("8b8b8b"))
    stills.paste(out[16], (0, 0))
    stills.paste(out[34], (out[0].width + gap, 0))
    stills.save(Path(path).with_suffix(".png"))


if __name__ == "__main__":
    main()
