# Recipes of the optics, machine guns, belts and ATGMs; only Create is needed. `python scripts/recipes.py`
# ERA has its own: scripts/era_content.py
from era_content import ARMOR, BRASS, COPPER, DATA, EXPLOSIVE, IRON, MA, item, loaded, write

LENS, MATRIX, BARREL, RECEIVER = MA + "optical_lens", MA + "thermal_matrix", MA + "gun_barrel", MA + "gun_receiver"
WARHEAD, MOTOR, GUIDANCE = MA + "atgm_warhead", MA + "atgm_motor", MA + "atgm_guidance"
TUBE, TURNTABLE, PRECISION = "create:electron_tube", "create:turntable", "create:precision_mechanism"
CASING, REDSTONE, POWDER = "create:brass_casing", "#c:dusts/redstone", "#c:gunpowders"
IRON_NUGGET, COPPER_NUGGET = "#c:nuggets/iron", "#c:nuggets/copper"


def shaped(name, pattern, key, count=1, mods=(), result=None, kind="minecraft:crafting_shaped"):
    out = {"id": MA + name, "count": count} | (result or {})
    write(DATA / f"recipe/{name}.json", {
        **(loaded(*mods) if mods else {}), "type": kind, "category": "misc",
        **({"accept_mirrored": True, "show_notification": False} if "mechanical" in kind else {}),
        "key": {k: item(v) for k, v in key.items()}, "pattern": pattern, "result": out})


def crafters(name, pattern, key, count, mods=()):
    shaped(name, pattern, key, count, mods, kind="create:mechanical_crafting")


def assembly(name, first, steps, transitional, count):
    """`steps`: an item to deploy, or the name of a Create process. `first` with the first step must be unique in the pack."""
    step = {"id": MA + transitional}
    sequence = []
    for s in steps:
        process = s in ("pressing", "cutting")
        sequence.append({"type": "create:" + (s if process else "deploying"),
                         "ingredients": [{"item": step["id"]}] + ([] if process else [item(s)]), "results": [step]}
                        | ({"processing_time": 80} if s == "cutting" else {}))
    write(DATA / f"recipe/{name}.json", {
        "type": "create:sequenced_assembly", "ingredient": item(first), "transitional_item": step, "sequence": sequence,
        "loops": 1, "results": [{"id": MA + name, "count": count}]})


def parts():
    write(DATA / "recipe/optical_lens.json", {"type": "create:sandpaper_polishing",
                                              "ingredients": [item("#c:glass_panes/colorless")], "results": [{"id": LENS}]})
    # gold with an electron tube first is Create: Connected's control chip
    assembly("thermal_matrix", "#c:plates/gold", [LENS, TUBE, "#c:gems/amethyst", "pressing"], "incomplete_thermal_matrix", 1)
    assembly("gun_barrel", ARMOR, ["pressing", "pressing", "cutting"], "incomplete_gun_barrel", 1)
    shaped("gun_receiver", ["ANA", "CSC", "AAA"], {"A": IRON, "N": IRON_NUGGET, "C": "create:cogwheel", "S": "create:shaft"})
    shaped("atgm_warhead", [" C ", "CEC", "IEI"], {"C": COPPER, "E": EXPLOSIVE, "I": IRON}, 2)
    shaped("atgm_motor", ["IPI", "IPI", "IBI"], {"I": IRON, "P": POWDER, "B": "minecraft:blaze_powder"}, 2)
    shaped("atgm_guidance", ["NTN", "RBR"], {"N": COPPER_NUGGET, "T": TUBE, "R": REDSTONE, "B": BRASS})


def optics():
    shaped("optics_module", [" I ", "LTC", " I "], {"I": IRON, "L": LENS, "T": TUBE, "C": CASING})
    shaped("thermal_module", [" I ", "LMC", " I "], {"I": IRON, "L": LENS, "M": MATRIX, "C": CASING})
    shaped("dual_module", ["DTH"], {"D": MA + "optics_module", "T": TUBE, "H": MA + "thermal_module"})
    for commander, channel in (("optics", "optics_module"), ("thermal", "thermal_module"), ("dual", "dual_module")):
        shaped(f"commander_{commander}", ["C", "P", "T"], {"C": MA + channel, "P": PRECISION, "T": TURNTABLE})
    shaped("sight", ["BLB", "BTB", " C "], {"B": BRASS, "L": LENS, "T": TUBE, "C": CASING})
    shaped("laser_receiver", ["LIL", "RTR", " C "], {"L": LENS, "I": IRON, "R": REDSTONE, "T": TUBE, "C": CASING})
    shaped("vertical_mount", ["GAG", "P P"], {"G": "create:cogwheel", "A": ARMOR, "P": PRECISION}, mods=("qmodeling",))
    shaped("full_mount", ["V", "T", "A"], {"V": MA + "vertical_mount", "T": TURNTABLE, "A": ARMOR}, mods=("qmodeling",))
    shaped("optics_connector", ["T", "R", "I"], {"T": TUBE, "R": REDSTONE, "I": IRON})
    shaped("binoculars", ["L L", "BTB", "I I"], {"L": LENS, "B": BRASS, "T": TUBE, "I": IRON})
    shaped("optics_adjuster", ["T", "W"], {"T": TUBE, "W": "create:wrench"})
    shaped("luacuit_cable", ["NNN", "RRR", "NNN"], {"N": COPPER_NUGGET, "R": REDSTONE}, 4, ("computercraft",))


def machine_guns():
    shaped("pkt", ["BR", " I"], {"B": BARREL, "R": RECEIVER, "I": IRON})
    shaped("coax_machine_gun_12_7", ["BBR", " AA"], {"B": BARREL, "R": RECEIVER, "A": ARMOR})
    shaped("pivot_machine_gun_7_62", ["G", "T"], {"G": MA + "pkt", "T": TURNTABLE})
    shaped("kord", ["G", "T"], {"G": MA + "coax_machine_gun_12_7", "T": TURNTABLE})
    shaped("rail_machine_gun", [" G ", " T ", "III"], {"G": MA + "pkt", "T": TURNTABLE, "I": IRON})
    shaped("weapon_station", [" D ", "PGA", " T "], {"D": MA + "dual_module", "P": PRECISION,
                                                     "G": MA + "coax_machine_gun_12_7", "A": ARMOR, "T": TURNTABLE})
    # a new box is empty; cartridges go in by the belt_refill recipe
    shaped("belt_box_7_62", ["INI", "ISI"], {"I": IRON, "N": IRON_NUGGET, "S": "#c:strings"},
           result={"components": {"minecraft:damage": 250}})
    shaped("belt_box_12_7", ["INI", "ISI", "III"], {"I": IRON, "N": IRON_NUGGET, "S": "#c:strings"},
           result={"components": {"minecraft:damage": 50}})
    assembly("cartridges_7_62", BRASS, [COPPER_NUGGET, POWDER, "pressing"], "incomplete_cartridges", 4)
    assembly("cartridges_12_7", BRASS, [IRON_NUGGET, POWDER, POWDER, "pressing"], "incomplete_cartridges", 4)
    write(DATA / "recipe/belt_refill.json", {"type": MA + "belt_refill", "category": "misc"})


def atgm():
    # a tube each, by what tells the real ones apart: the wire's spool, the beam rider's lens, the length, the seeker's link
    for name, pattern in {"konkurs": ("III", "C T", "III"), "kornet": ("III", "L T", "III"), "ataka": ("III", "ITI", "III"),
                          "tow2a": ("IBI", "C T", "IBI"), "spike": ("III", "CG ", "III"), "spike_er": ("III", "CGI", "III")}.items():
        used = {"I": IRON, "C": COPPER, "T": TUBE, "L": LENS, "B": BRASS, "G": GUIDANCE}
        shaped("atgm_tube_" + name, list(pattern), {c: i for c, i in used.items() if c in "".join(pattern)})

    k = {"W": WARHEAD, "M": MOTOR, "G": GUIDANCE, "I": IRON}
    wire = {"C": COPPER}  # the spool of a wire-guided one
    seeker = {"H": MATRIX, "P": PRECISION}
    crafters("atgm_9m113m", [" W ", "IWI", "IGI", "IMI", " C "], k | wire, 4)
    crafters("atgm_9m133", [" W ", "IGI", "IMI", "IWI", " L "], k | {"L": LENS}, 4)
    crafters("atgm_9m120", [" W ", " W ", "IGI", "IMI", "IMI"], k, 4)
    crafters("atgm_bgm71e", [" W ", " I ", "IWI", "IMI", "CGC"], k | wire, 4)
    # two charges side by side fire down as it flies over
    crafters("atgm_bgm71f", [" T ", "WIW", "IMI", "CGC"], k | wire | {"T": TUBE}, 4)
    crafters("atgm_spike", [" H ", "IPI", "IWI", "IWI", "IMI", "CGC"], k | wire | seeker, 4)
    crafters("atgm_spike_er", [" H ", "IPI", "IWI", "IWI", "IMI", "IMI", "CGC"], k | wire | seeker, 4)
    crafters("atgm_9m119m", [" W ", "IGI", "IMI", " W ", " L "], k | {"L": LENS, "I": ARMOR}, 4, ("createbigcannons",))
    # the attack profile is only set differently, so it turns there and back
    for kind in ("atgm_spike", "atgm_spike_er"):
        for a, b in ((kind, kind + "_direct"), (kind + "_direct", kind)):
            write(DATA / f"recipe/{b}{'_back' if b == kind else ''}.json", {
                "type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [item(MA + a)],
                "result": {"id": MA + b, "count": 1}})


def torpedo_modules():
    explosive = {"I": IRON, "E": EXPLOSIVE}
    shaped("torpedo_head_straight", ["IRI", "ITI"], {"I": IRON, "R": REDSTONE, "T": TUBE})
    shaped("torpedo_head_acoustic", ["INI", "IGI"], {"I": IRON, "N": "minecraft:note_block", "G": GUIDANCE})
    shaped("torpedo_fuse_contact", ["NEN", " N "], {"N": IRON_NUGGET, "E": EXPLOSIVE})
    shaped("torpedo_fuse_magnetic", ["NCN", " E "], {"N": IRON_NUGGET, "C": "minecraft:compass", "E": EXPLOSIVE})
    shaped("torpedo_fuse_remote", ["NLN", " E "], {"N": IRON_NUGGET, "L": "create:redstone_link", "E": EXPLOSIVE})
    shaped("torpedo_charge", ["IEI", "IEI"], explosive)
    shaped("torpedo_fuel", ["IPI", "IBI"], {"I": IRON, "P": POWDER, "B": "minecraft:blaze_powder"})
    k = {"I": IRON, "S": "create:shaft", "P": "create:propeller"}
    shaped("torpedo_engine_gas", [" S ", "IBI", " P "], k | {"B": "minecraft:blaze_powder"})
    shaped("torpedo_engine_electric", [" S ", "IRI", " P "], k | {"R": "#c:storage_blocks/redstone"})


def torpedo_assembly():
    """A recipe for each build of the modular torpedo: plain shapeless ones, which every recipe viewer shows."""
    for head, acoustic in (("straight", False), ("acoustic", True)):
        for fuse in ("contact", "magnetic", "remote"):
            for engine in ("gas", "electric"):
                for charge, fuel in ((c, f) for c in (1, 2, 3) for f in (1, 2, 3) if c + f <= 4):
                    parts = [f"head_{head}", f"fuse_{fuse}", f"engine_{engine}"] + ["charge"] * charge + ["fuel"] * fuel
                    build = {"acoustic": acoustic, "fuse": fuse, "electric": engine == "electric",
                             "charge": charge, "fuel": fuel, "depth": 3}
                    write(DATA / f"recipe/torpedo/{head}_{fuse}_{engine}_{charge}_{fuel}.json", {
                        "type": "minecraft:crafting_shapeless", "category": "misc", "group": "modernarsenal:torpedo",
                        "ingredients": [item(MA + "torpedo_" + p) for p in parts],
                        "result": {"id": MA + "torpedo_modular", "count": 1,
                                   "components": {MA + "torpedo_build": build}}})


def navy():
    shaped("radar_search", ["BBB", "NTN", "CSC"], {"B": BRASS, "N": COPPER, "T": TUBE, "C": CASING, "S": "create:shaft"})
    shaped("radar_track", ["NNN", "TPT", "ACA"], {"N": COPPER, "T": TUBE, "P": PRECISION, "A": ARMOR, "C": CASING})
    shaped("radar_warner", ["NRN", "TCT", " I "], {"N": COPPER, "R": REDSTONE, "T": TUBE, "C": CASING, "I": IRON})
    shaped("monitor", ["IGI", "TCT", " R "], {"I": IRON, "G": "#c:glass_panes", "T": TUBE, "C": CASING, "R": REDSTONE})
    shaped("tablet", ["IGI", "TRT", "ICI"], {"I": IRON, "G": "#c:glass_panes", "T": TUBE, "R": REDSTONE, "C": COPPER})
    shaped("sonar", ["ACA", "NTN", "RNR"], {"A": ARMOR, "C": CASING, "N": "minecraft:note_block", "T": TUBE, "R": REDSTONE})
    shaped("torpedo_tube", ["AAA", "P T", "AAA"], {"A": ARMOR, "P": "create:fluid_pipe", "T": TUBE})
    k = {"W": WARHEAD, "I": IRON, "S": "create:shaft", "P": "create:propeller"}
    crafters("torpedo_straight", [" A ", "WWW", "IBI", "ISI", " P "], k | {"A": ARMOR, "B": "minecraft:blaze_powder"}, 1)
    crafters("torpedo_acoustic", ["CNC", "WGW", "IRI", "ISI", " P "],
             k | {"C": COPPER, "N": "minecraft:note_block", "G": GUIDANCE, "R": "#c:storage_blocks/redstone"}, 1)


if __name__ == "__main__":
    parts()
    optics()
    machine_guns()
    navy()
    torpedo_modules()
    torpedo_assembly()
    atgm()
