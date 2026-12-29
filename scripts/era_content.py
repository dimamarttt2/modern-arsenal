# Element presets, recipes, tags, recipes and tags of the stretched ERA. `python scripts/era_content.py`
import json
from pathlib import Path

RES = Path(__file__).parents[1] / "src/main/resources"
DATA = RES / "data/modernarsenal"
MA = "modernarsenal:"


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def item(i):
    return {"tag": i[1:]} if i.startswith("#") else {"item": i}


def loaded(*mods):
    return {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": m} for m in mods]}


PRESETS = {
    "plates": dict(depth=60, explosive=0.27, cover=2.5, fragile=True, threshold=45, he_threshold=20, colour="#4E5B3C"),
    "heavy": dict(depth=75, explosive=0.33, cover=15, threshold=25, he_threshold=25, colour="#5A6442"),
    "dual": dict(depth=100, explosive=0.35, plates=2, cover=15, threshold=20, he_threshold=25, colour="#56603F"),
    "cutter": dict(depth=55, explosive=0.3, cover=6, cutting=True, threshold=20, he_threshold=20, best_angle=45,
                   chain=5, limit=0.8, tandem_limit=0.25, colour="#4A5236"),
    # leaning containers like Duplet's, the charges of "cutter" in each
    "volley": dict(depth=240, explosive=0.3, cover=6, cutting=True, threshold=20, he_threshold=20, best_angle=45,
                   tiers=3, limit=0.9, tandem_limit=0.9, colour="#525A3A"),
}
# a plate holds a row of at least `chain` charges or `tiers` containers, so its usual size is that many of them
CELL = {"cutter": (500, 325), "volley": (250, 150)}

EXPLOSIVE, ARMOR = "#modernarsenal:era/explosive_sheet", "#modernarsenal:era/armor_plate"
IRON, COPPER, BRASS = "#c:plates/iron", "#c:plates/copper", "#c:plates/brass"
# plate, filling, plate, as the reference's drawings have them
SANDWICH = {
    "plates": (IRON, [EXPLOSIVE], IRON, "pressing", 8),
    "heavy": (ARMOR, [EXPLOSIVE] * 2, IRON, "pressing", 8),
    # both plates go on last: begun with a plate it would be taken for "heavy" at the first step
    "dual": (EXPLOSIVE, [EXPLOSIVE, ARMOR], ARMOR, "pressing", 6),
    "cutter": (COPPER, [EXPLOSIVE] * 3, COPPER, "cutting", 2),
    "volley": (BRASS, [EXPLOSIVE, COPPER, EXPLOSIVE], COPPER, "pressing", 4),
}
# blocks of Arcon's ERA taken apart, by what went into one of them
ARCON = {"dynamic_protection_element_snow": ("plates", 8), "dynamic_protection_kontakt_5": ("heavy", 8),
         "dynamic_protection_relikt": ("dual", 6)}


def data():
    for name, p in PRESETS.items():
        w, h = CELL.get(name, (250, 130))
        p = dict(p)
        colour = p.pop("colour")
        write(DATA / f"modernarsenal/era_preset/{name}.json",
              {"element": {"width": w, "height": h, **p}, "colour": colour, "cell": {"width": w, "height": h}})
    step = {"id": MA + "incomplete_era_cell"}
    for name, (first, filling, last, finish, count) in SANDWICH.items():
        sequence = [{"type": "create:deploying", "ingredients": [{"item": step["id"]}, item(i)], "results": [step]}
                    for i in (*filling, last)]
        end = {"type": "create:" + finish, "ingredients": [{"item": step["id"]}], "results": [step]}
        if finish == "cutting":
            end["processing_time"] = 80
        write(DATA / f"recipe/era/{name}.json", {
            "type": "create:sequenced_assembly", "ingredient": item(first), "transitional_item": step,
            "sequence": sequence + [end], "loops": 1, "results": [{"id": f"{MA}era_cell_{name}", "count": count}]})
    write(DATA / "recipe/era/explosive_mix.json", {
        "type": "create:mixing", "ingredients": [item("#c:gunpowders"), item("#c:gunpowders"),
                                                 item("create:cinder_flour"), item("#c:slime_balls")],
        "results": [{"id": MA + "explosive_mix", "count": 2}]})
    write(DATA / "recipe/era/explosive_sheet.json", {
        "type": "create:pressing", "ingredients": [item(MA + "explosive_mix")], "results": [{"id": MA + "explosive_sheet"}]})
    write(DATA / "recipe/era/armor_plate.json", {
        "type": "create:compacting", "heat_requirement": "heated",
        "ingredients": [item(IRON)] * 3 + [item("#minecraft:coals")], "results": [{"id": MA + "armor_plate"}]})
    write(DATA / "recipe/era/era_node.json", {
        "type": "minecraft:crafting_shaped", "category": "misc", "key": {"I": item(IRON), "C": item("create:andesite_casing")},
        "pattern": ["III", "ICI", "III"], "result": {"id": MA + "era_node", "count": 1}})
    for block, (name, count) in ARCON.items():
        write(DATA / f"recipe/era/arcon/{name}.json", {
            **loaded("arcon"), "type": "minecraft:crafting_shapeless", "category": "misc",
            "ingredients": [item("arcon:" + block)], "result": {"id": f"{MA}era_cell_{name}", "count": count}})
    for tag, other in (("explosive_sheet", "arcon:reactive_layer"), ("armor_plate", "arcon:armor_steel_plate")):
        write(DATA / f"tags/item/era/{tag}.json", {"values": [MA + tag, {"id": other, "required": False}]})


# item models and their textures: scripts/item_models.py
if __name__ == "__main__":
    data()
