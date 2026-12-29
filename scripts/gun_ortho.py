"""Orthographic views of a gun model json (side, front, top) with a 100 mm grid: gun_ortho.py model.json out.png [mm per px]"""
import json, sys, numpy as np
from PIL import Image, ImageDraw
d = json.load(open(sys.argv[1])); out = sys.argv[2]; k = float(sys.argv[3]) if len(sys.argv) > 3 else 2.5
from pathlib import Path
pal = json.load(open(Path(__file__).resolve().parents[1] / 'src/main/resources/assets/modernarsenal/gun_models/palette.json'))['colors']
def col(c):
    c = pal.get(c, c); return tuple(int(c[i:i+2], 16) for i in (1, 3, 5))
tris = []
def boxtris(a, b, c):
    a, b = np.array(a, float), np.array(b, float)
    v = np.array([[(b if i & 1 else a)[0], (b if i & 2 else a)[1], (b if i & 4 else a)[2]] for i in range(8)])
    for f in [(0,2,6,4),(1,5,7,3),(0,4,5,1),(2,3,7,6),(0,1,3,2),(4,6,7,5)]:
        tris.append((v[[f[0],f[1],f[2]]], c)); tris.append((v[[f[0],f[2],f[3]]], c))
def prism(a, b, r, n, c):
    a, b = np.array(a, float), np.array(b, float); ax = (b - a) / np.linalg.norm(b - a)
    u = np.array([0,1,0.]) if abs(ax[1]) < .9 else np.array([1,0,0.]); u -= ax * u.dot(ax); u /= np.linalg.norm(u); w = np.cross(ax, u)
    r0, r1 = r if isinstance(r, list) else (r, r)
    ring = [(u*np.cos(t)+w*np.sin(t)) for t in 2*np.pi*(np.arange(n)+.5)/n]
    for i in range(n):
        j = (i+1) % n; p = [a+ring[i]*r0, a+ring[j]*r0, b+ring[j]*r1, b+ring[i]*r1]
        tris.append((np.array(p[:3]), c)); tris.append((np.array([p[0],p[2],p[3]]), c))
    for i in range(1, n-1):
        tris.append((np.array([a+ring[0]*r0, a+ring[i]*r0, a+ring[i+1]*r0]), c)); tris.append((np.array([b+ring[0]*r1, b+ring[i]*r1, b+ring[i+1]*r1]), c))
for g in ('base', 'cradle', 'parts'):
    for p in d.get(g, []):
        c = col(p['color'])
        if 'faces' in p:
            v = np.array(p['vertices'], float)
            for f in p['faces']:
                tris.append((v[[f[0], f[1], f[2]]], c))
                if len(f) == 4: tris.append((v[[f[0], f[2], f[3]]], c))
        elif 'sides' in p: prism(p['from'], p['to'], p.get('r', 10), p['sides'], c)
        else: boxtris(p['from'], p['to'], c)
allv = np.concatenate([t[0] for t in tris]); lo, hi = allv.min(0) - 60, allv.max(0) + 60
# views: (h axis, h sign, v axis, depth axis, depth sign toward viewer)
views = [('side +x', 2, -1, 0, 1), ('front -z', 0, -1, 2, -1), ('top +y', 0, 1, 1, 1)]
imgs = []
for name, h, hs, dep, ds in views:
    if name.startswith('top'):
        H = lambda p: (p[:, 0]-lo[0])/k; V = lambda p: (p[:, 2]-lo[2])/k; W, Ht = (hi[0]-lo[0])/k, (hi[2]-lo[2])/k
    else:
        H = (lambda p: (hi[2]-p[:, 2])/k) if h == 2 else (lambda p: (hi[0]-p[:, 0])/k)
        V = lambda p: (hi[1]-p[:, 1])/k
        W = (hi[2]-lo[2])/k if h == 2 else (hi[0]-lo[0])/k; Ht = (hi[1]-lo[1])/k
    im = Image.new('RGB', (int(W)+1, int(Ht)+1), (235, 235, 235)); dr = ImageDraw.Draw(im)
    order = sorted(tris, key=lambda t: t[0][:, dep].mean() * ds)
    for t, c in order:
        n = np.cross(t[1]-t[0], t[2]-t[0]); n = n / (np.linalg.norm(n) + 1e-9)
        sh = 0.55 + 0.45 * abs(n[dep]) + 0.1 * n[1]
        dr.polygon(list(zip(H(t), V(t))), fill=tuple(min(255, int(x*sh)) for x in c))
    # grid every 100 mm, labels
    def lines(a0, a1, f, horiz):
        for m in range(int(np.floor(a0/100))*100, int(a1)+1, 100):
            q = f(m)
            if horiz: dr.line([(0, q), (W, q)], fill=(255, 0, 0) if m == 0 else (150, 150, 255), width=1); dr.text((2, q+1), str(m), fill=(200, 0, 0))
            else: dr.line([(q, 0), (q, Ht)], fill=(255, 0, 0) if m == 0 else (150, 150, 255), width=1); dr.text((q+2, 2), str(m), fill=(200, 0, 0))
    if name.startswith('top'):
        lines(lo[0], hi[0], lambda m: (m-lo[0])/k, False); lines(lo[2], hi[2], lambda m: (m-lo[2])/k, True)
    else:
        if h == 2: lines(lo[2], hi[2], lambda m: (hi[2]-m)/k, False)
        else: lines(lo[0], hi[0], lambda m: (hi[0]-m)/k, False)
        lines(lo[1], hi[1], lambda m: (hi[1]-m)/k, True)
    dr.text((W/2, Ht-12), name, fill=(0, 0, 0)); imgs.append(im)
Wt = sum(i.width for i in imgs) + 20; Hm = max(i.height for i in imgs)
sheet = Image.new('RGB', (Wt, Hm), 'white'); x = 0
for i in imgs: sheet.paste(i, (x, 0)); x += i.width + 10
sheet.save(out); print(sheet.size, len(tris))
