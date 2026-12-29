import sys, math, collections
from armor_rays import *
def frame(root):
    sl = model.bodies(root)[2]
    o = gm.to_world(sl, (0,0,0))
    f = sub(gm.to_world(sl, (0,0,1)), o); l = sub(gm.to_world(sl, (1,0,0)), o)
    return l, f
def ray(l, f, yaw):
    a = math.radians(yaw)
    r = tuple(-(f[k]*math.cos(a) + l[k]*math.sin(a)) for k in range(3))
    side = tuple(l[k]*math.cos(a) - f[k]*math.sin(a) for k in range(3))
    return r, side
def size(root, blocks):
    l, f = frame(root)
    p = [(dot(b['c'], l), b['c'][1], dot(b['c'], f)) for b in blocks]
    return [round(max(q[k] for q in p)-min(q[k] for q in p)+1, 1) for k in range(3)]
S = r'C:\.Games\Minecraft\.PrismLauncher\instances\MertShpiel\minecraft\Sable-Schematics'
for n in ('t-72b3m', 't-72a export vestalis'):
    root, blocks, _ = load_tank(S + '\\' + n + '.nbt')
    l, f = frame(root)
    print(n, 'fwd', [round(v,2) for v in f], 'width/height/length', size(root, blocks), 'bodies', collections.Counter(b['body'] for b in blocks))
    if n != "t-72b3m": continue
    crit = [b for b in blocks if CRIT.get(b['name'])]
    lo = min(dot(b['c'], f) for b in blocks)
    for b in crit: print(' ', CRIT[b['name']], 'from rear', round(dot(b['c'], f)-lo, 1), 'of', size(root, blocks)[2])
    for x in blocks:
        if x['era']: print('  era side', round(dot(x['c'], l)-min(dot(b['c'], l) for b in blocks),1), 'from rear', round(dot(x['c'], f)-lo,1))
    for yaw in (0, 30, -30, 90, -90, 180):
        r, side = ray(l, f, yaw)
        line = f'yaw {yaw:4}'
        for b in crit:
            for comp in (5, 2):
                c_n = ok = 0; cells = 0; front = collections.Counter()
                for i in range(-4, 5):
                    for j in range(-4, 5):
                        c = (b['c'][0]+side[0]*i*.1, b['c'][1]+j*.1, b['c'][2]+side[2]*i*.1)
                        o = (c[0]-r[0]*20, c[1], c[2]-r[2]*20)
                        first, m, reached = shoot(blocks, o, r, comp)
                        c_n += 1; ok += reached is not None
                        for x in blocks:
                            t = min((h[0] for h in (hit(p,o,r) for p in x['pl']) if h), default=None)
                            if t is not None and t < 19.6:
                                cells += 1; front[(x['body'], x['name'].split(':')[1][:22])] += 1
                line += f' | {CRIT[b["name"]]} H{comp}: {100*ok//c_n}% cells {cells/c_n:.1f}'
                if comp == 5 and yaw in (0,30,-30): print('   in front of', CRIT[b['name']], yaw, front.most_common(5))
        print(line)
