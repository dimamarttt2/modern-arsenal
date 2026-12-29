# Aeronautics: Modern Arsenal

NeoForge 1.21.1 mod built around **Synaxis**: it bundles Synaxis (jar-in-jar, `libs/maven`, version in `synaxis_version`) and its main job is to grow the Synaxis ecosystem (bus adapters, Device API, Luacuit extensions, CC bridge) for the pack's other mods, with military content on top. Read `docs/SYNAXIS.md` before touching Synaxis code. Design lives in `docs/` — read `docs/VISION.md` and `docs/ARCHITECTURE.md` before adding a feature, and update `docs/FEATURES.md` / `docs/ROADMAP.md` / `docs/MODS.md` when a decision changes them.

## Talk and docs

- The user writes in Russian: answer and write docs in Russian. Code, identifiers, log lines and code comments in English.
- Few comments, lean code, no hacks; clean up when a part is confirmed working.

## Other mods

- Never code against another mod from memory. Check the exact jar in `pack_mods_dir` (skill `mod-check`, or `javap -cp <jar>`): class names, signatures, where a mechanic is decided. Note what you verified in `docs/MODS.md`.
- Server pack = `C:\.Games\Minecraft\.PrismLauncher\instances\Vestalis\minecraft\mods` (read-only, no new mods allowed on that server). Test instance = MertShpiel; `gradlew deploy` puts our jar into its `mods2` (never `mods3`: shared with Vestalis, and our Synaxis 1.7.0 would replace the server's 1.5.0).
- Synaxis, Sable and Create are required: import them anywhere except `core/`. Synaxis is the one in `libs/maven`; the pack's Synaxis 1.5.0 is NOT on the classpath.
- Anything controllable gets a Synaxis face first (bus port via `PlantPorts.register` + `BlockPlantPort`, or a Device); CC comes second, through the bridge.
- New optional mod: add its jar pattern to `compatJars` in `build.gradle`, a `compat/<mod>/` package and an `Integrations.ENTRIES` line. Its classes are imported only inside `compat/<mod>/`. `core/` stays mod-free and unit-testable.
- Updating Synaxis: drop the jar into `libs/maven/com/verr1/synaxis/<v>/`, add the version to `maven-metadata.xml`, bump `synaxis_version`, re-check the APIs in `docs/SYNAXIS.md`.
- Mixins into other mods go into a per-mod config with `requiredMods`.
- Pure data (profiles, tags, recipes) goes in JSON with a `neoforge:mod_loaded` condition, not Java.

## Build

- `.\gradlew.bat build` → `build/libs/modernarsenal-<version>.jar`; `.\gradlew.bat deploy` to test in MertShpiel.
- Builds take 1–2 min; run them in the background.
- After every build: `powershell -NoProfile -ExecutionPolicy Bypass -File scripts
elaunch.ps1` — closes MertShpiel (window close, kill after 60 s), runs `deploy`, starts Prism into world `икщ` (`-World <name>` for another). Keep the script UTF-8 with BOM.
- `runClient` can't start: Synaxis needs Create, Sable, ldlib2, sable_schematic_api. Test in MertShpiel.
- In-game checks: `latest.log` of MertShpiel, lines `Integrations on: [...]` and `Synaxis bus adapters registered: N`.

## Version

`mod_version` in `gradle.properties`, three numbers (user's rule, 2026-12-27; counted from 0.8.0):
- first: a big, global update. 1.0.0 still lacks crafts and the kinds of ERA;
- second: a new function, the third goes back to 0;
- third: fixes and finishing touches to the current version.

Raise it once per finished update, before its last build; then publish with the skill `publish-telegram`.

## Saving the usage limit

- A Lua script goes into a schematic's Luacuit with `scripts\embed-lua.ps1 -Lua <file> -Device "<name>" [-Schem t-72b3m]`: it backs up, embeds, compares byte for byte and runs `check`. Any session runs it itself; don't send another session a message to do it.
- Routine reading goes to free models: `python C:/.Programs/LiteLLM/ask.py -n -m code "task" <file>`. Use it for long logs (`latest.log`), big `javap` dumps, summaries and "where is X" in long files; don't read the file yourself first. Inputs up to ~10k tokens answer in about a second; ~40k tokens (a 130 KB file) take 20 s–3 min on `code`, and `fast` can time out.
- `-n` numbers the lines, makes the model cite `[file:LINE] code` and checks every citation. `CITATIONS: N/N verified` means the facts hold: don't re-read them, only read the lines you are about to edit. `NOT FOUND` or `none given` means check those yourself. Run long asks in the background. `free` and `code` both land on a reasoning model (nemotron) that can burn its budget and time out on logs: if one ask fails, retry once with `-m fast`, then read it yourself with `awk`/`grep` instead of waiting.
- Renders: `scripts\render-schem.ps1 [-Schem t-72b3m] [-Skip 3]` runs `check`, renders iso, iso2, z+, x- with the 3D page and prints the report line. Close-ups (`--eye`, `--tag`) stay manual. Never send `.env`, keys, Downloads or private data. Keep mod mechanics, schematic edits and multi-file changes to yourself.
- Don't print long listings: filter (`grep`, `head`) before output.

## Physics

Anything that pushes a Sable body goes through Sable's API in its physics step, like wheels and Synaxis do. Keep sable-g-limit (3/2/6 G) in mind for recoil and impulses.
