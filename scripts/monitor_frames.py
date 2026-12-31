"""Cuts block/monitor into the parts of a screen of many blocks: block/monitor_<1..15>, the frame left out on the joined
sides (1 left, 2 right, 4 below, 8 above, as its viewer sees them). Run after item_models.py changes the monitor."""
import json
from pathlib import Path

MODELS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/models/block"
LEFT, RIGHT, BELOW, ABOVE = 1, 2, 4, 8
SIDES = {LEFT: "west", RIGHT: "east", BELOW: "down", ABOVE: "up"}

whole = json.loads((MODELS / "monitor.json").read_text())


def part(element, joined):
    """The element within this cell, None for one that only stands at an edge that is joined."""
    (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
    near = {LEFT: x1 <= 1.5, RIGHT: x0 >= 14.5, BELOW: y1 <= 1.5, ABOVE: y0 >= 14.5}
    if any(near[side] and joined & side for side in near):
        return None
    if joined & LEFT and x0 <= 1.5:
        x0 = 0
    if joined & RIGHT and x1 >= 14.5:
        x1 = 16
    if joined & BELOW and y0 <= 1.5:
        y0 = 0
    if joined & ABOVE and y1 >= 14.5:
        y1 = 16
    reaches = {LEFT: x0 == 0, RIGHT: x1 == 16, BELOW: y0 == 0, ABOVE: y1 == 16}
    hidden = {SIDES[side] for side in SIDES if joined & side and reaches[side]}
    return element | {"from": [x0, y0, z0], "to": [x1, y1, z1],
                      "faces": {k: v for k, v in element["faces"].items() if k not in hidden}}


for joined in range(1, 16):
    elements = [e for e in (part(e, joined) for e in whole["elements"]) if e]
    (MODELS / f"monitor_{joined}.json").write_text(json.dumps({"textures": whole["textures"], "elements": elements}, separators=(",", ":")) + "\n")
