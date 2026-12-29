"""The gun-launched missile 9M119M: folded (block and item) and in flight. python -I scripts/gun_missile_model.py"""
import json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import item_models as m
from item_models import box, cyl, ogive, wings, TAIL, rot


def folded():
    """In the barrel, one block long, nose at -Z: probe, ogive, body with the throwing charge collar, wings folded flat."""
    els = [box([7.6, 7.6, 0], [8.4, 8.4, 1.4], "steel")]
    els += ogive(8, 8, 3.4, -0.7, 1.7, 3, "olive2")
    els += cyl(8, 8, 3.4, 11.4, 1.7, "olive")
    els += cyl(8, 8, 5, 5.8, 1.85, "yellow")
    els += cyl(8, 8, 11.4, 14.6, 2.0, "dark")
    els += cyl(8, 8, 14.6, 16, 1.4, "steel_md")
    for x0, x1 in ((5.8, 6.1), (9.9, 10.2)):
        els.append(box([x0, 7.5, 7.5], [x1, 8.5, 11], "steel_dk"))
    for y0, y1 in ((5.8, 6.1), (9.9, 10.2)):
        els.append(box([7.5, y0, 7.5], [8.5, y1, 11], "steel_dk"))
    return els


def flying():
    """The charge is left behind: two canards at the nose, four wings at the tail."""
    els = [box([7.6, 7.6, 0], [8.4, 8.4, 2], "steel")]
    els += ogive(8, 8, 4, -0.7, 1.2, 3, "olive2")
    els += cyl(8, 8, 4, 14, 1.2, "olive")
    els += cyl(8, 8, 14, TAIL, 1.05, "dark")
    els += cyl(8, 8, 8, 8.7, 1.3, "yellow")
    els += [box([5.4, 7.88, 4.6], [10.6, 8.12, 5.6], "steel_dk")]
    els += wings(13.5, 16.5, 6.6, 0.25, "steel_dk")
    els += [box([7.2, 7.2, TAIL], [8.8, 8.8, TAIL + 0.3], "glass")]
    return els


def write(name, els, display):
    m.zfight.separate(els)
    image, spots = m.atlas(els)
    texture = name.split("/", 1)[1]
    image.save(os.path.join(m.ASSETS, f"textures/item/gen/{texture}.png"))
    k = 16 / image.width
    out = []
    for e in els:
        faces = {}
        for d in m.FACES:
            w, h = m.face_size(e, d)
            x, y = spots[(e["_c"], w, h)]
            faces[d] = {"uv": [x * k, y * k, (x + w) * k, (y + h) * k], "texture": "#0"}
        out.append({key: v for key, v in e.items() if key != "_c"} | {"faces": faces})
    tex = f"modernarsenal:item/gen/{texture}"
    data = {"textures": {"0": tex, "particle": tex}, "elements": out}
    if display:
        data |= {"display": display, "gui_light": "side"}
    dump(f"models/{name}.json", data)


def dump(path, data):
    with open(os.path.join(m.ASSETS, path), "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)


write("block/atgm_9m119m", folded(), m.DISPLAY_TPK)
write("entity/atgm_missile_invar", flying(), None)
dump("models/item/atgm_9m119m.json", {"parent": "modernarsenal:block/atgm_9m119m"})
turns = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
dump("blockstates/atgm_9m119m.json", {"variants": {
    f"facing={d}": {"model": "modernarsenal:block/atgm_9m119m"} | turn for d, turn in turns.items()}})
