"""Helpers to write a gun model json from boxes, prisms and closed extruded convex polygons."""
import json, math

def b(a, c, color, **k): return {"from": a, "to": c, "color": color, **k}

def p(a, c, color, sides, r, **k): return {"from": a, "to": c, "color": color, "sides": sides, "r": r, **k}

def extrude(poly, axis, a0, a1, color):
    """A closed slab: a convex polygon in the plane across `axis` ('x': (z, y), 'y': (x, z), 'z': (x, y)) from a0 to a1."""
    def at(u, v, w):
        return [w, v, u] if axis == 'x' else [u, w, v] if axis == 'y' else [u, v, w]
    n = len(poly)
    verts = [at(u, v, a0) for u, v in poly] + [at(u, v, a1) for u, v in poly]
    faces = [[i, (i + 1) % n, n + (i + 1) % n, n + i] for i in range(n)]
    faces += [[0, i, i + 1] for i in range(1, n - 1)] + [[n, n + i + 1, n + i] for i in range(1, n - 1)]
    return {"color": color, "vertices": [[round(c, 1) for c in v] for v in verts], "faces": faces}

def arc(cx, cz, r, t0, t1, steps):
    return [(cx + r * math.cos(math.radians(t0 + (t1 - t0) * i / steps)), cz + r * math.sin(math.radians(t0 + (t1 - t0) * i / steps))) for i in range(steps + 1)]

def write(path, muzzle, **groups):
    lines = ['{', f'  "muzzle": {muzzle},']
    names = [g for g in ("parts", "cradle", "base") if groups.get(g)]
    for gi, g in enumerate(names):
        parts = groups[g]
        lines.append(f'  "{g}": [')
        lines += ['    ' + json.dumps(x, separators=(", ", ": ")) + ("," if i + 1 < len(parts) else "") for i, x in enumerate(parts)]
        lines.append('  ],' if gi + 1 < len(names) else '  ]')
    lines.append('}')
    open(path, 'w', encoding='utf-8').write("\n".join(lines) + "\n")
    json.load(open(path))
    print(path, sum(len(groups[g]) for g in names), "parts")
