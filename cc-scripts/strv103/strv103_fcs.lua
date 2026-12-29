-- Strv 103 FCS, Luacuit "Strv FCS", step mode: the hull lays the gun.
--   elevation: hydropneumatic suspension, "pitch" of every track on a cable (BnT "bnt_track" or Tracks+ "tracks")
--   driving:   W S A D from the chair, ramped into "Drive A/B" (Kinetic Resistors, their redstone channels off)
--   traverse:  the same drives, while the driver keys are free
--   look:      the sight, or the camera in third person, from the cannon mount on a cable; first person is free.
--              The mount's "aim" is the barrel direction onto the looked-at point, drop included.
--   the cannon mount is kept assembled through the cable
-- Cables from the Luacuit: a wheel of each track, the cannon mount, fuel tanks and engines (fuel pump).

local CFG = {
  chair = "Control Chair",
  gunType = "cbc_cannon_mount",
  trackTypes = { bnt_track = true, tracks = true },
  drives = { "Drive A", "Drive B" },
  keys = { fwd = "b6", back = "b7", left = "b8", right = "b9" },
  driveMax = 2,       -- resistor ratio at full throttle
  turnMax = 1.2,      -- ratio difference for a turn on the spot
  turnMoving = 0.5,   -- share of turnMax kept while driving
  accel = 1.5,        -- ratio per second toward the keys
  brake = 4,          -- ratio per second back to 0
  pitchSign = -1,     -- +1 when a track pitch above 0 lifts the gun end
  pitchMax = 20,      -- deg of hull tilt asked from the suspension (it stops at the arms' travel)
  pitchRate = 1,      -- 1/s: tilt command change per degree of error (faster rocks on the springs)
  pitchDead = 0.05,   -- deg
  yawSign = -1,       -- +1 when Drive A forward / Drive B back turns the barrel toward +error
  yawGain = 0.05,     -- resistor ratio per degree of error
  yawI = 0.08,        -- ratio per degree-second: grows until the tracks break loose, no stall short of the mark
  yawIMax = 0.15,
  yawIZone = 2,       -- deg: the sum builds only this close to the mark, so a long swing does not overshoot
  yawMax = 0.6,
  yawDead = 0.1,      -- deg
  lost = 3,           -- s: the tilt is held this long after the look is lost (zoom, camera switch), then relaxes
  batch = 1000,       -- mB per fuel transfer, once a second
}

local function clamp(v, lo, hi) return math.max(lo, math.min(hi, v)) end
local function wrap180(a) return (a + 180) % 360 - 180 end
local function vec(v)
  return type(v) == "table" and v.x and (v.x ~= 0 or v.y ~= 0 or v.z ~= 0) and v or nil
end
local function angles(v)   -- heading and elevation in degrees, Minecraft yaw convention
  return math.deg(math.atan2(-v.x, v.z)), math.deg(math.atan2(v.y, math.sqrt(v.x * v.x + v.z * v.z)))
end

local function watch(text)
  if debug and debug.watch then debug.watch("aim", text) end
end

-- cables by kind, wrapped once
local gun, tracks, tanks, engines
local function scan()
  gun, tracks, tanks, engines = nil, {}, {}, {}
  for _, name in ipairs(peripheral.getNames()) do
    local t = peripheral.getType(name)
    if t == CFG.gunType then gun = peripheral.wrap(name)
    elseif CFG.trackTypes[t] then tracks[#tracks + 1] = peripheral.wrap(name)
    elseif name:find("^fuel_tank") then tanks[#tanks + 1] = name
    elseif name:find("^engine") then engines[#engines + 1] = name end
  end
end

local function key(k) return bus.read(CFG.chair, CFG.keys[k], false) == true and 1 or 0 end

-- both drives slew toward their targets: no jerk on a key press, a firmer stop on release
local drive = { 0, 0 }
local function slew(target, dt)
  for i = 1, 2 do
    local cur, want = drive[i], target[i]
    local rate = (math.abs(want) < math.abs(cur) or want * cur < 0) and CFG.brake or CFG.accel
    drive[i] = cur + clamp(want - cur, -rate * dt, rate * dt)
    pcall(bus.write, CFG.drives[i], "ratio", drive[i])
  end
end

local function pump()
  local tank = tanks[1] and peripheral.wrap(tanks[1])
  if not tank then return end
  for _, e in ipairs(engines) do pcall(tank.pushFluid, e, CFG.batch) end
end

function define()
  for _, k in pairs(CFG.keys) do bus.subscribe(CFG.chair, k) end
end

local pitch, sentPitch, yawSum, lastTick, ticks, lostFor = 0, 0, 0, nil, 0, 0

local function step()
  local now = os.clock()
  if lastTick == now then return end   -- physics substeps between ticks: act once per tick
  local dt = lastTick and math.min(now - lastTick, 0.2) or 0
  lastTick = now
  ticks = ticks + 1
  if ticks % 100 == 1 then scan() end
  if ticks % 20 == 0 then pump() end
  local fwd, turn = key("fwd") - key("back"), key("left") - key("right")
  local d = fwd * CFG.driveMax
  local s = turn * CFG.turnMax * (fwd ~= 0 and CFG.turnMoving or 1)
  local target = { -d + s, -d - s }   -- W: both drives at -max; A: Drive A up, Drive B down

  -- the sight sets the mount's target (t_aim, held until cleared); with no target the gunner's view in third person is used
  local look, axis = gun and (vec(gun.read("t_aim")) or (gun.read("gunner") == true and vec(gun.read("aim")) or nil)), gun and vec(gun.read("axis"))
  if gun and ticks % 20 == 0 then pcall(gun.write, "assemble", true) end
  if look and axis then
    local lh, le = angles(look)
    local bh, be = angles(axis)
    local de = le - be
    if math.abs(de) > CFG.pitchDead then
      pitch = clamp(pitch + CFG.pitchSign * CFG.pitchRate * de * dt, -CFG.pitchMax, CFG.pitchMax)
    end
    local err = wrap180(lh - bh)
    if fwd == 0 and turn == 0 and math.abs(err) > CFG.yawDead then
      if err * yawSum < 0 or math.abs(err) > CFG.yawIZone then yawSum = 0 end   -- passed the mark or far off
      yawSum = clamp(yawSum + CFG.yawI * err * dt, -CFG.yawIMax, CFG.yawIMax)
      local r = CFG.yawSign * clamp(CFG.yawGain * err + yawSum, -CFG.yawMax, CFG.yawMax)
      target = { r, -r }
    else
      yawSum = 0
    end
    lostFor = 0
    watch(string.format("elev %.1f/%.1f tilt %.1f yaw err %.1f", le, be, pitch, err))
  else
    lostFor = lostFor + dt
    if lostFor > CFG.lost then pitch = pitch * math.exp(-dt) end
    yawSum = 0
    watch(gun and "no target and no gunner view" or "no mount cable")
  end
  slew(target, dt)
  if math.abs(pitch - sentPitch) > 0.01 or ticks % 100 == 1 then   -- a track write re-lays the suspension: only on change
    sentPitch = pitch
    for _, t in ipairs(tracks) do t.write("pitch", pitch) end
  end
  if #tracks == 0 then watch("no track cable") end
end

function loop()
  local ok, err = pcall(step)
  if not ok then watch("ERROR " .. tostring(err)) end
end
