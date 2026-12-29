# Aeronautics: Modern Arsenal

Modern combat hardware for vehicles built from blocks on Sable physics, driven by **Synaxis**: sights and fire control, anti-tank missiles, machine guns and weapon stations, explosive reactive armour, weapon mounts. The Synaxis bus, Luacuit and Cimulink also get access to other mods: Create Big Cannons and its addons, Create Aeronautics, Tracks+, CC: Tweaked and more.

> The mod is in active development. Balance and recipes may change.

## Features

- **Sights and fire control.** Gunner's and commander's sights with day, thermal and combined channels, a rangefinder and a ballistic computer. The turret and the gun follow where you look. Your own reticles load from a JSON file or a link.
- **Anti-tank missiles.** Kornet, Konkurs-M, Invar, Ataka, TOW-2A and TOW-2B, Spike LR2 and ER2, with launch tubes, top attack and fire-and-forget.
- **Machine guns and weapon stations.** 7.62 mm and 12.7 mm: coaxial, pintle, ring-mounted and remote-controlled.
- **Reactive armour.** Modular tiles of any size with several element types, and a laser warning receiver.
- **Mounts.** Two-axis and vertical weapon mounts that need no separate body, and a solid wheel mount.
- **Scripting.** Sights, guns, launchers and suspension are on the Synaxis bus; CC: Tweaked connects through a bridge and a Luacuit cable.

## Requirements

- Minecraft 1.21.1, NeoForge, on both the client and the server
- [Create](https://modrinth.com/mod/create) 6.0.10+
- [Sable](https://modrinth.com/mod/sable) 2.0.0+
- [Sable Photomancy](https://modrinth.com/mod/sable-schematic-tool) 0.4.1+
- [LDLib2](https://modrinth.com/mod/ldlib) 2.2.23+

Synaxis 1.7.0 is bundled. Remove any older separate Synaxis jar from `mods`: the game would load it instead, and the mod would not start. `synaxis_patchpack` 1.0.0 is incompatible.

Every other integration is optional and turns on only when its mod is installed: Create Big Cannons and its addons, Create Aeronautics, CC: Tweaked, Tweaked Controllers, Tracks+, Bits 'n' Tracks, Drive-by-Wire, qModeling, Distant Horizons, Xaero's Minimap.

## Building

Java 21 is needed. The mods the code is compiled against are not in the repository. Put their jars into one folder and name it in `local.properties` next to `build.gradle`:

```properties
pack_mods_dir=C:/path/to/mods
deploy_dir=C:/path/to/instance/mods
```

The list of jars is `compatJars` in `build.gradle`. `deploy_dir` is only needed for `deploy`. The JDK path is `org.gradle.java.home` in `gradle.properties`.

```powershell
.\gradlew.bat build    # build/libs/modernarsenal-<version>.jar
.\gradlew.bat deploy   # builds and copies the jar into deploy_dir
```

The `-slim.jar` next to it comes without Synaxis and is only for debugging. `runClient` does not start on its own, because Synaxis needs the mods listed above.

## Layout

```
src/main/java/dev/modernarsenal/
  core/        ballistics and other logic without Minecraft mods
  synaxis/     layer over Synaxis: bus port adapters
  optics/      sights, fire control, missiles
  weapons/     machine guns and weapon stations
  armor/       reactive armour
  mount/       weapon mounts
  compat/      one package per optional mod
src/main/resources/   models, textures, language files, recipes, profiles
libs/maven/           Synaxis, bundled into the jar
blockbench/           sources of the gun models
scripts/              generators of models, textures, sounds and recipes
tools/sight/          maker and checker of custom sights, see its GUIDE.md
docs/                 design documents, in Russian
```
