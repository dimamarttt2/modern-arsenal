"""Writes the structures the Ponder scenes start from: assets/modernarsenal/ponder/<scene>.nbt."""
import gzip
import struct
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modernarsenal/ponder"
DATA_VERSION = 3955  # 1.21.1

MA = "modernarsenal:"
CBC = "createbigcannons:"
IRON = ("create:industrial_iron_block", {})


def name(s):
    b = s.encode()
    return struct.pack(">H", len(b)) + b


def payload(v):
    """(tag id, bytes) of an int, a string, a dict or a list of one kind."""
    if isinstance(v, int):
        return 3, struct.pack(">i", v)
    if isinstance(v, float):
        return 5, struct.pack(">f", v)
    if isinstance(v, str):
        return 8, name(v)
    if isinstance(v, dict):
        out = b""
        for k, x in v.items():
            tag, data = payload(x)
            out += bytes([tag]) + name(k) + data
        return 10, out + b"\0"
    items = [payload(x) for x in v]
    return 9, bytes([items[0][0] if items else 0]) + struct.pack(">i", len(items)) + b"".join(d for _, d in items)


def write(scene, size, height, blocks):
    cells = {(x, 0, z): ("minecraft:white_concrete" if (x + z) % 2 else "minecraft:snow_block", {})
             for x in range(size) for z in range(size)}
    cells.update(blocks)
    palette, placed = [], []
    for pos, (block, props, *data) in cells.items():
        state = {"Name": block, "Properties": props} if props else {"Name": block}
        if state not in palette:
            palette.append(state)
        placed.append({"pos": list(pos), "state": palette.index(state), **({"nbt": data[0]} if data else {})})
    root = {"DataVersion": DATA_VERSION, "size": [size, height, size], "palette": palette, "blocks": placed, "entities": []}
    path = OUT / f"{scene}.nbt"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(gzip.compress(b"\x0a" + name("") + payload(root)[1], mtime=0))


def facing(block, side, *data):
    return block, {"facing": side}, *data


def channel(kind):
    """A channel lowered onto the block under it with the adjusting wrench."""
    return facing(MA + kind, "north", {"id": MA + "optics_module", "offsetY": -6})


def cannon(y):
    """A cannon along z looking north, its second chamber at z = 4 over the mount."""
    thick = facing(CBC + "built_up_steel_cannon_barrel", "north")
    barrel, chamber = facing(CBC + "steel_cannon_barrel", "north"), facing(CBC + "steel_cannon_chamber", "north")
    return {(3, y, 0): barrel, (3, y, 1): barrel, (3, y, 2): thick, (3, y, 3): chamber, (3, y, 4): chamber,
            (3, y, 5): (CBC + "steel_quickfiring_breech", {"facing": "north", "axis_along_first": "true"})}


write("optics_channel/linking", 5, 4, {
    (2, 1, 3): IRON, (2, 2, 3): IRON,
    (1, 2, 3): facing(MA + "sight", "east"), (1, 1, 3): IRON,
    (3, 1, 1): IRON,
    (3, 2, 1): facing(MA + "optics_module", "north"),
})

# at y 1 a turret on Synaxis motors; UP higher, for the scene to bring down, a cannon mount fed through resistors;
# a resistor faces the engine, the slowed shaft comes out of its back
UP = 8
write("optics_channel/aiming", 7, UP + 6, {
    (3, 1, 4): facing("synaxis:dynamic_revolute_motor", "up"),
    **{(x, 2, z): IRON for x in range(2, 5) for z in range(3, 6)},
    (2, 3, 4): facing("synaxis:dynamic_revolute_motor", "east"),
    (2, 3, 5): facing(MA + "sight", "north"),
    (2, 3, 3): channel("optics_module"),
    (3, 3, 4): (CBC + "fixed_cannon_mount", {"facing": "up", "rotation": "north", "assembly_powered": "false", "fire_powered": "false"},
                {"id": CBC + "fixed_cannon_mount", "CannonYaw": 180.0}),
    **cannon(4),

    (1, UP + 1, 4): facing("create:creative_motor", "east"),
    (2, UP + 1, 4): ("create:shaft", {"axis": "x"}),
    (3, UP + 1, 4): ("create:gearbox", {"axis": "z"}),
    (3, UP + 2, 4): facing("synaxis:kinetic_resistor", "down"),
    (1, UP + 2, 4): IRON,
    (1, UP + 3, 4): facing("create:creative_motor", "east"),
    (2, UP + 3, 4): facing("synaxis:kinetic_resistor", "west"),
    (3, UP + 3, 4): (CBC + "cannon_mount", {"facing": "south", "vertical_direction": "down", "assembly_powered": "false", "fire_powered": "false"},
                     {"id": CBC + "cannon_mount", "CannonYaw": 180.0}),
    **cannon(UP + 5),
    (0, UP + 1, 1): IRON,
    (0, UP + 1, 2): facing(MA + "sight", "north"),
    (0, UP + 2, 1): channel("optics_module"),
})

write("optics_channel/several", 7, 4, {
    (1, 1, 4): IRON, (2, 1, 4): IRON, (2, 2, 4): IRON,
    (1, 2, 4): facing(MA + "sight", "east"),
    (2, 1, 1): IRON, (4, 1, 1): IRON, (5, 1, 3): IRON,
    (2, 2, 1): channel("optics_module"),
    (4, 2, 1): channel("thermal_module"),
    (5, 2, 3): channel("commander_optics"),
})

write("optics_adjuster", 5, 4, {
    (2, 1, 2): IRON,
    (2, 2, 2): facing(MA + "optics_module", "north", {"id": MA + "optics_module"}),
})

write("optics_connector/linking", 7, 4, {
    (1, 1, 4): IRON, (2, 1, 4): IRON, (2, 2, 4): IRON,
    (1, 2, 4): facing(MA + "sight", "east"),
    (2, 1, 1): IRON, (4, 1, 1): IRON, (5, 1, 3): IRON,
    (2, 2, 1): channel("optics_module"),
    (4, 2, 1): channel("thermal_module"),
    (5, 2, 3): facing(MA + "laser_receiver", "north"),
})

write("optics_connector/modes", 7, 4, {
    (2, 1, 3): IRON, (4, 1, 3): IRON,
    **{(x, 2, 3): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "1"}) for x in (2, 4)},
})


def mount(kind, x, z, **settings):
    """A mount with an ATGM over it and an optics channel beside that; the settings seat them once it is assembled."""
    return {
        (x, 1, z): facing(MA + kind, "north", {"id": MA + "mount", "Mount": {"name": "Mount", **settings}}),
        (x, 2, z): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "1"}),
        (x - 1, 1, z): IRON,
        (x - 1, 2, z): facing(MA + "optics_module", "north"),
    }


SEATED = {"weapon_up": -1.0, "optics_right": 1.0, "optics_up": -0.25}
write("mount/full", 5, 4, mount("full_mount", 2, 2))
write("mount/vertical", 5, 4, mount("vertical_mount", 2, 2, **SEATED))
write("optics_connector/mount", 7, 4, {
    **mount("full_mount", 4, 2, **SEATED),
    (1, 1, 5): IRON, (2, 1, 5): IRON, (2, 2, 5): IRON,
    (1, 2, 5): facing(MA + "sight", "east"),
})

write("optics_channel/wires", 7, 4, {
    (1, 1, 1): IRON, (5, 1, 4): IRON,
    (1, 2, 1): channel("optics_module"),
    (4, 1, 1): ("minecraft:redstone_lamp", {"lit": "false"}),
    (5, 2, 4): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "1"}),
})

write("mount/cannon", 7, 4, {
    # as the connector leaves the axes of a mount on a cannon: through the block that was clicked, one above
    (3, 1, 4): facing(MA + "full_mount", "north", {"id": MA + "mount", "Mount": {
        "name": "Mount", "self_y": 1.0, "companion_y": 1.0, "yaw_accel": 0.0, "pitch_accel": 0.0}}),
    **cannon(2),
    (2, 1, 4): IRON,
    (2, 1, 3): ("minecraft:lever", {"face": "wall", "facing": "north", "powered": "false"}),
})

# three cannons that turn onto one target, and another target the right one cannot turn to
write("optics_channel/battery", 11, 4, {
    **{(x, 1, 7): facing(MA + "full_mount", "north", {"id": MA + "mount", "Mount": {
        "name": "Mount", "self_y": 1.0, "companion_y": 1.0, "yaw_accel": 0.0, "pitch_accel": 0.0}}) for x in (2, 5, 8)},
    **{(x + dx, y, z + 3): block for dx in (-1, 2, 5) for (x, y, z), block in cannon(2).items()},
    (0, 1, 6): IRON, (0, 2, 6): channel("optics_module"),
    (0, 1, 7): facing(MA + "sight", "north"),
    **{(x, 1, 0): IRON for x in (1, 5)},
    **{(x, 2, 0): ("minecraft:target", {"power": "0"}) for x in (1, 5)},
})

write("machine_gun/pintle", 5, 5, {
    (2, 1, 2): IRON, (2, 2, 2): facing(MA + "kord", "north"),
    (3, 2, 2): IRON, (4, 2, 2): ("minecraft:lever", {"face": "wall", "facing": "east", "powered": "false"}),
})
write("machine_gun/coaxial", 7, 4, {
    (3, 1, 4): (CBC + "fixed_cannon_mount", {"facing": "up", "rotation": "north", "assembly_powered": "false", "fire_powered": "false"},
                {"id": CBC + "fixed_cannon_mount", "CannonYaw": 180.0}),
    **cannon(2),
    (2, 2, 3): facing(MA + "pkt", "north"),
})
write("machine_gun/station", 7, 5, {
    (4, 1, 2): IRON, (4, 2, 2): facing(MA + "weapon_station", "north"),
    (1, 1, 5): IRON, (2, 1, 5): IRON, (2, 2, 5): IRON,
    (1, 2, 5): facing(MA + "sight", "east"),
})
write("atgm/tubes", 5, 4, {
    (2, 1, 2): IRON, (2, 2, 2): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "0"}),
    (3, 1, 2): IRON, (3, 2, 2): ("minecraft:lever", {"face": "floor", "facing": "north", "powered": "false"}),
    (0, 1, 3): facing("synaxis:cimulink_luacuit", "up"),
})
write("atgm/linking", 7, 4, {
    (1, 1, 4): IRON, (2, 1, 4): IRON, (2, 2, 4): IRON,
    (1, 2, 4): facing(MA + "sight", "east"),
    (2, 1, 1): IRON, (2, 2, 1): channel("optics_module"),
    (5, 1, 3): IRON, (5, 2, 3): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "1"}),
    (5, 1, 5): IRON, (5, 2, 5): ("minecraft:lever", {"face": "floor", "facing": "north", "powered": "false"}),
})
WATER = ("minecraft:water", {"level": "0"})
LAND = ("minecraft:stone", {})
write("navy/torpedo_tube", 7, 4, {
    **{(x, 1, z): WATER for x in range(7) for z in range(3)},
    **{(x, 1, z): IRON for x in range(2, 5) for z in range(3, 7)},
    (3, 2, 4): (MA + "torpedo_tube", {"facing": "north", "ammo": "0"}),
    (4, 2, 5): ("minecraft:lever", {"face": "floor", "facing": "north", "powered": "false"}),
})
write("navy/sonar", 7, 4, {
    **{(x, y, z): WATER for x in range(7) for y in (1, 2) for z in range(7)},
    **{(x, 2, z): IRON for x in (1, 5) for z in range(2, 6)},
    (1, 3, 4): IRON, (5, 3, 4): IRON,
    (1, 1, 3): facing(MA + "sonar", "north"),
})
write("navy/radar_search", 7, 5, {
    (1, 1, 5): IRON, (1, 2, 5): IRON,
    (1, 3, 5): facing(MA + "radar_search", "north"),
    (5, 1, 4): IRON, (5, 1, 5): IRON, (5, 1, 0): IRON,
    **{(x, y, z): LAND for x in range(3, 7) for y in (1, 2) for z in (1, 2)},
})
write("navy/radar_track", 7, 4, {
    (3, 1, 5): IRON, (3, 2, 5): facing(MA + "radar_track", "north"),
    (2, 1, 0): IRON, (2, 1, 1): IRON,
    (1, 1, 5): facing("synaxis:cimulink_luacuit", "up"),
})
write("navy/radar_warner", 7, 5, {
    (1, 1, 5): IRON, (1, 1, 6): IRON, (1, 2, 5): facing(MA + "radar_warner", "north"),
    (5, 1, 1): IRON, (5, 2, 1): facing(MA + "radar_track", "south"),
    **{(x, y, 3): LAND for x in range(2, 5) for y in range(1, 4)},
})
write("navy/power", 7, 4, {
    (2, 1, 4): IRON, (3, 1, 4): IRON, (4, 1, 4): IRON,
    (2, 2, 4): facing("create:creative_motor", "east"),
    (3, 2, 4): facing("createaddition:alternator", "east"),
    (4, 2, 4): facing(MA + "radar_search", "north"),
    (3, 3, 4): facing("createaddition:connector", "down"),
    (5, 1, 1): IRON, (5, 2, 1): facing(MA + "radar_track", "north"),
})
write("navy/monitor", 9, 5, {
    (1, 1, 7): IRON, (1, 2, 7): IRON, (1, 3, 7): facing(MA + "radar_search", "north"),
    (1, 1, 4): IRON, (1, 2, 4): facing(MA + "radar_track", "north"),
    **{(x, y, 7): IRON for x in (4, 5, 6) for y in (1, 2, 3)},
    **{(x, y, 6): facing(MA + "monitor", "south") for x in (4, 5, 6) for y in (2, 3)},
    (7, 1, 2): IRON, (7, 2, 2): channel("optics_module"),
})
write("navy/monitor_guns", 9, 5, {
    (3, 1, 4): facing("synaxis:dynamic_revolute_motor", "up"),
    **{(x, 2, z): IRON for x in range(2, 5) for z in range(3, 6)},
    (2, 3, 4): facing("synaxis:dynamic_revolute_motor", "east"),
    (3, 3, 4): (CBC + "fixed_cannon_mount", {"facing": "up", "rotation": "north", "assembly_powered": "false", "fire_powered": "false"},
                {"id": CBC + "fixed_cannon_mount", "CannonYaw": 180.0}),
    **cannon(4),
    (7, 1, 3): IRON, (7, 2, 3): facing(MA + "radar_track", "north"),
    (4, 3, 3): channel("optics_module"), (0, 1, 7): IRON, (0, 2, 7): channel("optics_module"),
    (0, 1, 5): facing(MA + "full_mount", "north"), (0, 2, 5): (MA + "torpedo_tube", {"facing": "north", "ammo": "1"}),
    (7, 1, 7): IRON, (7, 2, 7): IRON, (7, 2, 6): facing(MA + "monitor", "south"),
    (5, 1, 7): ("create:mechanical_arm", {"ceiling": "false"}), (7, 3, 7): facing(MA + "laser_receiver", "west"),
})
# the missile behind the breech is loaded, the one over the barrel flies out of it
write("atgm/gun_launched", 7, 4, {
    (3, 1, 3): IRON,
    **cannon(2),
    (3, 2, 6): facing(MA + "atgm_9m119m", "north"),
    (3, 3, 1): facing(MA + "atgm_9m119m", "north"),
})
write("era", 7, 5, {
    **{(x, y, 4): IRON for x in range(1, 6) for y in range(1, 4)},
    (3, 4, 4): (MA + "era_node", {}),
})
write("laser_receiver", 7, 4, {
    (3, 1, 3): IRON,
    **{(x, 2, z): IRON for x in range(2, 5) for z in range(2, 5)},
    (3, 3, 2): channel("optics_module"),
    (2, 3, 3): facing(MA + "laser_receiver", "west"),
    (4, 3, 3): facing(MA + "laser_receiver", "east"),
    (3, 3, 4): facing(MA + "sight", "north"),
})
write("binoculars", 7, 4, {
    (4, 1, 4): IRON, (4, 2, 4): channel("commander_optics"),
    (1, 1, 0): ("minecraft:target", {"power": "0"}),
})
write("binoculars_battery", 10, 4, {
    (3, 1, 7): (CBC + "fixed_cannon_mount", {"facing": "up", "rotation": "north", "assembly_powered": "false", "fire_powered": "false"},
                {"id": CBC + "fixed_cannon_mount", "CannonYaw": 180.0}),
    **{(x, y, z + 3): block for (x, y, z), block in cannon(2).items()},
    (7, 1, 7): IRON, (7, 2, 7): (MA + "atgm_tube_kornet", {"facing": "north", "ammo": "1"}),
    (5, 1, 8): IRON, (5, 2, 8): channel("commander_optics"),
    (5, 1, 0): ("minecraft:target", {"power": "0"}), (8, 1, 0): ("minecraft:target", {"power": "0"}),
})
write("luacuit_cable", 5, 3, {
    (3, 1, 3): facing("synaxis:cimulink_luacuit", "up"),
    (1, 1, 1): facing("computercraft:speaker", "north"),
})
write("wheel_mount", 5, 5, {
    (2, 1, 3): IRON, (2, 2, 3): facing(MA + "wheel_mount", "north"),
    (3, 1, 3): IRON, (3, 2, 3): ("minecraft:lever", {"face": "floor", "facing": "north", "powered": "false"}),
    (2, 3, 3): ("minecraft:lever", {"face": "floor", "facing": "north", "powered": "false"}),
})
