"""Pictures for cli.js: 'read IMAGE OUT' writes 1080 px high RGBA, 'draw SCENE OUT [BACK]' draws figures over a picture, 'score SCENE OUT IMAGE' marks what fits green, the rest red."""
import json, math, sys
from PIL import Image, ImageDraw, ImageFont

K = 3


def load(path):
    im = Image.open(path).convert('RGB')
    if im.height != 1080:
        im = im.resize((round(im.width * 1080 / im.height), 1080), Image.LANCZOS)
    if im.width % 2:
        wide = Image.new('RGB', (im.width + 1, 1080))
        wide.paste(im)
        im = wide
    return im


def letters(size):
    """The font for a size, and the height of its capitals: 7/9 of the size, as in the game."""
    cap = size * K * 7 / 9
    return ImageFont.truetype('arial.ttf', max(4, round(cap / 0.716))), cap


def draw(figures, im, centre=None):
    cx, cy = centre or (im.width / 2, 540)
    big = im.resize((im.width * K, im.height * K))
    d = ImageDraw.Draw(big)
    X, Y = lambda x: (cx + x) * K, lambda y: (cy + y) * K
    for p in figures:
        c = '#101010' if p['color'] == 'palette' else p['color']
        if p['k'] == 'line':
            x0, y0, x1, y1, w = X(p['x0']), Y(p['y0']), X(p['x1']), Y(p['y1']), p['w'] * K / 2
            n = math.hypot(x1 - x0, y1 - y0) or 1
            nx, ny = -(y1 - y0) / n * w, (x1 - x0) / n * w
            d.polygon([(x0 + nx, y0 + ny), (x1 + nx, y1 + ny), (x1 - nx, y1 - ny), (x0 - nx, y0 - ny)], fill=c)
        elif p['k'] == 'box':
            d.rectangle([X(p['x0']), Y(p['y0']), X(p['x1']) - 1, Y(p['y1']) - 1], fill=c)
        elif p['k'] == 'poly':
            d.polygon([(X(x), Y(y)) for x, y in p['points']], fill=c)
        elif p['k'] == 'ring':
            r = p['r'] + p['w'] / 2
            d.arc([X(p['x'] - r), Y(p['y'] - r), X(p['x'] + r), Y(p['y'] + r)], p['a0'] - 90, p['a1'] - 90, fill=c, width=max(1, round(p['w'] * K)))
        elif p['k'] == 'text':
            f, cap = letters(p['h'])
            if p['room'] and f.getlength(p['s']) > p['room'] * K:
                f, cap = letters(p['h'] * p['room'] * K / f.getlength(p['s']))
            anchor = {'left': 'ls', 'center': 'ms', 'right': 'rs'}[p['align']]
            if p.get('turn'):
                r = int(f.getlength(p['s']) + p['h'] * K * 2)
                m = Image.new('L', (2 * r, 2 * r))
                ImageDraw.Draw(m).text((r, r + cap / 2), p['s'], fill=255, font=f, anchor=anchor)
                big.paste(Image.new('RGB', m.size, c), (round(X(p['x'])) - r, round(Y(p['y'])) - r), m.rotate(-p['turn'], resample=Image.BICUBIC))
            else:
                d.text((X(p['x']), Y(p['y']) + cap / 2), p['s'], fill=c, font=f, anchor=anchor)
    return big.resize(im.size, Image.LANCZOS)


if __name__ == '__main__':
    what, a, b = sys.argv[1:4]
    if what == 'read':
        im = load(a)
        open(b, 'wb').write(im.convert('RGBA').tobytes())
        print(im.width)
    elif what == 'clean':
        im = load(a)
        for box in json.loads(sys.argv[4]):
            ImageDraw.Draw(im).rectangle(box, fill='#808080')
        im.save(b, quality=92)
    elif what == 'zoom':
        x0, y0, x1, y1 = json.loads(sys.argv[4])
        k = min(6, 1500 / (x1 - x0))
        parts = []
        for n, path in enumerate(json.loads(a)):
            im = load(path)
            part = im.crop((round(im.width / 2 + x0), round(540 + y0), round(im.width / 2 + x1), round(540 + y1)))
            part = part.resize((round(part.width * k), round(part.height * k)), Image.LANCZOS)
            d, f = ImageDraw.Draw(part), ImageFont.truetype('arial.ttf', 15)
            step = next(s for s in (5, 10, 20, 50, 100, 200) if s * k > 70)
            for v in range(math.ceil(x0 / step) * step, int(x1), step):
                d.line([((v - x0) * k, 0), ((v - x0) * k, 9)], fill='#FF40FF', width=2)
                d.text(((v - x0) * k, 10), str(v), fill='#FF40FF', font=f, anchor='mt')
            for v in range(math.ceil(y0 / step) * step, int(y1), step):
                d.line([(0, (v - y0) * k), (9, (v - y0) * k)], fill='#FF40FF', width=2)
                d.text((12, (v - y0) * k), str(v), fill='#FF40FF', font=f, anchor='lm')
            for tag, x, y in json.loads(sys.argv[5]):
                d.text(((x - x0) * k, (y - y0) * k - 12), tag, fill='#D000D0', font=ImageFont.truetype('arialbd.ttf', 24), anchor='mb')
            d.text((part.width - 8, 8), f'picture {n + 1}', fill='#FF40FF', font=ImageFont.truetype('arialbd.ttf', 20), anchor='rt')
            parts.append(part)
        whole = Image.new('RGB', (parts[0].width, sum(p.height + 8 for p in parts)), '#FF40FF')
        at = 0
        for part in parts:
            whole.paste(part, (0, at))
            at += part.height + 8
        whole.save(b, quality=92)
    elif what == 'score':
        import numpy as np
        figures, im = json.load(open(a, encoding='utf8')), load(sys.argv[4])
        ink = [np.asarray(draw(figures, Image.new('RGB', im.size, c))).astype(int) for c in ('#000000', '#FFFFFF')]
        cover = 1 - (ink[1] - ink[0]).mean(2) / 255
        color = ink[0] / np.maximum(cover, 0.01)[..., None]
        real = np.asarray(im).astype(int)
        # a drawn pixel is right when the picture has its colour there or on the next pixel
        off = np.full(cover.shape, 9999.0)
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                off = np.minimum(off, np.abs(np.roll(real, (dy, dx), (0, 1)) - color).sum(2))
        out = Image.fromarray((real * 0.45 + 140).clip(0, 255).astype('uint8'))
        out = np.asarray(out).copy()
        out[(cover > 0.4) & (off <= 150)] = (0, 110, 40)
        out[(cover > 0.4) & (off > 150)] = (230, 0, 0)
        Image.fromarray(out).save(b)
    else:
        figures = json.load(open(a, encoding='utf8'))
        im = load(sys.argv[4]) if len(sys.argv) > 4 else Image.new('RGB', (1920, 1080), '#8A9A80')
        draw(figures, im).save(b)
