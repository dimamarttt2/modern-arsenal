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

## Measured strokes (magnification 10, zoom step 2; the same strokes are seen at every magnification: "zoom": [3.3, 10], "grows": false)

Colour #000000:
  L1 line -281,-431.5 -> 281,-431.5 width 1
  L2 line -366,-404.5 -> 368,-404.5 width 1
  L3 line -351,-393.5 -> -324,-393.5 width 1
  L4 line -351,-364 -> -324,-364 width 1.9
  L5 line -8,-356.5 -> 8,-356.5 width 1
  L6 line -351,-337 -> -324,-337 width 2
  L7 line -351,-313 -> -324,-313 width 2
  L8 line -270,-296 -> -216,-296 width 1.9
  L9 line -378,-290 -> -324,-290 width 1.9
  L10 line -243,-287.5 -> -216,-287.5 width 1
  L11 line -243,-279 -> -216,-279 width 2
  L12 line -8,-274 -> 8,-274 width 1.9
  L13 line -243,-271 -> -216,-271 width 2
  L14 line -351,-270 -> -324,-270 width 2
  L15 line -243,-263 -> -216,-263 width 2
  L16 line -270,-255 -> -216,-255 width 2
  L17 line -351,-251 -> -324,-251 width 2
  L18 line -243,-247.5 -> -216,-247.5 width 1
  L19 line -243,-240 -> -216,-240 width 1.9
  L20 line -351,-233.5 -> -324,-233.5 width 1
  L21 line -243,-233 -> -216,-233 width 2
  L22 line -243,-226 -> -216,-226 width 1.9
  L23 line -270,-219 -> -216,-219 width 2
  L24 line -351,-218 -> -324,-218 width 1.9
  L25 line -243,-212 -> -216,-212 width 1.9
  L28 line -243,-205 -> -216,-205 width 2
  L29 line -378,-203 -> -324,-203 width 2
  L30 line -243,-199 -> -216,-199 width 2
  L31 line -243,-192.5 -> -216,-192.5 width 1
  L32 line -8,-191 -> 8,-191 width 1.9
  L33 line -351,-190 -> -324,-190 width 2
  L34 line -270,-186 -> -216,-186 width 2
  L35 line -243,-180 -> -216,-180 width 1.9
  L36 line 216,-179.5 -> 270,-179.5 width 1.9
  L37 line 216,-178.5 -> 243,-178.5 width 1
  L38 line -351,-177.5 -> -324,-177.5 width 1
  L39 line -243,-174 -> -216,-174 width 1.9
  L40 line -243,-168.5 -> -216,-168.5 width 1
  L41 line -351,-166 -> -324,-166 width 2
  L42 line 216,-165 -> 243,-165 width 4
  L45 line -243,-163 -> -216,-163 width 2
  L47 line 216,-161 -> 270,-161 width 2
  L48 line 216,-159.5 -> 243,-159.5 width 1
  L49 line -270,-157 -> -216,-157 width 2
  L50 line -351,-155.5 -> -324,-155.5 width 1
  L51 line -243,-152 -> -216,-152 width 2
  L52 line -243,-146.5 -> -216,-146.5 width 1
  L53 line -378,-146 -> -324,-146 width 1.9
  L57 line 216,-142.5 -> 270,-142.5 width 1
  L58 line -243,-141.5 -> -216,-141.5 width 1
  L59 line 216,-139 -> 243,-139 width 4
  L61 line -351,-137.5 -> -324,-137.5 width 1
  L62 line -243,-136.5 -> -216,-136.5 width 1
  L63 line 216,-135.5 -> 243,-135.5 width 1
  L64 line -270,-131.5 -> -216,-131.5 width 0.9
  L65 line 324,-129.5 -> 378,-129.5 width 1
  L66 line -351,-129 -> -324,-129 width 2
  L69 line -243,-126.5 -> -216,-126.5 width 1
  L70 line 216,-125 -> 270,-125 width 2
  L71 line 324,-124.5 -> 351,-124.5 width 1
  L72 line 216,-123.5 -> 243,-123.5 width 1
  L73 line -351,-122 -> -324,-122 width 1.9
  L74 line -243,-122 -> -216,-122 width 2
  L75 line 324,-119 -> 378,-119 width 2
  L76 line -243,-117 -> -216,-117 width 2
  L77 line -351,-115 -> -324,-115 width 2
  L78 line 324,-113.5 -> 351,-113.5 width 1
  L79 line -243,-113 -> -216,-113 width 2
  L96 line 216,-108.5 -> 270,-108.5 width 3
  L97 line -378,-108 -> -324,-108 width 1.9
  L98 line -270,-108 -> -216,-108 width 1.9
  L99 line -131,-108 -> -17,-108 width 1.9
  L100 line 17,-108 -> 131,-108 width 1.9
  L101 line 324,-108 -> 378,-108 width 1.9
  L102 line 324,-102.4 -> 351,-102.4 width 1
  L103 line 324,-97 -> 378,-97 width 2
  L108 line 324,-91.5 -> 351,-91.5 width 1
  L109 line 324,-86 -> 378,-86 width 1.9
  L110 line -3,-33 -> -3,-11 width 2
  L111 line 3,-33 -> 3,-11 width 1.9
  L112 line 0,-11 -> 0,11 width 1.9
  L113 line -33,-3 -> -11,-3 width 1.9
  L114 line 11,-3 -> 33,-3 width 1.8
  L115 line -11,0 -> 11,0 width 1.9
  L116 line -33,3 -> -11,3 width 2
  L117 line 11,3 -> 33,3 width 1.9
  L118 line -3,11 -> -3,33 width 1.9
  L119 line 3,11 -> 3,33 width 2
  A1 chevron tip -54,0 pointing up, half width 5, height 14
  A2 chevron tip 54,0 pointing up, half width 5, height 14
  W1 curve through -91.5,-141.5 -60.8,-158.5 -39,-186.5 -28.6,-214.6 -22.7,-242.2 -18.7,-269.9 -16,-298.5 -13.9,-326 -12.5,-356.5 width 1.3
  W2 curve through 91.5,-141.5 60.8,-158.5 39,-186.5 28.6,-214.6 22.8,-242.2 18.7,-269.9 16,-298.3 13.9,-326 12.5,-356.5 width 1.3
  T1 text of about 2 characters -6,-372 .. 6,-365, middle 0,-368.5
  T2 text of about 2 characters -291,-301 .. -275,-291, middle -283,-296
  T3 text of about 2 characters -397,-295 .. -385,-285, middle -391,-290
  T4 text of about 2 characters -6,-289 .. 6,-282, middle 0,-285.5
  T5 text of about 2 characters -291,-260 .. -275,-250, middle -283,-255
  T6 text of about 2 characters -292,-223 .. -275,-213, middle -283.5,-218
  T9 text of about 2 characters -289,-191 .. -277,-180, middle -283,-185.5
  T30 letter or symbol -8,-119 .. 8,-97, middle 0,-108
  T52 text of about 2 characters -357,-96 .. -338,-86, middle -347.5,-91
  T53 text of about 5 characters -262,-96 .. -223,-86, middle -242.5,-91
  T54 text of about 4 characters 229,-96 .. 257,-86, middle 243,-91
  B1 filled box -108,108 .. 108,194 - black plate of the display; what is green stands on it
  B2 filled box -281,-540 .. 281,-432.5 - black housing of the builder's level at the top edge
  B3 filled box -227,-434 .. 227,-431.5 - lower lip of the housing
Colour #00FF00:
  L120 line 43,118 -> 43,141 width 2.2
  L121 line 65,118 -> 65,141 width 2.2
  L122 line 42,118.6 -> 66,118.6 width 1.2
  L123 line 42,140 -> 66,140 width 2.2
  T82 text of about 4 characters -77,122 .. -30,138, middle -53.5,130
  T83 letter or symbol 50,122 .. 59,136, middle 54.5,129
  T85 letter or symbol 0,139 .. 17,153, middle 8.5,146
  T86 text of about 2 characters -65,144 .. -42,158, middle -53.5,151
  W3 outline through 14.4,140.2 -3.3,137.9 -22.2,150 -7.6,172.1 13.2,157.5 14.4,140.2 width 1.7 - the pictures show that it turns: "turn": {"by":"-turret-57","about":[-0.5,151]}. Leave it out of your answer and it is drawn so
Colour #343434:
  C1 circle centre 0,-432 radius 108 width 2 - grey dome of the builder's level, a filled ellipse cut at y -443; fixed
Colour #003C3A:
  C2 circle centre 0,-512 radius 54 width 2 - bubble of the level, a filled circle seen only inside the dome, rolls with the tilt of the hull - the pictures show that it turns: "turn": {"by":"max(-50, min(50, -hull_roll))","about":[0,-383.2]}. Leave it out of your answer and it is drawn so

Rows of like strokes (possible scales):
  R1: L8 L10 L11 L13 L15 L16 L18 L19 L21 L22 L23 L25 L28 L30 L31 L34 L35 L39 L40 L45 L49 L51 L52 L58 L62 L64 L69 L74 L76 L79 L98 along y, from -296 to -108, gaps 8.5 8.5 8 8 8 7.5 7.5 7 7 7 7 7 6 6.5 6.5 6 6 5.5 5.5 6 5 5.5 5 5 5 5 4.5 5 4 5 (shrinking); the long marks are L8 L16 L23 L34 L49 L64 L98; x stays -243; writing beside it: T53
  R2: L3 L4 L6 L7 L9 L14 L17 L20 L24 L29 L33 L38 L41 L50 L53 L61 L66 L73 L77 L97 along y, from -393.5 to -108, gaps 29.5 27 24 23 20 19 17.5 15.5 15 13 12.5 11.5 10.5 9.5 8.5 8.5 7 7 7 (shrinking); the long marks are L9 L29 L53 L97; x LEANS from -337 to -351; writing beside it: T52
  R3: L36 L37 L42 L47 L48 L57 L59 L63 L70 L72 L96 along y, from -179.5 to -108.5, gaps 1 13.5 4 1.5 17 3.5 3.5 10.5 1.5 15 (growing); the long marks are L36 L47 L57 L70 L96; x stays 243; writing beside it: T54
  R4: L65 L71 L75 L78 L101 L102 L103 L108 L109 along y, from -129.5 to -86, gaps 5 5.5 5.5 5.5 5.6 5.4 5.5 5.5 (even, so no range scale: leave it out); the long marks are L65 L75 L101 L103 L109; x stays 351
  R5: L5 L12 L32 L115 along y, from -356.5 to 0, gaps 82.5 83 191 (growing); the long marks are L115; x stays 0; writing beside it: T1 T4 T8 T30 T37 T38 T60 T61

Small spots, id and place. Digits of a scale, or crumbs of the scene; name only those you need:
  L26 -394.5,-203; L27 -2.5,-203; L43 284.5,-160.5; L44 290.7,-160.5; L46 -286.5,-157; L54 284.1,-142; L55 290.9,-142; L56 287.5,-145.5; L60 287.5,-138.1; L67 283.5,-124; L68 289.7,-124.5; L80 279.8,-107.5; L81 286.4,-107.5; L82 394.2,-107.5; L83 387.6,-107.5; L84 -129.5,-103; L85 -108,-103; L86 -86,-103; L87 -65,-103; L88 -43,-103; L89 -21.5,-103; L90 21.5,-103; L91 43,-103; L92 65,-103; L93 86,-103; L94 108,-103; L95 129.5,-103; L104 -359,-91; L105 -130.9,-91.5; L106 -110.1,-91.5; L107 106.2,-91.5; T7 -388,-203; T8 2,-203; T10 283,-180; T11 -307.5,-162; T12 -199.5,-162; T13 199.5,-161.5; T14 278.5,-161; T15 287.5,-164.5; T16 283.5,-160.5; T17 -280,-157; T18 287.5,-157.5; T19 -390.5,-145.5; T20 278.5,-142; T21 291.5,-142; T22 283.5,-142; T23 287.5,-137.5; T24 -283,-131; T25 391.5,-129; T26 279,-124.5; T27 286.5,-128; T28 282.5,-124.5; T29 286.5,-121; T31 -307.5,-108; T32 -199.5,-108; T33 -118.5,-111.5; T34 -97,-111.5; T35 -75.5,-111.5; T36 -54,-111.5; T37 -32.5,-111.5; T38 32.5,-111.5; T39 54,-111.5; T40 75.5,-111.5; T41 97,-111.5; T42 118.5,-111.5; T43 199.5,-108; T44 307.5,-108; T45 -391.5,-107.5; T46 -283.5,-107.5; T47 283,-111.5; T48 390.5,-111; T49 279.5,-107; T50 286.5,-107; T51 390.5,-104; T55 -127,-91.5; T56 -106,-91.5; T57 -86.5,-91.5; T58 -65,-91.5; T59 -43,-91.5; T60 -21.5,-91.5; T61 21.5,-91.5; T62 43,-91.5; T63 65,-91; T64 86.5,-91.5; T65 110,-91.5; T66 130,-91.5; T67 391.5,-86; T68 -257,-86.5; T69 234.5,-86.5; T70 -107.5,0; T71 -97.5,0; T72 -86.5,0; T73 -75.5,0; T74 -64.5,0; T75 -43.5,0; T76 43.5,0; T77 64.5,0; T78 75.5,0; T79 86.5,0; T80 97.5,0; T81 107.5,0

### What the instruments showed

Picture 1, the measured one: range 418, round AP, loaded false, turret -57, roll 0, hull_roll 0

Picture 2, the same sight at another moment: range 418, round AP, loaded true, turret 10, roll 0, hull_roll 0
  stayed: L4-L25 L27-L41 L45 L47-L55 L57-L64 L66 L69-L79 L82-L104 L106-L123 A1-A2 W2 T1-T5 T8-T13 T19-T24 T30-T46 T48 T52-T54 T56-T68 T70-T83 T86 L1-L3 L26 L42-L44 L46 L56 L65 L67-L68 L80-L81 L105 W1 T6-T7 T14-T15 T17-T18 T25-T27 T29 T51 T55
  not found there: T16 T28 T47 T49-T50 T69
  new there: N1

Picture 3, the same sight at another moment: range 418, round AP, loaded true, turret -45, roll 26, hull_roll 33
  TURNED by -26.0 degrees about [0, 0] (minus: counterclockwise), so each of them needs "turn": {"by": "-roll"}: L3 L5 L7-L16 L19 L21-L23 L25-L26 L28-L33 L35-L36 L38-L41 L43-L46 L50-L52 L54 L58 L61-L62 L65-L67 L69 L71 L73-L93 L95 L97 L99-L100 L102 L104-L109 T1-T7 T9-T20 T22 T24-T25 T28 T30-T50 T55-T69 L4 L6 L17-L18 L20 L24 L27 L34 L37 L47 L49 L53 L55-L57 L60 L64 L68 L70 L94 L96 L98 L101 L103 W1-W2 T8 T26-T27 T29 T51-T54
  stayed: L1 L110-L123 A1-A2 T70-T83 T86 L2
  not found there: L42 L48 L59 L63 L72 T21 T23
  new there: N1-N2

Not in picture 1, so they show only at times. Give each a "use" with its "when", make it live, or ignore it. A sign that stands at another angle in every picture (N.. here, W.. or T.. there) is one figure that turns: draw it once as a path with "turn" and put all its numbers into "replaces":
  N1 filled box 75,118 .. 97,140 #00FF00: only in picture 2 and 3
  N2 letter or symbol 80,144 .. 92,158 #00FF00: only in picture 3


## What the user says

Leclerc main battle tank, HL-60 gunner sight, day channel (as drawn in the game MTC). Two magnifications, 3.3 and 10; the lines keep their size on the screen, the scales follow the zoom. The vehicle has a cant sensor. 12.7 is the coaxial machine gun, OECC the HEAT round, OFL the APFSDS round. In the green display: range, kind of round (PC for APFSDS), the hull as a small house seen from the turret with a fixed arrow, F in a frame, a green square while a round is loaded, an A only when the vehicle is tilted. The compass tape at the very top is the interface of the game, not of the sight: draw no compass.

The sight shows these values, so something in it must change with each of them: range (at about -53,130 (there stands T82)), round (at about -53,151 (there stands T86)), loaded (at about 86,129 (there stands N1)), turret (at about -1,153 (there stands W3 T85)), roll, hull_roll.

Now write the JSON.