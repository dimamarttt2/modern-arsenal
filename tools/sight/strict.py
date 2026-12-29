"""Compares drawn sights with their pictures pixel by pixel, both ways. 'strict.py REQUEST' prints JSON; cli.js calls it."""
import json, math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
from pixels import load, draw

LETTERS = 0.5  # below this the letters are others; right ones give 0.66 and more
NEAR = 2  # px a stroke may stand off


def grow(m, r):
    return np.asarray(Image.fromarray(m.astype('uint8') * 255).filter(ImageFilter.MaxFilter(2 * r + 1))) > 0


def mean(l, r=9):
    s = np.pad(l, ((r + 1, r), (r + 1, r)), mode='edge').cumsum(0).cumsum(1)
    k = 2 * r + 1
    return (s[k:, k:] - s[:-k, k:] - s[k:, :-k] + s[:-k, :-k]) / k ** 2


def rgb(c):
    return [int(c[i:i + 2], 16) for i in (1, 3, 5)]


def ink(a, c, loose=False):
    """Where a picture has strokes of this colour."""
    c = np.array(rgb(c), float)
    if c.max() - c.min() > 140:
        d = c - c.mean()
        return (a * d).sum(2) / (d ** 2).sum() > (0.25 if loose else 0.45)
    if 60 < c.sum() < 700:  # a flat grey or dull area
        return np.abs(a - c).sum(2) < 36
    l = a.sum(2)
    m = mean(l)
    if c.sum() < 380:
        return (l < m * 0.8) | (l < 90) if loose else (l < m * 0.62) & (m > 45)
    return (l > m + (765 - m) * (0.2 if loose else 0.7)) | (l > 700)


def spots(m, least, sx=2, sy=2):
    """Clusters of a mask: [x0, y0, x1, y1, pixels], parts about 2^sx and 2^sy px apart count as one."""
    ys, xs = np.nonzero(m)
    if not len(xs):
        return []
    cells = {}  # pixels by cells, neighbours join
    for x, y in zip(xs.tolist(), ys.tolist()):
        cells.setdefault((x >> sx, y >> sy), []).append((x, y))
    out, todo = [], set(cells)
    while todo:
        stack, own = [todo.pop()], []
        while stack:
            x, y = stack.pop()
            own += cells[x, y]
            for q in ((x + i, y + j) for i in (-1, 0, 1) for j in (-1, 0, 1)):
                if q in todo:
                    todo.remove(q)
                    stack.append(q)
        if len(own) >= least:
            own = np.array(own)
            out.append([*own.min(0).tolist(), *(own.max(0) + 1).tolist(), len(own)])
    return sorted(out, key=lambda s: -s[4])


def alike(a, b):
    """How much two writings look the same when laid over each other, 0..1. Fonts may differ, letters may not."""
    h, w = 32, max(8, round(32 * a.shape[1] / a.shape[0]))
    a, b = [np.asarray(Image.fromarray((m * 255).astype(np.uint8)).resize((w, h), Image.BILINEAR).filter(ImageFilter.GaussianBlur(2.2))).astype(float) for m in (a, b)]
    a, b = a - a.mean(), b - b.mean()
    return float((a * b).sum() / (np.sqrt((a * a).sum() * (b * b).sum()) or 1))


def layers(figures, size):
    """What is seen of every figure: number of the figure on top of each pixel, -1 where nothing is."""
    top = np.full((size[1], size[0]), -1)
    groups = []
    for p in figures:
        if groups and p['k'] != 'text' and groups[-1][0] == (p['e'], p['color'], (2 if p.get('turn') else 1) if p['k'] == 'text' else 0):
            groups[-1][1].append(p)
        else:
            groups.append(((p['e'], p['color'], (2 if p.get('turn') else 1) if p['k'] == 'text' else 0), [p]))
    for n, (_, ps) in enumerate(groups):
        xs, ys = zip(*(q for p in ps for q in reach(p)))
        x0, y0 = max(0, math.floor(min(xs) + size[0] / 2) - 4), max(0, math.floor(min(ys) + 540) - 4)
        x1, y1 = min(size[0], math.ceil(max(xs) + size[0] / 2) + 4), min(size[1], math.ceil(max(ys) + 540) + 4)
        if x0 >= x1 or y0 >= y1:
            continue
        cover = np.asarray(draw([{**p, 'color': '#FFFFFF'} for p in ps], Image.new('RGB', (x1 - x0, y1 - y0)), (size[0] / 2 - x0, 540 - y0)))[..., 0]
        top[y0:y1, x0:x1][cover > 110] = n
    return top, [g[0] for g in groups]


def reach(p):
    if p['k'] == 'poly':
        return p['points']
    if p['k'] == 'ring':
        r = p['r'] + p['w'] / 2
        return [(p['x'] - r, p['y'] - r), (p['x'] + r, p['y'] + r)]
    if p['k'] == 'text':
        w = p['h'] * len(p['s'])
        return [(p['x'] - w, p['y'] - p['h']), (p['x'] + w, p['y'] + p['h'])]
    w = p.get('w', 0)
    return [(min(p['x0'], p['x1']) - w, min(p['y0'], p['y1']) - w), (max(p['x0'], p['x1']) + w, max(p['y0'], p['y1']) + w)]


def turned(m, angle):
    im = Image.fromarray(m.astype('uint8') * 255)
    return np.asarray(im.rotate(-angle, resample=Image.BILINEAR, center=(im.width / 2, im.height / 2))) > 90


def main(request):
    out = []
    for g in request['groups']:
        shots = [np.asarray(load(p['file'])).astype(float) for p in g['pictures']]
        masks = {c: [ink(a, c) for a in shots] for c in g['inks']}
        for k, p in enumerate(g['pictures']):
            a = shots[k]
            size = (a.shape[1], a.shape[0])
            top, groups = layers(p['figures'], size)
            ok = np.zeros(top.shape, bool)
            ok[4:-4, 4:-4] = True
            for x0, y0, x1, y1 in g['hide']:
                ok[max(0, y0 - 4):y1 + 4, max(0, x0 - 4):x1 + 4] = False
            cx, res = size[0] / 2, {'extra': [], 'missing': [], 'texts': []}
            place = lambda s: [s[0] - cx, s[1] - 540, s[2] - cx, s[3] - 540, s[4]]
            # drawn, but not in the picture
            drawn = wrong = 0
            loose = {}
            words = np.zeros(top.shape, bool)
            for n, (e, c, text) in enumerate(groups):
                mine = (top == n) & ok
                if not mine.any():
                    continue
                if (c, text > 0) not in loose:
                    loose[c, text > 0] = grow(ink(a, c if c != 'palette' else '#101010', True), (1 if 60 < sum(rgb(c)) < 700 and c[0] == '#' and max(rgb(c)) < 140 else NEAR) + (text > 0))
                real = loose[c, text > 0]
                bad = mine & ~real
                drawn += mine.sum()
                wrong += bad.sum()
                if text:
                    ys, xs = np.nonzero(top == n)
                    box = [int(v) for v in (xs.min(), ys.min(), xs.max() + 1, ys.max() + 1)]
                    x0, y0, x1, y1 = [max(0, v) for v in (box[0] - 30, box[1] - 12, box[2] + 30, box[3] + 12)]
                    words[box[1] - 4:box[3] + 4, box[0] - 4:box[2] + 4] = True
                    others = np.isin(top, [i for i, q in enumerate(groups) if q[1] == c and not q[2]])[y0:y1, x0:x1]
                    have = ~grow(others, 2) & (masks[c][k] if c in masks else ink(a, c))[y0:y1, x0:x1]
                    lines = [[q[0] + x0, q[1] + y0, q[2] + x0, q[3] + y0] for q in spots(have, 5, 2, 1)]  # whole words
                    lines = [q for q in lines if q[0] < box[2] and q[2] > box[0] and q[1] < box[3] and q[3] > box[1]]
                    if not lines and max(rgb(c) if c[0] == '#' else [0]) < 60 and a[box[1]:box[3], box[0]:box[2]].sum(2).mean() < 60:
                        continue  # black on black: nobody can tell
                    if not lines:
                        res['texts'].append({'e': e, 'drawn': place([*box, 0]), 'real': None})
                    elif text == 1:  # a turned one is judged by its strokes alone
                        there = [min(q[0] for q in lines), min(q[1] for q in lines), max(q[2] for q in lines), max(q[3] for q in lines)]
                        tall = box[3] - box[1]
                        if max(abs(u - v) for u, v in zip(box, there)) > 3 or abs(there[3] - there[1] - tall) > max(1, 0.08 * tall):
                            res['texts'].append({'e': e, 'drawn': place([*box, 0]), 'real': place([*there, 0])})
                        elif tall > 11:
                            a0, b0, a1, b1 = [there[0] - x0, there[1] - y0, there[2] - x0, there[3] - y0]
                            like = alike(top[box[1]:box[3], box[0]:box[2]] == n, have[b0:b1, a0:a1])
                            if like < LETTERS:
                                res['texts'].append({'e': e, 'drawn': place([*box, 0]), 'real': place([*there, 0]), 'like': round(like, 2)})
                    continue
                res['extra'] += [{'e': e, 'at': place(s)} for s in spots(bad, 7)]
            # in the picture, but not drawn
            total = lost = 0
            for c in g['inks']:
                m = masks[c][k]
                vivid = max(rgb(c)) - min(rgb(c)) >= 40
                if not vivid and not g['clean'] and len(shots) > 1:  # the scene changes, the sight stays or turns
                    held = np.zeros(m.shape, bool)
                    for j, q in enumerate(masks[c]):
                        if j != k:
                            held |= grow(q, 1)
                            if p['turn'] != g['pictures'][j]['turn']:
                                held |= grow(turned(q, p['turn'] - g['pictures'][j]['turn']), 2)
                    m = m & held
                elif not vivid and not g['clean']:
                    continue
                m = m & ok
                has = np.isin(top, [n for n, q in enumerate(groups) if q[1] == c or q[1] == 'palette' and c == '#000000'])
                miss = m & ~grow(has, 1 if 60 < sum(rgb(c)) < 700 and max(rgb(c)) < 140 else NEAR) & ~(words & grow(has, 4))
                total += m.sum()
                lost += miss.sum()
                res['missing'] += [{'color': c, 'at': place(s)} for s in spots(miss, 7)]
            res['drawn'] = 1 - wrong / max(1, drawn)
            res['found'] = 1 - lost / max(1, total)
            out.append(res)
    print(json.dumps(out))


if __name__ == '__main__':
    main(json.load(open(sys.argv[1], encoding='utf8')))
