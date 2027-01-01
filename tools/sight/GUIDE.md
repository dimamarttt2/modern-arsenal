# Sight guide: how to write a gun sight for Modern Arsenal

> **Для человека.** Этот файл целиком отдаётся нейронке (DeepSeek, Gemini, ChatGPT, Claude) вместе со скриншотами прицела или описанием словами. Она отвечает одним JSON.
> 1. Приложи файл и скриншоты, напиши: «Собери прицел по этому гайду», укажи танк, кратности и какой снаряд был заряжен.
> 2. Сохрани ответ как `my_sight.json` и проверь: `node tools/sight/cli.js lint my_sight.json`. Замечания отправь обратно, пока не будет `OK`.
> 3. Посмотреть: брось файл на страницу `tools/sight_view.html`.
>
> Нужно сходство 1 к 1 со скриншотом — раздел 12: программа сама измеряет штрихи и проверяет ответ по пикселям.
>
> В игре: файл кладут в `modernarsenal/sights` (можно в подпапку), в настройках канала открывают выбор прицела, вкладку «Мои файлы»: там поиск по всем папкам, превью и кнопка «Открыть папку», файл можно перетащить прямо в окно или взять откуда угодно кнопкой «Выбрать файл…» и добавить кнопкой «Добавить в папку». Вместо файла можно вписать https-ссылку.
>
> Готовый прицел War Thunder (`.blk` из `UserSights`) переделывать не нужно: мод читает его сам, ссылка на файл ставится туда же, куда и на этот (docs/OPTICS.md, «Прицелы из War Thunder»).
>
> Файл создаёт `node tools/sight/cli.js guide`, руками его не правят.

Everything below is for the AI. Read all of it before you answer.

## Read first: what is settled

**What belongs to the sight and what the game draws itself.** You draw only the sight: what is engraved in the eyepiece or shown by the screen of the real device (reticle, scales, lamps, its own tables and readouts, its masks). The game puts these over your file by itself, never draw them:

| the game's own | where it is (px of the 1080 screen) |
|---|---|
| set range and magnification, "850 m 10x" | top right corner |
| the grey ring with a line: where the gunner looks and the gun is being laid | moves, starts at the centre |
| ammunition table (pierce, blast, m/s), shells, weapon list | bottom right, about x 180..930, y 370..500 |
| list of the station's sights (only with two or more) | bottom left corner |
| frame and range of a locked target, lead cross, laser warning, system wheel | over the target or on demand |

Games the screenshots come from (MTC and others) have their own: a square or a ring where the player looks, a small icon of the hull with a line for the turret, compass, ammunition and speed. They are NOT the sight, even when they stand in the middle of it: never draw them. **If you cannot tell whether something belongs to the sight or to the game, ask the player before you draw it.** Keep the figures of the sight out of those corners. On a screenshot, interface of the game (compass strip, hotbar, ammunition, minimap, chat, tooltips of other mods) is not a part of the sight; a dial or a table that the real device itself shows IS.

**Sight types.** One file for all three ('fixed', 'rising', 'impact'), the scales are drawn in all of them. Reading `sight_view` in a `let` to subtract `side(range)` and `drop(range)` from the marks of a range ladder in 'impact' is allowed and right: it is the only way the ladder stays true when the view turns. The cross itself is never moved by the file. Section 8 has the table and a working example.

**Shells.** Never write a shell's name, speed or place of a mark into the file: the gun of each tank differs.

- An ammunition table lists the rounds one by one: `{shell1_name} {shell1_ammo}` to `shell4` (missing when there is no such round: guard with `has(shell1_ammo)`), the loaded one has `shellN_loaded`. The `*_ammo` of a kind (`ap_ammo`) adds unlike shells of that kind together.
- Names: `{ap_name}`, `{heat_name}`, `{he_name}`, `{mg_name}` (empty text when there is none), the loaded one `{round_name}`. Counts: `ap_ammo`, `heat_ammo`, `he_ammo`, `mg_ammo`.
- A scale of one kind: `"ranges": "AP"` / `"HEAT"` / `"HE"`, of what is loaded: `"gun"`, of the machine gun: `"mg"`. A kind the tank does not carry draws nothing, which is right.
- Guided missiles have no range scale. The game's shells are slow (about 80 to 1500 m/s), so at a high magnification few marks fit on the screen.

**Units.** 

| what | unit in the values | how to show another |
|---|---|---|
| range, altitude | metres, 1 block = 1 m | hundreds of metres on a scale: `{r/100}` |
| target_speed, hull_speed | km/h | m/s: `{round_to(target_speed/3.6, 1)}` |
| heading, hull_heading, turret, elevation, gun_elevation, gun_pitch, roll | degrees | mils of 6000 to a turn, as "07-83": `vars` `"az": "round(mod(heading,360)*6000/360) % 6000"`, then `{floor(az/100):00}-{mod(az,100):00}` |
| places and sizes of figures | px of a 1080 px high screen from the centre | angles: `mil(x)`, `deg(x)` |

**Also.**

- Write the unit next to a figure as the real sight does; if it prints "м/сек", the value must be converted to m/s.
- A value may be missing (no range, no lock): `has(x)`, `or(x, 0)`, or show "---".
- Words of the sight stay in the language of the real device; do not invent words, lamps or readouts it has not.
- The thermal channel uses the same file. There the game itself repaints what you drew black or near black (each of red, green, blue up to #30) into the line colour of the imager: white on white-hot, light blue on ironbow, green on the green screen. So draw the marks black as on the day sight and do not make them white by hand. Repainted: strokes, rings, letters and thin boxes. A filled box or path wider than 12 px both ways is a plate under something and keeps its colour. Any other colour stays as drawn.

## 1. What you make

One JSON object: a list of figures (strokes, boxes, circles, texts). Any number in it may be a formula in quotes, worked out again every frame from the tank: the range set, the round loaded, the turret, the zoom. The mod draws the figures over the picture of the world, so the sight is alive.

Your answer:
- exactly ONE JSON object in ONE code block, whole. No comments in it, no "...", no trailing commas;
- only the fields and names written in this guide. An unknown name is an error, not a wish;
- what moves in the real sight must be a formula. A range scale typed as fixed numbers is wrong even if it looks right: another gun shoots otherwise.

If you were not told the magnifications or the vehicle, take those of the real sight and say so in one line after the code block. Do not ask first.

## 2. The screen

- The unit is a pixel of a screen 1080 px high. [0, 0] is the AIM POINT in the middle. x grows to the right, **y grows DOWN**: 100 px above the centre is y = -100.
- The screen reaches from y -540 to 540; at 16:9 x goes from -960 to 960. The round eyepiece has the radius 540: keep figures within about 500 px of the centre.
- From a screenshot W by H px a point (X, Y) becomes x = (X - W/2) * 1080 / H, y = (Y - H/2) * 1080 / H. If the cross of the sight is not in the middle of the picture, subtract the place of the cross instead of W/2, H/2.
- Degrees turn clockwise. In `arc` 0 is up, 90 right, 180 down.
- Angles. The eyepiece shows 50 degrees whatever the zoom, so an angle a takes tan(a) * 540 * zoom / tan(25°) px. Use `mil` and `deg`, they do it. One mil here is 1/6000 of a turn:

| magnification | 1x | 3x | 5x | 8x | 10x | 12x | 20x |
|---|---|---|---|---|---|---|---|
| 1 mil, px | 1.2 | 3.6 | 6.1 | 9.7 | 12.1 | 14.6 | 24.3 |
| 1 degree, px | 20.2 | 60.6 | 101.1 | 161.7 | 202.1 | 242.6 | 404.3 |

## 3. The head of the file

```
{
  "name": {"en": "1G42 day sight", "ru": "1Г42, дневной"},
  "crew": "gunner",
  "zoom": [3.6, 12],
  "smooth_zoom": false,
  "grows": false,
  "picture": "round",
  "color": "#101010",
  "elements": [ ... ]
}
```

| field | must | meaning |
|---|---|---|
| name | no | names by language; "en" is the main one, give "ru" too |
| zoom | YES | every magnification, small to large. The first is step 1 |
| elements | YES | the figures; later ones lie over earlier ones |
| crew | no | whose: "gunner" (usual), "commander", "station" (remote weapon station) |
| smooth_zoom | no | true: the wheel zooms smoothly from the first to the last magnification |
| grows | no | true: the reticle grows with the zoom, as if drawn on the glass (first focal plane). false (usual): it keeps its size. Scales are right both ways |
| fixed_width | no | with "grows": strokes keep their width while the figure grows |
| picture | no | "round" eyepiece, "rounded" screen, "full" (usual), or a number: width / height of a picture between black sides, e.g. 1.333. Or "textures/<name>.png" laid over the view |
| color | no | colour of figures that have none: "#RRGGBB", or "palette": the line colour of the picture, black in the day one. Black follows the thermal palette by itself; write a colour only where the real sight shows one |
| tv | no | true: the day picture is a black and white TV camera. A short form of a `look.day`, see below |
| look | no | how the sight tones the picture itself and gives its thermal its own colours, see "The picture's look" below |
| manual_elevation | no | true: no laying computer. The gun stays parallel to the line of sight and the gunner lays a sinking mark on the target (TPD-K1) |
| vars | no | {"name": "formula"} values used by many figures. A later one may use earlier ones |
| note | no | words for people |

### The picture's look

`look` colours what is seen THROUGH the sight, not its figures. A monitor's map paints what this sight has seen the same way. Both parts are optional.

```json
"look": {
  "day": { "saturation": 0.0, "lift": 0.30, "gain": 0.80, "tint": "#FF9090", "grain": 0.03, "vignette": 0.35 },
  "thermal": { "colors": ["#000000", "#601000", "#FF4020", "#FFE0C0"] }
}
```

Each colour of the day picture becomes `tint × (lift + gain × mix(grey, colour, saturation))`.

| look.day | from..to | usual | meaning |
|---|---|---|---|
| saturation | 0..2 | 1 | 0: black and white, 1: as it is |
| lift | -1..1 | 0 | added brightness: dark places turn grey, a washed out camera |
| gain | 0..4 | 1 | contrast |
| tint | "#RRGGBB" | "#FFFFFF" | the picture is multiplied by it: "#FF9090" reddens, "#90FF90" greens |
| grain | 0..1 | 0 | noise |
| vignette | 0..1 | 0 | darker corners |

`"tv": true` is the same as `"day": {"saturation": 0, "lift": 0.3, "gain": 0.8, "grain": 0.03, "vignette": 0.35}`.

`look.thermal.colors`: 2 to 8 colours from cold to hot, spread evenly. They replace the palette the player picks with a key. Without `thermal` the game's white hot, ironbow and green stay. Write `look` only when the sight really looks so, or when you are asked to.

## 4. Figures

Every figure is {"type": ..., its own fields, common fields}. Coordinates may all be formulas.

**line** — a straight stroke. `from` [x, y], `to` [x, y].
```json
{"type":"line","from":[-40,0],"to":[-10,0],"width":2}
```

**lines** — many fixed strokes in one figure: `lines` [[x0, y0, x1, y1, width], ...], the width may be left out.
```json
{"type":"lines","lines":[[-40,0,-10,0,2],[10,0,40,0,2],[0,10,0,40]]}
```

**path** — a broken line through `points` [[x, y], ...]. `closed` true joins the end to the start; `fill` true fills it (convex shapes only: split others).
```json
{"type":"path","points":[[-6,12],[0,0],[6,12]],"width":2}
```

**box** — a rectangle `box` [x0, y0, x1, y1], FILLED unless `fill` is false.
```json
{"type":"box","box":[-60,200,60,240],"fill":false,"width":2}
```

**boxes** — many filled rectangles: `boxes` [[x0, y0, x1, y1], ...].
```json
{"type":"boxes","boxes":[[-50,-1,-48,1],[48,-1,50,1]]}
```

**circle** — a ring round `at` [x, y] of radius `r`. `fill` true makes a disc. `arc` [from, to] draws a part: degrees clockwise from the top (0 up, 90 right). `ry` makes an ellipse, `r` across and `ry` up (it takes no arc).
```json
{"type":"circle","at":[0,0],"r":30,"arc":[-45,45],"width":2}
```

**text** — words with live values in braces. `at` is the middle of the text (`align` "left" / "right": its left / right end, always the middle in height), `size` the line height in px: a capital is 7/9 of it high, a letter or digit takes about 0.67 of it across. `max_width` shrinks a long text to fit.
```json
{"type":"text","at":[0,220],"size":28,"text":"{or(range,0):0000}","align":"center"}
```

**image** — a picture `texture` stretched over `box`. A picture of your own lies beside the sight as "textures/<name>.png" (small latin letters, digits, _). Prefer strokes: a picture does not follow the gun.
```json
{"type":"image","texture":"textures/scratches.png","box":[-540,-540,540,540]}
```

There is no "use", "scale", "fit", "replaces" or "ignored" in a finished sight. Those belong to section 12 only.

## 5. Fields every figure may have

| field | meaning |
|---|---|
| color | "#RRGGBB" or "palette" |
| width | of strokes, px; 2 if left out |
| opacity | 0..1 |
| when | a condition: the figure shows only while it is true. "ready", "round=='AP' and range>500" |
| steps | [1] only at the first magnification, [1, 2] at these. Left out: at all |
| place | what its [0, 0] is. "reticle" (usual): the aim point; grows with "grows". "screen": the middle of the screen, never grows: displays, lamps, tapes. "target": the locked target. "lead": where to aim to hit it. "gaze": where the gunner looks. The last three show only while there is such a point |
| repeat | copies, see below |
| let | {"x": "formula"} values of this figure only; may use the repeat names and earlier ones of let |
| turn | {"by": "degrees, clockwise", "about": [x, y]}; about [0, 0] if left out |
| move | [dx, dy] shifts it AFTER turning. Draw a thing round [0, 0], turn it, move it to its place |
| mirror | "x" adds a copy left-right, "y" up-down, "xy" all four corners (done before turning) |
| scale | makes the whole figure larger from its [0, 0]: 1.5, or a formula |
| clip | a window: {"box": [x0, y0, x1, y1]}, {"circle": [x, y, r]}, {"ellipse": [x, y, rx, ry]}, or a list of them. Only what is inside all of them shows. The window itself does not turn or move. A text shows whole or not at all, by its middle |
| drawn_at | with "grows": the magnification the numbers were measured at; the first of its steps if left out |
| note | words for people |

Order for one copy: mirror, turn, move, scale and zoom, clip.

**repeat** makes a copy for every value of a name you choose; several names make every pair:
- {"r": [200, 4000, 200]} from, to, step: r = 200, 400 ... 4000. The three may be formulas;
- {"s": {"in": ["N", "E", "S", "W"]}} listed values, numbers or words;
- {"r": {"ranges": ...}} the marks of a range scale, section 8.

A figure makes 2000 copies at most.

## 6. Formulas

A number, or a formula in quotes: `"10+drop(r)"`, `"round=='HE' ? 5 : 0"`.
- Operators, tight to loose: `- not` · `* / %` · `+ -` · `< > <= >= == !=` · `and` · `or` · `a ? b : c`. Brackets as usual: `not` takes only the next word, so write `not (round=='AP')`. % is never negative.
- Words stand in single quotes: `round=='AP'`. + joins words.
- `or` between values is a condition; the function `or(a, b)` gives a, or b when a is missing. Do not mix them up.
- **Missing values.** Some values are not there all the time: `range` before one is set, `target_range` without a lock, `drop(r)` where the round never gets. A sum with a missing value is missing, a comparison with it is false, and a figure with a missing number is NOT drawn. Write `or(range, 0)` where it must stay.
- There are no loops, assignments, powers or arrays, and no functions but those of section 7.

**Texts.** Braces hold a formula, with a number format after a colon if you like: zeros are the least digits, .0 the decimals, + always shows the sign. In the state "range 850, AP loaded, no target, 10x":

| text | shows |
|---|---|
| `{range}` | 850 |
| `{range:0000}` | 0850 |
| `{range/1000:0.0}` | 0.9 |
| `{target_range:0000}` | ---- |
| `{or(target_range, 0):0000}` | 0000 |
| `{elevation:+00.0}` | +01.5 |
| `{heading:000}` | 047 |
| `{hour:00}:{minute:00}` | 14:05 |
| `{ready ? 'READY' : ''}` | READY |
| `{round=='AP' ? 'SABOT' : round}` | SABOT |
| `{zoom:0.0}x` | 10.0x |
| `{sensor('fuel'):000}` | 075 |

## 7. Values and functions

Values (metres and blocks are the same):

| name | e.g. | meaning |
|---|---|---|
| range | 850 | range set or lased, metres; missing until there is one |
| zoom | 10 | magnification now |
| step | 1 | number of the zoom step now, from 1 |
| fov | 5.3 | vertical field of view, degrees |
| drawn_zoom | 10 | magnification the element was drawn for |
| heading | 47 | compass heading of the sight, 0..360 |
| elevation | 1.5 | sight above the horizon, degrees |
| roll | 0 | tilt of the sight with the turret, degrees, right side down is plus; "-roll" keeps a figure level with the horizon |
| hull_roll | 0 | the same of the hull |
| hull_pitch | 0 | the hull nose above the horizon, degrees |
| turret | 30 | turret from the hull, degrees clockwise, -180..180 |
| turret_min | -120 | how far the turret turns to the left, degrees as in turret; missing when it turns all round |
| turret_max | 120 | the same to the right; past 180 when the arc goes through the rear |
| gun_elevation | 2 | barrel above the horizon, degrees |
| gun_pitch | 2 | barrel above the deck of the hull, degrees; the angle that gun_min and gun_max limit |
| gun_min | -6 | lowest gun_pitch the drive of the gun allows, degrees; missing when it has no limits |
| gun_max | 14 | the highest one; missing like gun_min |
| hull_speed | 24 | vehicle speed, km/h |
| guns_ready | 4 | guns of the battery laid and able to fire |
| guns_total | 9 | guns taking part in the battery, 0 when it is off |
| round_short | APFSDS | short name of the loaded round, empty when none |
| shell1_name | APFSDS | short name of the round under digit 1 of the game list |
| shell1_ammo | 55 | how many of it there are |
| shell1_loaded | true | it is the one in the gun or going there |
| shell2_name | AP | short name of the round under digit 2 of the game list |
| shell2_ammo | 60 | how many of it there are |
| shell2_loaded | false | it is the one in the gun or going there |
| shell3_name | HE | short name of the round under digit 3 of the game list |
| shell3_ammo | 63 | how many of it there are |
| shell3_loaded | false | it is the one in the gun or going there |
| shell4_name | HEAT | short name of the round under digit 4 of the game list |
| shell4_ammo | 8 | how many of it there are |
| shell4_loaded | false | it is the one in the gun or going there |
| sight_view | fixed | sight type the player chose: 'impact' (screen centre is the impact point, nothing to lower), 'fixed' (nothing moves unless the sight moves it), 'rising' (the game slides the reticle down to the impact point) |
| target_range | 820 | range to the locked target, metres; missing without a lock |
| target_speed | 18 | its speed, km/h; missing without a lock |
| pierce | 180 | armour the loaded round goes through |
| blast | 0 | its explosion power |
| speed | 420 | its muzzle speed, m/s |
| ammo | 22 | rounds of the loaded kind left in reach; missing when unknown |
| reload | 0.6 | loading done, 0..1; 1 when loaded |
| queue | 0 | rounds asked for and not loaded yet |
| weapon | 1 | number of the chosen weapon |
| weapons | 2 | how many weapons the channel has |
| channel | 1 | number of the channel looked through |
| channels | 2 | how many channels the sight has |
| laser_bearing | 70 | where a laser on the vehicle comes from, degrees right of the sight; missing without one |
| seconds | 0 | a clock running in seconds, for blinking: seconds % 1 < 0.5 |
| hour | 14 | the player's clock, 0..23 |
| minute | 5 | 0..59 |
| second | 9 | 0..59 |
| day | 28 | day of the month |
| month | 12 | 1..12 |
| year | 2026 | four digits |
| round | AP | kind of the loaded round: 'AP', 'HEAT', 'HE' or '' when none |
| round_local | AP | the same, short, in the player's language |
| round_name | APFSDS Shot | full name of the loaded round |
| ap_name | APFSDS | short name of the piercing round there is, to label its scale; '' when none |
| heat_name | HEAT | the same, shaped charge |
| he_name | HE | the same, high explosive |
| mg_name | 7.62 | calibre of the coaxial machine gun; '' when none |
| ap_ammo | 22 | piercing rounds within reach of the loading arms; missing without arms |
| heat_ammo | 8 | the same, shaped charge |
| he_ammo | 12 | the same, high explosive |
| mg_ammo | 750 | rounds in the machine gun belt; missing without a gun |
| mg_heat | 0.3 | how hot the machine gun is, 0..1; missing without a gun |
| mg_overheated | false | the machine gun is too hot to fire |
| mg_rpm | 800 | its rounds a minute |
| missiles | 2 | missiles ready in the chosen launcher; missing when the weapon is not one |
| missile_tubes | 2 | its tubes |
| altitude | 74 | height of the sight in the world, blocks |
| hull_heading | 90 | compass bearing of the hull front, degrees |
| drive | true | the channel turns its bearings itself |
| autoalign | true | the turret turns to a laser on the vehicle |
| weapon_name | Gun 1 | the chosen weapon's name as the player gave it |
| channel_name | Gunner | the channel's name as the player gave it |
| ready | true | the gun is laid on the aim point |
| loaded | true | a round is in the breech |
| locked | true | the sight follows a target |
| laser | false | a laser shines on the vehicle |
| missile | false | that laser guides a missile |
| thermal | false | the thermal picture is on |

What the game gives: every value above comes from the vehicle by itself, nothing to set up. One that is not known (no lock, no loading arms, no gun) is missing: show it with `or(ammo, '-')`, or hide the figure with `when`. A count of rounds is `ap_ammo`, `heat_ammo`, `he_ammo`, `mg_ammo`; the name beside it is `ap_name`, `heat_name`, `he_name`, `mg_name` ('' when there is none). `sensor('name')` is only for numbers the game does not have (rate of fire, fuel): the owner's computer script writes them, so always give a default, `or(sensor('rpm'), 80)`. There is no other value or function than these: do not invent names.

Functions. Those of the flight are worked out from the real round in the real gun, its charge, drag and gravity, and from where the sight stands against the barrel. Results in px are for the magnification now. The outcomes are for 10x and a sample gun:

| function | e.g. | gives | meaning |
|---|---|---|---|
| drop | `drop(1000)` | 684.68 | drop(r): px the loaded round falls below the line of sight at r metres |
| side | `side(300)` | -12.46 | side(r): px its flight passes right of the line of sight at r |
| drop_of | `drop_of('HE', 1000)` | 1776.19 | drop_of('HEAT', r): like drop, for the round of this kind ('AP', 'HEAT', 'HE') whatever is loaded; for sights with a scale per round |
| side_of | `side_of('HE', 300)` | -12.46 | side_of('HEAT', r): like side, for the round of this kind |
| time | `time(1000)` | 2.41 | time(r): seconds it flies to r metres |
| lead | `lead(40, 1000)` | 310.07 | lead(kmh, r): px to aim ahead of a target crossing at kmh at r metres |
| mg_drop | `mg_drop(800)` | 1127.61 | mg_drop(r): like drop, for the coaxial machine gun |
| mg_side | `mg_side(300)` | 18.42 | mg_side(r): like side, for the machine gun |
| tall | `tall(2.7, 1000)` | 31.27 | tall(h, r): px an object h metres high takes at r metres |
| mil | `mil(5)` | 60.64 | mil(x): px of x mils (1/6000 of a turn) |
| deg | `deg(1)` | 202.14 | deg(x): px of x degrees |
| sensor | `sensor('fuel')` | 75 | sensor('fuel'): a number a Luacuit or computer script of the vehicle writes to the channel under this name; missing until it does |
| or | `or(range, 0)` | 850 | or(a, b): a, or b when a is missing |
| has | `has(target_range)` | no | has(a): whether a is there |
| if | `if(ready, 'GO', 'WAIT')` | GO | if(cond, a, b) |
| min | `min(range, 400)` | 400 | min(a, b): the smaller |
| max | `max(range, 1000)` | 1000 | max(a, b): the larger |
| abs | `abs(-7)` | 7 | abs(x): without the sign |
| floor | `floor(7.8)` | 7 | floor(x): down to a whole number |
| ceil | `ceil(7.2)` | 8 | ceil(x): up to a whole number |
| round_to | `round_to(873, 50)` | 850 | round_to(x, step): to the nearest multiple of step |
| mod | `mod(-30, 360)` | 330 | mod(a, b): never negative |
| wrap | `wrap(350)` | -10 | wrap(a): an angle as -180..180 |
| sqrt | `sqrt(2)` | 1.41 | sqrt(x): square root |
| sin | `sin(30)` | 0.5 | sin(degrees) |
| cos | `cos(60)` | 0.5 | cos(degrees) |
| tan | `tan(45)` | 1 | tan(degrees) |
| atan2 | `atan2(1, 1)` | 45 | atan2(y, x): degrees |

## 8. Range scales

The guns of this mod are Create Big Cannons: a shell may leave at 80 m/s or at 1500 m/s, and the sight may stand 10 blocks above or beside the barrel. So a scale never holds places of marks, only the rule: `drop(r)` px below the aim point (`y`) and `side(r)` px to the right (`x`).

**Hard rules for range scales. Breaking any one of them makes the sight wrong:**

1. A range scale NEVER lies on an angular scale. Where an axis with mil / deg ticks or a cross runs, no range marks: put them in their own column at least 90 px to the side. If the real sight has its range scale on the vertical axis, then do NOT draw the lower half of the angular axis at all: draw only the range marks there. Both on one line look like one dead ruler.
2. A range scale must be told apart at a glance: its digits are hundreds of metres ("{r/100}"), it has the round's name (`{ap_name}`, `{he_name}`...) and a zero stroke AT its own zero line, at its own x.
3. ONE file for the day and the thermal channel. Never make a second version with other scales or other places: the only difference the player expects is the picture. Where something must differ, use `thermal` in a `when`.
4. No `when` on drop, side, range or `sight_view` for a scale, no `steps` on a range scale, no `min` / `max` on y: the loop itself drops the marks that do not fit, at every magnification.
5. A scale AT the cross (x about 0) is where the gunner lays the target, so it goes aside exactly as far as the shell does: x = `side(r)` with NO `side` field and NO `min` / `max`. The sight may stand blocks away from the gun, and then that is hundreds of px at 10x. Only a column beside the cross, read by height alone, may limit its lean.
6. `room` reaches as far as the free field: from a zero line at y to the lower edge it is 500 - y.
7. Before you answer, go through EVERY magnification of "zoom" and three guns (160, 300, 1000 m/s): at each of the nine the column must be visible by itself, readable and overlapping nothing. The game's shells are slow, so at a high magnification only the near marks fit; that is correct.

**Sight types. One file must work in all three:** the player chooses the type, you read it as `sight_view`. Every range scale is drawn in all three, except a lower ladder in 'rising', where the reticle slides over it: `"when":"sight_view!='rising'"`.

| sight_view | what the game does | what the file has to do |
|---|---|---|
| 'fixed' | nothing moves | nothing: the gunner lays the mark of the range on the target |
| 'rising' | everything on the reticle (no "place") slides down to the impact height of the set range, T-72 style | keep the scales `"place":"screen"`, so they stay put |
| 'impact' | the view itself turns, the screen centre is the impact point of the set range | move the marks of the lower ladder with the view: subtract `side(range)` and `drop(range)`, as below |

- Cross, axes and centre mark: no "place" and no `when`. NEVER move them by `drop(range)`: the game does it.
- A half axis where the lower ladder runs is not drawn at all.
- In 'rising' the game moves the reticle only up and down; a short tick on the reticle at x = `side(or(range,0))`, the only thing with a `when` on `sight_view`, shows where the shell goes aside.

A lower ladder and an upper T-72 range scale that rolls under a fixed index:

```json
{"type":"line","place":"screen","repeat":{"r":{"ranges":"gun","every":[500,100],"last":4000,"room":[0,460],"gap":[3,14],"zero":false}},"let":{"x":"side(r)-(sight_view=='impact' ? or(side(range),0) : 0)","y":"drop(r)-(sight_view=='impact' ? or(drop(range),0) : 0)"},"from":["x-11","y"],"to":["x+11","y"]},
{"type":"text","place":"screen","repeat":{"r":{"ranges":"gun","every":[500,100],"last":4000,"room":[0,460],"gap":[3,14],"zero":false}},"let":{"x":"side(r)-(sight_view=='impact' ? or(side(range),0) : 0)","y":"drop(r)-(sight_view=='impact' ? or(drop(range),0) : 0)"},"at":["x-34","y"],"size":14,"text":"{r/100}"},
{"type":"line","from":["or(side(or(range,0)),0)",-10],"to":["or(side(or(range,0)),0)",10],"width":2,"when":"sight_view=='rising'"},
{"type":"path","place":"screen","points":[[-8,-376],[0,-362],[8,-376]]},
{"type":"line","place":"screen","repeat":{"i":[0,40,1]},"let":{"x":"(i*100-or(range,0))*0.6"},"from":["x",-360],"to":["x","i%5==0 ? -340 : -350"],"when":"abs(x)<260"},
{"type":"text","place":"screen","repeat":{"i":[0,40,5]},"let":{"x":"(i*100-or(range,0))*0.6"},"at":["x",-322],"size":16,"text":"{i}","when":"abs(x)<260"}
```

**What the gunner sees in the game** (write the scales with this in mind):

- The view looks along the barrel. The mark of range r, `side(r)` / `drop(r)` from the screen centre, is where the shell lands at r metres: below AND aside, because the sight stands beside the gun. Both can be hundreds of px at a high magnification.
- The grey circle is the game's own: the point the gunner aims at, and the fire control lays the gun onto it. Do not draw it and do not put figures that would be mistaken for it.
- The player may choose a sight type with a moving reticle: then everything placed on the reticle slides down to the impact point of the set range. A range scale already counts the fall, so give its figures `"place": "screen"`, or the fall is counted twice.
- A sight file on the player's computer is read again as soon as it is saved: change it and look.

Which ranges get a mark is picked by the scale too:

```json
{"type":"line","repeat":{"r":{"ranges":"gun","every":[500,100],"last":3000,"room":[20,380],"gap":[4,16],"show":0,"zero":false}},"from":["side(r)-10","drop(r)"],"to":["side(r)+10","drop(r)"]}
```

| field of the loop | meaning |
|---|---|
| ranges | whose flight: "gun" (what is loaded), "mg" (coaxial machine gun), "AP", "HEAT", "HE" (that round, loaded or not). Use the matching functions: drop / side, mg_drop / mg_side, drop_of('HEAT', r) / side_of('HEAT', r) |
| every | metres between marks on the real sight, long marks first, each a part of the first: [500, 100]. Up to three lengths: [1000, 500, 100] |
| last | the furthest mark of the real sight, metres |
| room | [px behind the zero line, px ahead of it] the scale may take before it runs into something; ahead is where the marks go. [540, 540] if left out |
| gap | [least px between short marks, least px between long ones]; [3, 12] if left out. The second must be at least the height of the digits |
| side | [px left, px right] the marks may lean, for a scale beside the cross; use the same limits in x: "-230+max(-20, min(20, side(r)))" |
| show | 0 the long marks, 1 the shorter, 2 the shortest; left out: all |
| zero | false: no mark at range 0 |

With a gun like the real one the marks are those of the real sight. A shell that falls sooner gets the same pattern at finer ranges (100 / 20 m instead of 500 / 100), a flat one coarser. Ranges it cannot reach get no mark. So the digits must be made from r: `"{r/100}"`, never typed.

One scale is therefore three figures with the SAME loop: long strokes (show 0), short strokes (show 1), digits (show 0).

- **Below the cross**, the target is laid on the mark: y = `drop(r)`, x = `side(r)`.
- **Upwards from a base line** (1G42, Leclerc), a line or an arrow is raised to the mark: y = `-164-drop(r)`, the level line at `-164-drop(or(range,0))`.
- **A scale per round:** one with "AP", one with "HEAT" and so on, always seen. Or one place for all with `"when": "round=='AP'"`.
- **Rangefinder by height** (steps that shrink with range): `tall(2.7, r)`. **Funnel by width**: half its gap is `tall(6.4, r)/2`.
- **Lead marks** left and right: `lead(v, or(range, 1000))`, v in km/h.

### Copying a scale from a screenshot

A scale on a screenshot shows the marks of ONE real gun. Do not copy their places and do not write `"r": [200, 3000, 200]`: that scale is fixed and wrong for every other shell. Read only four things and put them into a "ranges" loop:

1. `every`: metres between the long marks, then between the short ones. Digits 2 4 6 8 with one short stroke between them: [200, 100].
2. `last`: the biggest digit times 100.
3. `room`: px the scale takes behind and ahead of its zero line.
4. which round it belongs to (`ranges`), and where its column stands (x) and its zero line (y).

Then write three figures with the same loop: long strokes, short strokes, digits.

**Columns beside the cross, one per round (Leclerc).** Zero line at y -108, marks rise from it:

```json
{"type":"line","repeat":{"r":{"ranges":"AP","every":[1000,100],"last":4000,"side":[30,5],"room":[7,290],"gap":[1.4,14.8],"show":0,"zero":false}},"from":["216+max(-30, min(5, side_of('AP',r)))","-108-drop_of('AP',r)"],"to":["270+max(-30, min(5, side_of('AP',r)))","-108-drop_of('AP',r)"],"width":2},
{"type":"line","repeat":{"r":{"ranges":"AP","every":[1000,100],"last":4000,"side":[30,5],"room":[7,290],"gap":[1.4,14.8],"show":1}},"from":["216+max(-30, min(5, side_of('AP',r)))","-108-drop_of('AP',r)"],"to":["243+max(-30, min(5, side_of('AP',r)))","-108-drop_of('AP',r)"],"width":2},
{"type":"text","repeat":{"r":{"ranges":"AP","every":[1000,100],"last":4000,"side":[30,5],"room":[7,290],"gap":[1.4,14.8],"show":0,"zero":false}},"at":["283+max(-30, min(5, side_of('AP',r)))","-108-drop_of('AP',r)"],"size":14,"text":"{r/100}"},
{"type":"line","from":[216,-108],"to":[270,-108],"width":2},
{"type":"text","at":[243,-91],"size":15,"text":"{ap_name}"}
```

**Ladders rising from a level line that moves with the set range (1G42).** Zero at y -164, a column per round; the long level line stands at the range set:

```json
{"type":"line","repeat":{"r":{"ranges":"AP","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":0,"zero":false}},"from":["-230+max(-20, min(20, side_of('AP',r)))-10","-164-drop_of('AP',r)"],"to":["-230+max(-20, min(20, side_of('AP',r)))+10","-164-drop_of('AP',r)"],"width":1.4},
{"type":"line","repeat":{"r":{"ranges":"AP","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":1}},"from":["-230+max(-20, min(20, side_of('AP',r)))-5","-164-drop_of('AP',r)"],"to":["-230+max(-20, min(20, side_of('AP',r)))+5","-164-drop_of('AP',r)"],"width":1.4},
{"type":"text","repeat":{"r":{"ranges":"AP","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":0,"zero":false}},"at":["-230+max(-20, min(20, side_of('AP',r)))-24","-164-drop_of('AP',r)"],"size":11,"text":"{r/100}"},
{"type":"line","repeat":{"r":{"ranges":"HE","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":0,"zero":false}},"from":["80+max(-20, min(20, side_of('HE',r)))-10","-164-drop_of('HE',r)"],"to":["80+max(-20, min(20, side_of('HE',r)))+10","-164-drop_of('HE',r)"],"width":1.4},
{"type":"line","repeat":{"r":{"ranges":"HE","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":1}},"from":["80+max(-20, min(20, side_of('HE',r)))-5","-164-drop_of('HE',r)"],"to":["80+max(-20, min(20, side_of('HE',r)))+5","-164-drop_of('HE',r)"],"width":1.4},
{"type":"text","repeat":{"r":{"ranges":"HE","every":[400,200],"last":3000,"side":[20,20],"room":[0,330],"gap":[4,14],"show":0,"zero":false}},"at":["80+max(-20, min(20, side_of('HE',r)))-24","-164-drop_of('HE',r)"],"size":11,"text":"{r/100}"},
{"type":"line","from":[-490,"-164-or(drop(or(range,0)),0)"],"to":[490,"-164-or(drop(or(range,0)),0)"],"width":1.2,"place":"screen"}
```

## 9. Magnifications

- `"zoom": [4, 12]`: the player switches between them. `drop`, `mil`, `deg`, `tall`, `lead` follow the zoom by themselves; plain numbers do not.
- A scale drawn only at the large magnification: `"steps": [2]`. Corners that show the field of the next step: recipe next_field.
- `"grows": true` with `"drawn_at": 12`: numbers measured on a 12x screenshot; at 4x everything is three times smaller.
- An even angular scale must be `mil(...)` or `deg(...)`, not px, or it lies at the other magnification.

## 10. Recipes: copy the nearest and change its numbers

**readout** — Number and text displays, a lamp, a plate that shows only sometimes
```json
{"type":"text","at":[40,465],"size":45,"text":"{or(range,0):0000}","color":"#E01010","place":"screen"}
{"type":"text","at":[-100,465],"size":45,"text":"{round=='AP' ? 'SABOT' : round}","color":"#E01010","place":"screen"}
{"type":"box","box":[-277,445,-237,485],"color":"#22C032","place":"screen","when":"ready"}
```

**range_scale_down** — Range scale below the cross (spacing grows): the gunner puts the target on the mark of its range
```json
{"type":"line","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":0,"zero":false}},"from":["side(r)-5","drop(r)"],"to":["side(r)+10","drop(r)"],"width":1.5}
{"type":"line","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":1}},"from":["side(r)-5","drop(r)"],"to":["side(r)+5","drop(r)"],"width":1.5}
{"type":"text","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":0,"zero":false}},"at":["side(r)+22","drop(r)"],"size":11,"text":"{r/100}"}
```

**range_scale_up** — Range scale above a base line, one per kind of round, with a level line that slides to the range set (1G42, TPD). This one leans: each mark stands further right
```json
{"type":"line","repeat":{"r":{"ranges":"AP","every":[1000,200],"last":3000,"room":[20,350],"zero":false}},"from":["-237+(r-200)*0.064","-164-drop(r)"],"to":["-226+(r-200)*0.064","-164-drop(r)"],"when":"round=='AP'"}
{"type":"line","repeat":{"r":{"ranges":"HE","every":[1000,200],"last":4000,"room":[20,350],"zero":false}},"from":[70,"-164-drop(r)"],"to":[92,"-164-drop(r)"],"when":"round=='HE'"}
{"type":"line","from":[-490,"-164-drop(or(range,0))"],"to":[490,"-164-drop(or(range,0))"],"width":1.5}
```

**mg_scale** — Scale of the coaxial machine gun
```json
{"type":"line","repeat":{"r":{"ranges":"mg","every":[200,100],"last":1800,"zero":false}},"from":["mg_side(r)","mg_drop(r)"],"to":["mg_side(r)+(r%200==0 ? 22 : 11)","mg_drop(r)"],"width":1}
```

**range_mark** — An aiming mark that sinks to where the round falls at the range set
```json
{"type":"path","points":[[-10,"drop(or(range,0))+14"],[0,"drop(or(range,0))"],[10,"drop(or(range,0))+14"]],"width":2}
```

**lead_marks** — Side marks for a crossing target, every 10 km/h both ways, every 20 a chevron
```json
{"type":"line","repeat":{"v":[10,40,10]},"when":"v%20!=0","from":["lead(v, or(range,1000))",0],"to":["lead(v, or(range,1000))",9],"mirror":"x"}
{"type":"path","repeat":{"v":[20,40,20]},"let":{"x":"lead(v, or(range,1000))"},"points":[["x-6",16],["x",0],["x+6",16]],"mirror":"x"}
{"type":"text","repeat":{"v":[10,40,10]},"at":["lead(v, or(range,1000))",-8],"size":9,"text":"{v}","mirror":"x"}
```

**mil_scale** — Even scale: marks every 5 mils, long every 10. If only the px step is known, write x as i*25
```json
{"type":"line","repeat":{"i":[-6,6,1]},"when":"i!=0","from":["mil(i*5)",0],"to":["mil(i*5)","i%2==0 ? 14 : 8"],"width":1.5}
{"type":"text","repeat":{"i":[-6,6,2]},"when":"i!=0","at":["mil(i*5)",24],"size":10,"text":"{abs(i*5)}"}
```

**stadia** — Rangefinder scale by the height of the target (spacing or step heights shrink with range): a 2.7 m tank between the base line and the step
```json
{"type":"line","from":[134,217],"to":[294,217],"width":1.5}
{"type":"line","repeat":{"i":[0,9,1]},"let":{"r":"3000-i*200","x":"140+i*16.4"},"from":["x-6","217-tall(2.7,r)"],"to":["x+6","217-tall(2.7,r)"]}
{"type":"text","repeat":{"i":[0,9,1]},"let":{"r":"3000-i*200","x":"140+i*16.4"},"at":["x","202-tall(2.7,r)"],"size":9,"text":"{r/100}"}
```

**range_dial** — A disc that turns the range under a fixed index at the bottom: 6.8 degrees a kilometre, a mark every 200 m
```json
{"type":"line","repeat":{"r":[0,4000,200]},"from":[0,-190],"to":[0,"r%1000==0 ? -170 : -180"],"turn":{"by":"(or(range,0)-r)*0.0068","about":[0,-600]},"place":"screen"}
{"type":"text","repeat":{"k":[0,4,1]},"at":[0,-160],"size":14,"text":"{k}","turn":{"by":"(or(range,0)-k*1000)*0.0068","about":[0,-600]},"place":"screen"}
{"type":"line","from":[0,-200],"to":[0,-190],"width":3,"place":"screen"}
```

**heading_tape** — A tape that slides under an index: compass, 4 px a degree, inside a box 400 px wide
```json
{"type":"line","repeat":{"a":[0,355,5]},"let":{"x":"wrap(a-heading)*4"},"when":"abs(x)<200","from":["x",-480],"to":["x","a%10==0 ? -465 : -472"],"place":"screen"}
{"type":"text","repeat":{"a":[0,350,10]},"let":{"x":"wrap(a-heading)*4"},"when":"abs(x)<190","at":["x",-455],"size":14,"text":"{a/10:00}","place":"screen"}
{"type":"box","box":[-200,-490,200,-445],"fill":false,"place":"screen"}
```

**turret_clock** — Turret against the hull: the gun points up, the hull turns
```json
{"type":"box","box":[-14,-22,14,22],"fill":false,"turn":{"by":"-turret","about":[0,0]},"place":"screen","note":"move it: add the offset to every coordinate and to about"}
{"type":"line","from":[0,0],"to":[0,-34],"width":3,"place":"screen"}
```

**horizon** — Elevation ladder with a horizon, tilted with the vehicle
```json
{"type":"line","repeat":{"a":[-20,20,5]},"let":{"y":"deg(elevation-a)"},"when":"abs(y)<300","from":[60,"y"],"to":["a==0 ? 160 : 100","y"],"turn":{"by":"-roll","about":[0,0]},"mirror":"x","place":"screen"}
```

**funnel** — Rangefinder funnel: the width of a 6.4 m wide target against its range, the range growing evenly upwards by 0.05 px a metre from the base line at y -60. Points of it: half width = tall(width, r)/2 at height r
```json
{"type":"line","repeat":{"r":[400,2950,50]},"from":["tall(6.4,r)/2","-60-r*0.05"],"to":["tall(6.4,r+50)/2","-60-(r+50)*0.05"],"width":1,"mirror":"x","turn":{"by":"-roll"}}
```

**level** — A builder's level: a dome (an ellipse cut by its lower edge), a bubble that rolls about a point below it with the tilt of the hull and stops at the end of the glass
```json
{"type":"circle","at":[0,-400],"r":90,"ry":60,"fill":true,"color":"#343434","clip":{"box":[-90,-470,90,-410]},"place":"screen"}
{"type":"circle","at":[0,-468],"r":45,"fill":true,"color":"#003C3A","turn":{"by":"max(-50, min(50, -hull_roll))","about":[0,-360]},"clip":[{"ellipse":[0,-400,90,60]},{"box":[-90,-470,90,-410]}],"place":"screen"}
```

**bar** — A bar that fills: loading of the gun
```json
{"type":"box","box":[300,400,"300+120*reload",410],"place":"screen","when":"reload<1"}
{"type":"box","box":[300,400,420,410],"fill":false,"width":1,"place":"screen"}
```

**blink** — A blinking warning and a pointer to where the laser comes from
```json
{"type":"text","at":[0,-300],"size":30,"text":"LASER","color":"#FF2020","place":"screen","when":"laser and seconds%1<0.5"}
{"type":"path","points":[[-10,-240],[0,-258],[10,-240]],"turn":{"by":"laser_bearing","about":[0,0]},"color":"#FF2020","place":"screen","when":"laser"}
```

**target_box** — A frame that follows the locked target, and the point to lead it
```json
{"type":"line","from":[-24,-16],"to":[-12,-16],"mirror":"xy","place":"target"}
{"type":"line","from":[-24,-16],"to":[-24,-6],"mirror":"xy","place":"target"}
{"type":"text","at":[0,30],"size":14,"text":"{target_range}","place":"target"}
{"type":"circle","at":[0,0],"r":6,"place":"lead"}
```

**next_field** — Corners around what the next zoom step will show (here a 4:3 picture)
```json
{"type":"line","steps":[1],"from":["-720*4/12","-540*4/12"],"to":["-720*4/12+45","-540*4/12"],"mirror":"xy"}
{"type":"line","steps":[1],"from":["-720*4/12","-540*4/12"],"to":["-720*4/12","-540*4/12+50"],"mirror":"xy"}
```

## 11. A whole sight

```json
{
  "name": {"en":"Example gunner sight","ru":"Пример прицела наводчика"},
  "crew": "gunner",
  "zoom": [4,12],
  "grows": false,
  "picture": "round",
  "color": "#101010",
  "vars": {"set":"or(range,0)"},
  "elements": [
    {"type":"lines","lines":[[-60,0,-14,0,2],[14,0,60,0,2],[0,14,0,40,2]]},
    {"type":"boxes","boxes":[[-1,-1,1,1]]},
    {"type":"line","repeat":{"r":{"ranges":"gun","every":[500,100],"last":3000,"room":[20,380],"gap":[4,16],"show":0,"zero":false}},"from":["side(r)-10","drop(r)"],"to":["side(r)+10","drop(r)"],"width":1.5},
    {"type":"line","repeat":{"r":{"ranges":"gun","every":[500,100],"last":3000,"room":[20,380],"gap":[4,16],"show":1}},"from":["side(r)-5","drop(r)"],"to":["side(r)+5","drop(r)"],"width":1.5},
    {"type":"text","repeat":{"r":{"ranges":"gun","every":[500,100],"last":3000,"room":[20,380],"gap":[4,16],"show":0,"zero":false}},"at":["side(r)+24","drop(r)"],"size":14,"text":"{r/100}"},
    {"type":"path","points":[[-12,"drop(set)+16"],[0,"drop(set)"],[12,"drop(set)+16"]],"width":2,"color":"#C02020","when":"has(range)"},
    {"type":"line","repeat":{"v":[10,40,10]},"let":{"x":"lead(v, or(range,1000))"},"from":["x",0],"to":["x","v%20==0 ? 14 : 8"],"width":1.5,"mirror":"x"},
    {"type":"box","box":[-150,400,150,450],"color":"#000000","opacity":0.7,"place":"screen"},
    {"type":"text","at":[-95,425],"size":28,"text":"{or(range,0):0000}","color":"#30E050","place":"screen"},
    {"type":"text","at":[15,425],"size":28,"text":"{round=='AP' ? 'SABOT' : or(round,'-')}","color":"#30E050","place":"screen"},
    {"type":"box","box":[100,415,120,435],"when":"ready","color":"#30E050","place":"screen"},
    {"type":"box","box":[100,415,120,435],"fill":false,"width":1.5,"color":"#30E050","place":"screen"},
    {"type":"path","points":[[-14,24],[-14,-16],[0,-26],[14,-16],[14,24]],"closed":true,"width":2,"turn":{"by":"-turret","about":[0,0]},"move":[-330,380],"place":"screen"},
    {"type":"line","from":[-330,380],"to":[-330,340],"width":3,"place":"screen"},
    {"type":"line","steps":[1],"from":["-540*4/12","-540*4/12"],"to":["-540*4/12+40","-540*4/12"],"mirror":"xy"},
    {"type":"line","from":[-24,-16],"to":[-12,-16],"mirror":"xy","place":"target","color":"#FF3020"},
    {"type":"text","at":[0,-300],"size":30,"text":"LASER","color":"#FF2020","place":"screen","when":"laser and seconds%1<0.5"}
  ]
}
```

### From a screenshot, step by step

1. Write down W and H and find the cross: that is [0, 0].
2. Tell the sight from the rest. Game interface (compass on top, ammunition, speed, minimap, buttons), scenery and the black round the eyepiece are not figures.
3. Fixed strokes: the cross, frames, captions. Work out their coordinates by the formula of section 2; group them into "lines" and "boxes".
4. Name every scale. Growing gaps and 2 4 6 8 or 10 20 30: range, hundreds of metres. Like marks left and right with numbers: lead or mils. A long line with shrinking steps and falling numbers: rangefinder. Two curves drawing together: a funnel.
5. Displays: every number and word that can change is a "text" with a value. "0850" is `{or(range,0):0000}`, not "0850".
6. Lamps and marks that show at times: "when".
7. What turns: hull or turret symbol by `-turret` or `turret`, horizon by `-roll`, compass by `heading`.
8. Check the size of the texts: size = height of a capital on the picture * 9 / 7.

## 12. One to one with a screenshot: the measuring program

For an exact copy the program measures every stroke, numbers it and writes a task for you with the list. You then only say what each stroke IS. The person runs:

```
node tools/sight/cli.js task  jobs/leclerc/day.json              writes day.task.md and clean pictures
node tools/sight/cli.js check jobs/leclerc/day.json answer.txt   compares pixel by pixel: remarks to fix, or OK
```

An AI that can run commands does the same itself: write the job, run "task", read the task, answer into a file, run "check", mend, until OK. The job:

```json
{"groups": [{"files": ["a.png", "b.png"], "zoom": 10, "states": [{"range": 418, "roll": 0}, {"range": 418, "roll": 26}],
             "interface": "mtc", "inks": ["#000000", "#00FF00"]}],
 "extra": [{"group": 0, "kind": "box", "x0": -10, "y0": 5, "x1": 10, "y1": 9, "color": "#000000", "note": "what it is"}],
 "shows": {"range": [-53, 130], "round": [-53, 151], "roll": null},
 "note": "words about the sight"}
```

- groups: one per magnification; several pictures of a group are the same sight at other moments, "states" says what the instruments showed. A reticle that looks the same at every magnification: one group with "zoom": [3.3, 10].
- shows: what the sight displays and where; check demands that this place lives. interface: "mtc" or boxes [x0, y0, x1, y1] to leave out. inks: colours of the strokes. extra: what cannot be measured.

Only in the answer to such a task there are five more things, which the program turns into plain figures:
- use: {"ids": "L1-L12 C1 A1 T3"} takes measured strokes, letters and symbols exactly as they are. Use it for EVERYTHING that never moves or changes.
- scale: a measured range scale made live: the mod puts every mark where this round really falls. {"ids": "R1", "flight": "HEAT", "last": 3000}
  ids: the row. flight: whose scale it is, by its caption: "AP", "HEAT", "HE", "mg" for the machine gun, or "gun" for whatever is loaded.
  last: metres at the mark furthest from the zero line. Digits on scales are hundreds of metres: 30 at the furthest mark means 3000; the furthest mark may stand past the last digit, then count on.
  The rest is worked out: the step, the digits beside it, the short marks that run together. Give "minor": metres between short marks if they run together and are not a tenth of the long ones.
  Works with when, color, turn (found by itself when several pictures were compared). Even gaps mean it is no range scale.
- replaces: "L4-L9 T1-T3" the measured strokes this moving figure stands for
- fit: "T4" in a text: place and size are taken from the measured letters T4
- ignored: "L7 T3-T9" (beside "elements"): measured strokes that are not part of the sight

## 13. What the program answers and what to do

| answer | cause |
|---|---|
| no value "rnage"; did you mean "range"? | a name that is not in section 7, in vars, let or repeat |
| no function "pow" | only the functions of section 7 exist |
| tall() takes 2 value(s), not 1 | count the arguments |
| "x" is out of place in "2x" | write 2*x |
| must be a number or a formula in quotes | true, null or a list stands where a number belongs |
| a line needs "from" | a field that must be there is missing |
| a text has no such field "font" | leave it out |
| must be [from, to, step], ... | repeat takes three values, not a list of ranges: {"in": [...]} for a list |
| the numbers 30 20 10 ... are typed by hand, so this scale is dead | make it a "ranges" loop, section 8; an even scale of angles from mil() or deg() |
| never shows, whatever the round, the range and the zoom | "when", "steps" or a missing value hides it for ever: use or(range, 0) |
| draws where the pictures have nothing / strokes that the sight does not draw | section 12: the figure stands elsewhere or something was forgotten |

## 14. Before you answer

- [ ] One JSON object, it parses: double quotes outside, single quotes inside formulas, no comments, no trailing commas.
- [ ] "zoom" is a growing list. Above the cross is NEGATIVE y.
- [ ] Range marks and their digits come from a "ranges" loop with drop and side; nothing of them is typed by hand.
- [ ] Every display is live; what may be missing stands in or(...).
- [ ] Displays, lamps and tapes have "place": "screen".
- [ ] Every name is in this guide.
- [ ] No figure of the game's interface, no scenery.

## 15. Keeping and sharing

```
node tools/sight/cli.js lint  SIGHT.json                        is it sound? OK, or what to mend
node tools/sight/cli.js shot  SIGHT.json OUT.png range=900 step=2   draws it in any state; values are those of section 7
node tools/sight/cli.js pack  leclerc day=day.json thermal=thermal.json   one zip in the folder tools/sight/library
node tools/sight/cli.js packs                                   what is in the folder
node tools/sight/cli.js share leclerc yes                       puts the zip on catbox.moe and prints a link
node tools/sight/cli.js get   LINK                              fetches a shared zip into the folder
```

An AI must not run "share" by itself: the file becomes public and cannot be taken back. Ask the person first.

A pack is a zip: pack.json {"format": 1, "id", "name", "author", "sights": ["day", "thermal"]}, sights/<name>.json, preview/<name>.png, textures/<name>.png. Nothing else is let in.
