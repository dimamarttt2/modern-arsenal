import sys, math, itertools, collections
T_DIR = r'C:\.smiles\Документеке\Tools\nbt-replace\nbt-replace'
sys.path[:0] = [T_DIR, T_DIR + r'\modules']
import schem_render as sr
from nbt_replace.core import load_nbt
from nbt_replace.sable import toughness as tg, geometry as gm, model

V, M0, P = 12.0, 14.0, 1.5
BONUS = 1 + (V - 1) * 0.1
HARD = [('copmosite', 5), ('hardsteel', 2), ('boron', 2), ('ceramic', 1.5), ('nickel', 1)]
CRIT = {'synaxis:control_chair': 'crew', 'cbcmoreshells:steel_ammo_rack': 'ammo', 'create:smart_chute': None,
        'cbcmoreshells:ammo_rack': 'ammo'}
CUBE = (list(itertools.product((0, 1), repeat=3)), None)

def sub(a, b): return (a[0]-b[0], a[1]-b[1], a[2]-b[2])
def dot(a, b): return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]
def cross(a, b): return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])

def planes(pts):
    out = []
    for a, b, c in itertools.combinations(pts, 3):
        n = cross(sub(b, a), sub(c, a)); l = math.sqrt(dot(n, n))
        if l < 1e-6: continue
        n = (n[0]/l, n[1]/l, n[2]/l); d = dot(n, a)
        s = [dot(n, p) - d for p in pts]
        if max(s) > 1e-5:
            if min(s) < -1e-5: continue
            n = (-n[0], -n[1], -n[2]); d = -d
        if not any(dot(n, m) > 0.9999 and abs(d-e) < 1e-4 for m, e in out): out.append((n, d))
    return out

def hit(pl, o, r):
    t0, t1, nrm = -1e9, 1e9, None
    for n, d in pl:
        den = dot(n, r); dist = d - dot(n, o)
        if abs(den) < 1e-9:
            if dist < 0: return None
            continue
        t = dist/den
        if den < 0:
            if t > t0: t0, nrm = t, n
        else: t1 = min(t1, t)
    return (t0, nrm) if t0 < t1 - 1e-4 and nrm else None

def load_tank(path):
    root = load_nbt(path)[1]
    gm.fill_anchors(root)
    blocks, failed = [], collections.Counter()
    for i, sl in enumerate(model.bodies(root)):
        bes = {model.be_pos(b): b for b in sl.get('block_entities', [])}
        for name, props, pos, _ in model.iter_blocks(sl):
            be = bes.get(tuple(pos))
            if name.startswith('qmodeling:') or name == 'minecraft:air': continue
            if name.startswith('framedblocks:'): polys = [CUBE]
            else:
                try: polys = sr.shapes(name, props, be, {})[0] or [CUBE]
                except Exception: polys = [CUBE]; failed[name] += 1
            v, kind, mult, mats = tg.toughness(name, props, be)
            label = ' '.join([name] + [str(m) for m in mats])
            h = next((x for k, x in HARD if k in label), 1)
            pls = [planes([gm.to_world(sl, tuple(pos[k]+p[k] for k in range(3))) for p in poly[0]]) for poly in polys]
            era = str((be or {}).get('era_profile', '')) if 'dynamic_protection' in name else ''
            blocks.append(dict(body=i, pos=tuple(pos), name=name, t=v, h=h, pl=pls, era=era, mats=mats,
                               c=gm.to_world(sl, tuple(pos[k]+.5 for k in range(3)))))
    return root, blocks, failed

def shoot(blocks, o, r, comp_h, era=True):
    hits = []
    for b in blocks:
        best = None
        for pl in b['pl']:
            x = hit(pl, o, r)
            if x and (best is None or x[0] < best[0]): best = x
        if best: hits.append((best[0], best[1], b))
    hits.sort(key=lambda x: x[0])
    m, reached, first, used = M0, None, None, 0.0
    for t, n, b in hits:
        first = first or b
        crit = CRIT.get(b['name'])
        if crit and m > 0 and reached is None: reached = crit
        if b['era']:
            if era: m *= 0.75 if 'relikt' in b['era'] else 0.86
            continue
        h = comp_h if any('copmosite' in str(x) for x in b['mats']) else b['h']
        cos = max(0.05, -dot(n, r))
        T = b['t'] if b['t'] is not None else 3.0
        if m > 0:
            if h - P > 1 or m*V*cos*BONUS <= T: m = 0
            else: m -= (max(0, h-P)+1)*T/(V*cos)
            m = max(m, 0)
    return first, m, reached

if __name__ == '__main__':
    root, blocks, failed = load_tank(sys.argv[1])
    arm = [b for b in blocks if b['t'] is not None]
    print('blocks', len(blocks), 'armour', len(arm), 'shape failed', dict(failed))
    print('era', collections.Counter((b['body'], b['era']) for b in blocks if b['era']))
    xs, ys, zs = zip(*[b['c'] for b in blocks])
    cx, cz = (min(xs)+max(xs))/2, (min(zs)+max(zs))/2
    print('size blocks x %.1f y %.1f z %.1f' % (max(xs)-min(xs)+1, max(ys)-min(ys)+1, max(zs)-min(zs)+1))
    for body in sorted({b['body'] for b in blocks}):
        bb = [b['c'] for b in blocks if b['body'] == body]
        print('body', body, 'y', round(min(p[1] for p in bb)-min(ys), 1), round(max(p[1] for p in bb)-min(ys), 1))
    for b in blocks:
        if CRIT.get(b['name']): print('crit', CRIT[b['name']], b['body'], b['pos'], 'h', round(b['c'][1]-min(ys), 1))
    for yaw in (0, 30, -30, 90):
        r = (-math.sin(math.radians(yaw)), 0, -math.cos(math.radians(yaw)))
        side = (math.cos(math.radians(yaw)), 0, -math.sin(math.radians(yaw)))
        for comp_h in (5, 2):
            rows = collections.defaultdict(lambda: [0, 0, 0, 0, 0.0])
            y = min(ys) - .4
            while y < max(ys) + .5:
                u = -6.0
                while u < 6.0:
                    o = (cx + side[0]*u - r[0]*20, y, cz + side[2]*u - r[2]*20)
                    first, m, reached = shoot(blocks, o, r, comp_h)
                    if first:
                        z = rows[round(y - min(ys))]
                        z[0] += 1; z[1] += m > 0; z[2] += reached == 'crew'; z[3] += reached == 'ammo'; z[4] += m
                    u += 0.1
                y += 0.1
            tot = [sum(v[k] for v in rows.values()) for k in range(5)]
            print(f'yaw {yaw} compositeH {comp_h}: rays {tot[0]} through {100*tot[1]/tot[0]:.0f}% crew {100*tot[2]/tot[0]:.0f}% ammo {100*tot[3]/tot[0]:.0f}%')
            for k in sorted(rows):
                v = rows[k]
                print(f'   h{k}: rays {v[0]} through {100*v[1]/v[0]:.0f}% crew {v[2]} ammo {v[3]} mass_left {v[4]/v[0]:.1f}')
