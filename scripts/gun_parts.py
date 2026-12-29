"""Connected parts of each mesh in a gun model json with their bounds, biggest first: gun_parts.py model.json [n]"""
import json, sys, numpy as np
d = json.load(open(sys.argv[1])); N = int(sys.argv[2]) if len(sys.argv) > 2 else 30
print({k: v for k, v in d.items() if not isinstance(v, list)})
for name in ('base', 'cradle', 'parts'):
    for p in d.get(name, []):
        if 'faces' not in p: print(name, 'part', json.dumps(p)); continue
        v = np.array(p['vertices']); f = p['faces']
        key = {}; idx = np.array([key.setdefault(tuple(np.round(x, 0)), i) for i, x in enumerate(v)])
        par = list(range(len(v)))
        def find(a):
            while par[a] != a: par[a] = par[par[a]]; a = par[a]
            return a
        for fa in f:
            for a in fa[1:]: par[find(idx[a])] = find(idx[fa[0]])
        groups = {}
        for fa in f: groups.setdefault(find(idx[fa[0]]), []).append(fa)
        out = []
        for g in groups.values():
            vs = v[sorted({i for fa in g for i in fa})]
            lo, hi = vs.min(0), vs.max(0); out.append((np.prod(hi - lo + 1), len(g), lo.round(), hi.round()))
        out.sort(key=lambda t: -t[0])
        print(name, p['color'], len(f), 'faces', len(out), 'comps')
        for vol, n, lo, hi in out[:N]: print('   ', n, lo.astype(int).tolist(), hi.astype(int).tolist())
