You turn a screenshot of a gun sight into a JSON file for a Minecraft mod that draws it live. You do NOT measure anything: a program has already measured every stroke and numbered it (list at the end). Your job is to decide what each stroke IS: a fixed line, a mark of a range scale, a lead mark, a number on a display.

How to work:
1. Go through the measured list and the picture (if you can see it) and sort the strokes into groups.
2. Strokes that never move: one or a few "use" figures with their numbers.
3. Everything that depends on the round, the range, the target, the zoom or the turret must be LIVE: copy the nearest recipe, set its position from the measured numbers, and put the numbers of the strokes it stands for into "replaces". Never copy the positions of range marks as fixed lines: drop(r) places them.
   Signs of a range scale: a row of short level strokes one above another with growing gaps and numbers like 2 4 6 8 or 10 20 30 (hundreds of metres) beside them. Signs of a lead scale: like marks left and right of the centre with numbers. Signs of a rangefinder scale: a long line with a row of small steps above it and numbers falling 30 28 26 ...
4. Every number or word on a display that can change is a "text" with a value in braces.
5. Strokes of the scene behind the sight, of the game's own interface, and noise go into "ignored".
6. All measured strokes belong to the sight. What you do NOT name is drawn exactly as measured, with the turn that was found. So do not list fixed strokes at all: name only what is live, what shows at times, and what is not part of the sight.

Answer with ONE JSON object in a code block, complete, no comments inside, no "..." shortcuts.

## The format

One JSON object:
{
  "name": {"en": "1G42 day sight", "ru": "1Г42, дневной"},
  "crew": "gunner",            // or "commander", "station" (a remote weapon station)
  "zoom": [3.6, 12],            // every magnification, small to large. Wide view is step 1
  "smooth_zoom": false,         // true: the wheel zooms smoothly between the first and the last
  "grows": false,               // true: the reticle gets bigger with the zoom (optical sights); false: it keeps its size (electronic)
  "picture": "round",           // "round" eyepiece, "rounded" screen, "full", or width/height with black sides, e.g. 1.333
  "color": "#000000",           // default colour of everything
  "elements": [ ... ],
  "ignored": "L7 T3-T9"         // measured strokes that are not part of the sight
}

Coordinates: pixels of a 1080 px high screen, [0, 0] is the aim point, x to the right, y DOWN (above the centre is negative).
Any number may be a formula in quotes: "10+drop(r)", "round=='HE' ? 5 : 0". Operators: + - * / % < > <= >= == != and or not ? :

Figures ("type"):
- use: {"ids": "L1-L12 C1 A1 T3"} takes measured strokes, letters and symbols exactly as they are. Use it for EVERYTHING that never moves or changes.
- scale: a measured range scale made live: the mod puts every mark where this round really falls. {"ids": "R1", "flight": "HEAT", "last": 3000}
  ids: the row. flight: whose scale it is, by its caption: "AP", "HEAT", "HE", "mg" for the machine gun, or "gun" for whatever is loaded.
  last: metres at the mark furthest from the zero line. Digits on scales are hundreds of metres: 30 at the furthest mark means 3000; the furthest mark may stand past the last digit, then count on.
  The rest is worked out: the step, the digits beside it, the short marks that run together. Give "minor": metres between short marks if they run together and are not a tenth of the long ones.
  Works with when, color, turn (found by itself when several pictures were compared). Even gaps mean it is no range scale.
- line: from [x, y], to [x, y]
- path: points [[x, y], ...], closed true/false, fill true/false (a chevron is a path of 3 points)
- box: box [x0, y0, x1, y1], filled; "fill": false for the outline
- circle: at [x, y], r, fill true/false, arc [from, to] in degrees clockwise from the top. With ry it is an ellipse: r across, ry up
- text: at [x, y] is the middle, size is the height, text. Where a text was measured do not give at and size but "fit": "T4": place and size are then taken from T4 exactly.
  Live values stand in braces, with an optional number format: "{range:0000}" -> 0850, "{zoom:0.0}x" -> 3.6x, "{ready ? 'READY' : ''}"

Fields every figure may have:
- color "#RRGGBB", width (of strokes, px), opacity 0..1
- when: a condition, the figure is drawn only while it is true: "ready", "round=='AP' and range>500"
- steps: [1] draws it only at the first zoom step, [2] only at the second. Without it: at every step, and what stands for strokes measured at one step only (a.., b..) at that step
- place: "reticle" (default: on the aim point, grows with the zoom if "grows"), "screen" (fixed on the screen: displays, lamps, tapes), "target" (on the locked target), "lead" (where to aim at it), "gaze"
- repeat: {"r": [200, 4000, 100]} draws a copy for r = 200, 300 ... 4000; or {"s": {"in": ["N", "E", "S", "W"]}}; or, for the marks of a range scale, {"r": {"ranges": "HEAT", "every": [500, 100], "last": 3000, "show": 0}}: long marks every 500 m ("show": 0) and short ones every 100 m ("show": 1), while the scale itself picks finer or coarser ranges when another gun, zoom or place of the sight needs them
- let: {"x": "lead(v, 1000)"} a value to use in this figure's formulas
- mirror: "x" adds a copy left-right, "y" up-down, "xy" all four corners
- turn: {"by": "-turret", "about": [0, 0]} turns the figure clockwise by degrees. On a measured figure use {"with": "-turret", "about": [x, y]} instead: it stands as measured at what the instrument showed in the picture and turns on from there; without "about" it turns about its own middle. Turret against the hull: {"type": "use", "ids": "T5", "turn": {"with": "-turret"}}
- move: ["0", "-drop(range)"] shifts the figure by these px. Works on "use" as well: measured strokes can slide with a value
- clip: {"box": [x0, y0, x1, y1]} or {"circle": [x, y, r]} or {"ellipse": [x, y, rx, ry]} or a list of them: only what is inside shows. The window itself does not turn or move
- replaces: "L4-L9 T1-T3" the measured strokes this moving figure stands for

Values:
- range: range set or lased, metres; missing until there is one
- zoom: magnification now
- step: number of the zoom step now, from 1
- fov: vertical field of view, degrees
- drawn_zoom: magnification the element was drawn for
- heading: compass heading of the sight, 0..360
- elevation: sight above the horizon, degrees
- roll: tilt of the sight with the turret, degrees, right side down is plus; "-roll" keeps a figure level with the horizon
- hull_roll: the same of the hull
- hull_pitch: the hull nose above the horizon, degrees
- turret: turret from the hull, degrees clockwise, -180..180
- gun_elevation: barrel above the horizon, degrees
- hull_speed: vehicle speed, km/h
- target_range: range to the locked target, metres; missing without a lock
- target_speed: its speed, km/h; missing without a lock
- pierce: armour the loaded round goes through
- blast: its explosion power
- speed: its muzzle speed, m/s
- ammo: rounds of the loaded kind left in reach; missing when unknown
- reload: loading done, 0..1; 1 when loaded
- queue: rounds asked for and not loaded yet
- weapon: number of the chosen weapon
- weapons: how many weapons the channel has
- channel: number of the channel looked through
- channels: how many channels the sight has
- laser_bearing: where a laser on the vehicle comes from, degrees right of the sight; missing without one
- seconds: a clock running in seconds, for blinking: seconds % 1 < 0.5
- round: kind of the loaded round: 'AP', 'HEAT', 'HE' or '' when none
- round_local: the same, short, in the player's language
- round_name: full name of the loaded round
- ready: the gun is laid on the aim point
- loaded: a round is in the breech
- locked: the sight follows a target
- laser: a laser shines on the vehicle
- missile: that laser guides a missile
- thermal: the thermal picture is on
- also hour, minute, second, day, month, year, weapon_name, channel_name
A figure whose number is missing (no range set, no target) is not drawn: use or(range, 0) when it must stay.

Functions. The mod works them out from the real flight of the round in the gun, the zoom and the scene, so scales are always right:
- drop(r): px the loaded round falls below the line of sight at r metres
- side(r): px its flight passes right of the line of sight at r
- drop_of('HEAT', r): like drop, for the round of this kind ('AP', 'HEAT', 'HE') whatever is loaded; for sights with a scale per round
- time(r): seconds it flies to r metres
- lead(kmh, r): px to aim ahead of a target crossing at kmh at r metres
- mg_drop(r): like drop, for the coaxial machine gun
- mg_side(r): like side, for the machine gun
- tall(h, r): px an object h metres high takes at r metres
- mil(x): px of x mils (1/6000 of a turn)
- deg(x): px of x degrees
- sensor('fuel'): a number a Luacuit or computer script of the vehicle writes to the channel under this name; missing until it does
- or(a, b): a, or b when a is missing
- has(a): whether a is there
- if(cond, a, b)
- round_to(x, step)
- mod(a, b): never negative
- wrap(a): an angle as -180..180
- sin(degrees)
- cos(degrees)
- tan(degrees)
- atan2(y, x): degrees
- also side_of, min, max, abs, floor, ceil, sqrt

## Recipes for everything that moves. Copy one and change its numbers

Strokes that never move: take them as measured:
{"type":"use","ids":"L1-L6 C1 A2"}

Number and text displays, a lamp, a plate that shows only sometimes:
{"type":"text","at":[40,465],"size":45,"text":"{or(range,0):0000}","color":"#E01010","place":"screen"}
{"type":"text","at":[-100,465],"size":45,"text":"{round=='AP' ? 'SABOT' : round}","color":"#E01010","place":"screen"}
{"type":"box","box":[-277,445,-237,485],"color":"#22C032","place":"screen","when":"ready"}

Range scale below the cross (spacing grows): the gunner puts the target on the mark of its range:
{"type":"line","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":0,"zero":false}},"from":["side(r)-5","drop(r)"],"to":["side(r)+10","drop(r)"],"width":1.5}
{"type":"line","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":1}},"from":["side(r)-5","drop(r)"],"to":["side(r)+5","drop(r)"],"width":1.5}
{"type":"text","repeat":{"r":{"ranges":"gun","every":[400,100],"last":4000,"show":0,"zero":false}},"at":["side(r)+22","drop(r)"],"size":11,"text":"{r/100}"}

Range scale above a base line, one per kind of round, with a level line that slides to the range set (1G42, TPD). This one leans: each mark stands further right:
{"type":"line","repeat":{"r":{"ranges":"AP","every":[1000,200],"last":3000,"room":[20,350],"zero":false}},"from":["-237+(r-200)*0.064","-164-drop(r)"],"to":["-226+(r-200)*0.064","-164-drop(r)"],"when":"round=='AP'"}
{"type":"line","repeat":{"r":{"ranges":"HE","every":[1000,200],"last":4000,"room":[20,350],"zero":false}},"from":[70,"-164-drop(r)"],"to":[92,"-164-drop(r)"],"when":"round=='HE'"}
{"type":"line","from":[-490,"-164-drop(or(range,0))"],"to":[490,"-164-drop(or(range,0))"],"width":1.5}

Scale of the coaxial machine gun:
{"type":"line","repeat":{"r":{"ranges":"mg","every":[200,100],"last":1800,"zero":false}},"from":["mg_side(r)","mg_drop(r)"],"to":["mg_side(r)+(r%200==0 ? 22 : 11)","mg_drop(r)"],"width":1}

An aiming mark that sinks to where the round falls at the range set:
{"type":"path","points":[[-10,"drop(or(range,0))+14"],[0,"drop(or(range,0))"],[10,"drop(or(range,0))+14"]],"width":2}

Side marks for a crossing target, every 10 km/h both ways, every 20 a chevron:
{"type":"line","repeat":{"v":[10,40,10]},"when":"v%20!=0","from":["lead(v, or(range,1000))",0],"to":["lead(v, or(range,1000))",9],"mirror":"x"}
{"type":"path","repeat":{"v":[20,40,20]},"let":{"x":"lead(v, or(range,1000))"},"points":[["x-6",16],["x",0],["x+6",16]],"mirror":"x"}
{"type":"text","repeat":{"v":[10,40,10]},"at":["lead(v, or(range,1000))",-8],"size":9,"text":"{v}","mirror":"x"}

Even scale: marks every 5 mils, long every 10. If only the px step is known, write x as i*25:
{"type":"line","repeat":{"i":[-6,6,1]},"when":"i!=0","from":["mil(i*5)",0],"to":["mil(i*5)","i%2==0 ? 14 : 8"],"width":1.5}
{"type":"text","repeat":{"i":[-6,6,2]},"when":"i!=0","at":["mil(i*5)",24],"size":10,"text":"{abs(i*5)}"}

Rangefinder scale by the height of the target (spacing or step heights shrink with range): a 2.7 m tank between the base line and the step:
{"type":"line","from":[134,217],"to":[294,217],"width":1.5}
{"type":"line","repeat":{"i":[0,9,1]},"let":{"r":"3000-i*200","x":"140+i*16.4"},"from":["x-6","217-tall(2.7,r)"],"to":["x+6","217-tall(2.7,r)"]}
{"type":"text","repeat":{"i":[0,9,1]},"let":{"r":"3000-i*200","x":"140+i*16.4"},"at":["x","202-tall(2.7,r)"],"size":9,"text":"{r/100}"}

A disc that turns the range under a fixed index at the bottom: 6.8 degrees a kilometre, a mark every 200 m:
{"type":"line","repeat":{"r":[0,4000,200]},"from":[0,-190],"to":[0,"r%1000==0 ? -170 : -180"],"turn":{"by":"(or(range,0)-r)*0.0068","about":[0,-600]},"place":"screen"}
{"type":"text","repeat":{"k":[0,4,1]},"at":[0,-160],"size":14,"text":"{k}","turn":{"by":"(or(range,0)-k*1000)*0.0068","about":[0,-600]},"place":"screen"}
{"type":"line","from":[0,-200],"to":[0,-190],"width":3,"place":"screen"}

A tape that slides under an index: compass, 4 px a degree, inside a box 400 px wide:
{"type":"line","repeat":{"a":[0,355,5]},"let":{"x":"wrap(a-heading)*4"},"when":"abs(x)<200","from":["x",-480],"to":["x","a%10==0 ? -465 : -472"],"place":"screen"}
{"type":"text","repeat":{"a":[0,350,10]},"let":{"x":"wrap(a-heading)*4"},"when":"abs(x)<190","at":["x",-455],"size":14,"text":"{a/10:00}","place":"screen"}
{"type":"box","box":[-200,-490,200,-445],"fill":false,"place":"screen"}

Turret against the hull: the gun points up, the hull turns:
{"type":"box","box":[-14,-22,14,22],"fill":false,"turn":{"by":"-turret","about":[0,0]},"place":"screen","note":"move it: add the offset to every coordinate and to about"}
{"type":"line","from":[0,0],"to":[0,-34],"width":3,"place":"screen"}

Elevation ladder with a horizon, tilted with the vehicle:
{"type":"line","repeat":{"a":[-20,20,5]},"let":{"y":"deg(elevation-a)"},"when":"abs(y)<300","from":[60,"y"],"to":["a==0 ? 160 : 100","y"],"turn":{"by":"-roll","about":[0,0]},"mirror":"x","place":"screen"}

Measured range scales made live: the HE round, its furthest mark at 2000 m, and the loaded round, digits up to 15:
{"type":"scale","ids":"R7","flight":"HE","last":2000}
{"type":"scale","ids":"R9","flight":"gun","last":1500}

Rangefinder funnel: the width of a 6.4 m wide target against its range, the range growing evenly upwards by 0.05 px a metre from the base line at y -60. Points of it: half width = tall(width, r)/2 at height r:
{"type":"line","repeat":{"r":[400,2950,50]},"from":["tall(6.4,r)/2","-60-r*0.05"],"to":["tall(6.4,r+50)/2","-60-(r+50)*0.05"],"width":1,"mirror":"x","turn":{"by":"-roll"}}

A builder's level: a dome (an ellipse cut by its lower edge), a bubble that rolls about a point below it with the tilt of the hull and stops at the end of the glass:
{"type":"circle","at":[0,-400],"r":90,"ry":60,"fill":true,"color":"#343434","clip":{"box":[-90,-470,90,-410]},"place":"screen"}
{"type":"circle","at":[0,-468],"r":45,"fill":true,"color":"#003C3A","turn":{"by":"max(-50, min(50, -hull_roll))","about":[0,-360]},"clip":[{"ellipse":[0,-400,90,60]},{"box":[-90,-470,90,-410]}],"place":"screen"}

A bar that fills: loading of the gun:
{"type":"box","box":[300,400,"300+120*reload",410],"place":"screen","when":"reload<1"}
{"type":"box","box":[300,400,420,410],"fill":false,"width":1,"place":"screen"}

A blinking warning and a pointer to where the laser comes from:
{"type":"text","at":[0,-300],"size":30,"text":"LASER","color":"#FF2020","place":"screen","when":"laser and seconds%1<0.5"}
{"type":"path","points":[[-10,-240],[0,-258],[10,-240]],"turn":{"by":"laser_bearing","about":[0,0]},"color":"#FF2020","place":"screen","when":"laser"}

A frame that follows the locked target, and the point to lead it:
{"type":"line","from":[-24,-16],"to":[-12,-16],"mirror":"xy","place":"target"}
{"type":"line","from":[-24,-16],"to":[-24,-6],"mirror":"xy","place":"target"}
{"type":"text","at":[0,30],"size":14,"text":"{target_range}","place":"target"}
{"type":"circle","at":[0,0],"r":6,"place":"lead"}

Corners around what the next zoom step will show (here a 4:3 picture):
{"type":"line","steps":[1],"from":["-720*4/12","-540*4/12"],"to":["-720*4/12+45","-540*4/12"],"mirror":"xy"}
{"type":"line","steps":[1],"from":["-720*4/12","-540*4/12"],"to":["-720*4/12","-540*4/12+50"],"mirror":"xy"}

## Measured strokes of picture 1 (magnification 8.7, zoom step 1)

Colour #FFFFFF:
  aL1 line -46,-47 -> -46,-27 width 2
  aL2 line 46,-47 -> 46,-27 width 2
  aL3 line -47,-46 -> -27,-46 width 2
  aL4 line 27,-46 -> 47,-46 width 2
  aL5 line -46,27 -> -46,47 width 2
  aL6 line 46,27 -> 46,47 width 2
  aL7 line -47,46 -> -27,46 width 2
  aL8 line 27,46 -> 47,46 width 2
  aW1 corner through -257.5,-131.5 -257.5,-183 -215.5,-183 width 1.6
  aW2 corner through 257.5,-131.5 257.5,-183 215.5,-183 width 1.6
  aW3 corner through -215.5,183 -257.5,183 -257.5,131.5 width 1.6
  aW4 corner through 215.5,183 257.5,183 257.5,131.5 width 1.6

### What the instruments showed

Picture 1, the measured one: range 132, round AP, thermal true


## Measured strokes of picture 2 (magnification 25.5, zoom step 2)

Colour #FFFFFF:
  bL1 line -6.5,-82 -> -6.5,-28 width 3
  bL2 line 6.5,-82 -> 6.5,-28 width 3
  bL3 line 0,-27 -> 0,27 width 2
  bL4 line -82,-6.5 -> -28,-6.5 width 3
  bL5 line 28,-6.5 -> 82,-6.5 width 3
  bL6 line -27,0 -> 27,0 width 2
  bL7 line -82,6.5 -> -28,6.5 width 3
  bL8 line 28,6.5 -> 82,6.5 width 3
  bL9 line -6.5,28 -> -6.5,82 width 3
  bL10 line 6.5,28 -> 6.5,82 width 3
  bB1 filled box 193,303 .. 247,357
  bT13 letter or symbol -153,-1 .. -122,35, middle -137.5,17
  bT14 letter or symbol 122,-1 .. 153,35, middle 137.5,17
  bT15 text of about 4 characters -196,313 .. -79,351, middle -137.5,332
  bT16 letter or symbol 123,313 .. 153,347, middle 138,330
  bT17 letter or symbol -24,316 .. 22,345, middle -1,330.5
  bT19 text of about 2 characters -166,368 .. -109,402, middle -137.5,385
  bW1 outline through -16,404.5 -16.1,380.1 -0.7,366.8 15.5,378.8 18.1,402.5 width 2

Small spots, id and place. Digits of a scale, or crumbs of the scene; name only those you need:
  bT1 -275,0; bT2 -248,0; bT3 -220,0; bT4 -193,0; bT5 -165,0; bT6 -110,0; bT7 110,0; bT8 165,0; bT9 193,0; bT10 220,0; bT11 248,0; bT12 275,0

### What the instruments showed

Picture 1, the measured one: range 132, round AP, loaded true, turret 3, thermal true


## What the user says

Leclerc main battle tank, HL-60 gunner sight, thermal channel (as drawn in the game MTC). The thermal picture fills the whole screen ("picture": "full"). Step 1 is the wide field: only corners. Step 2 is the narrow field: a white cross with dots and a display at the bottom with the range, the kind of round (PC for APFSDS), the hull as a small house without its bottom side seen from the turret with a fixed arrow, the letter C, and a square filled while a round is loaded.

The sight shows these values, so something in it must change with each of them: range (at about -137,332 (there stands bT15)), round (at about -137,385 (there stands bT19)), loaded (at about 220,330 (there stands bB1)), turret (at about 0,386 (there stands bW1)).

Now write the JSON.