-- T-72B3M in one Luacuit, CC mode: the tank's CC programs (cc-scripts/t-72b3m), side by side as on its computers:
--   AIM_HULL  turret with stabiliser, ballistic computer, rangefinder, AR HUD   (1_aim_hull, computer 1989)
--   SYNAIM    gun elevation                                                   (2_synaim, computer 2011)
--   STAB      both motors on 1_aim_hull's world aim every step              (luacuit/tank_stab.lua)
--   PUMP      fuel from every tank to every engine                            (3_pump_mk2)
-- What the CC peripherals gave now comes from the vehicle:
--   the look (camera of whoever sits, 3rd person or sight): cannon mount "Cannon" on the bus
--   the rangefinder: chair Space lases with the cannon mount (no camera relay); chair T / Y = range knob
--   hull pose: phys; motors: bus "Yaw" / "Pitch" (Angle mode, Joint backend)
--   chair: AUTO while someone sits, MANUAL (chair yaw / pitch keys) in a Modern Arsenal sight post of this gun
-- Cables from the Luacuit: AR Controller (HUD), fuel tanks and engines, ammo rack.
-- Sight (Modern Arsenal): the gun follows the sight's own target (s1_target), the range is shared with the sight
--   through its sN_range_set input (needs the patched modernarsenal jar; without it the sight keeps its own range)
-- Through a sight post whose station drives, the mod's own sight drive lays the gun (HW.sightDrive): it turns the
--   bearings from the real barrel to its target, so there is nothing to calibrate and it is as smooth as without the script
-- Wire a Cimulink Input Port into input "tick": it keeps the Luacuit in the game tick.

local HW = {
  chair = "Control Chair",
  gun = "Cannon",              -- CBC cannon mount (look, lase, muzzle)
  yawMotor = "Yaw",
  pitchMotor = "Pitch",
  sight = "Sight",
  sightPosts = { 1 },          -- sight posts of this gun: looking through one lays the gun on the look
  shareRange = true,           -- pass the range taken outside the sight (chair lase, knob) to the sight. false: the sight keeps
                               -- its own range (none = the barrel stays parallel to the gaze, as without the script)
  sightTrim = true,            -- through a sight post: the script's open-loop aim is corrected by what the sight sees (its barrel against its
                               -- target), a slow integral that takes out a wrong zero angle (pitchZero, yawOffset)
  sightTrimRate = 1.0,         -- 1/s: how fast the correction follows (only while barrel and target stand still)
  sightTrimMax = 4,            -- deg: the correction never exceeds this
  sightTrimFile = "t72_sight_trim.txt",  -- the learned correction is kept here and loaded at start: no error after a restart
  modAim = true,               -- outside the sight too (chair AUTO): the script gives the sight station the world point of its target
                               -- (input sN_aim_at of the patched jar) and the MOD lays both bearings every game tick: stabilised, closed
                               -- loop on the real barrel, no zero angles, no 250 ms Luacuit step in the loop. false = the script lays it
                               -- itself as before. Needs the station linked to both bearings with Drives on (as for sightDrive)
  sightDrive = true,           -- through a post whose station drives (and has the bearings linked) the mod lays the gun itself,
                               -- closed loop on the real barrel: the script lets go of both motors. false = the script lays it
  jointP = 36, jointD = 7.5,   -- Joint Gain P / D set in both motor UIs
  -- tank_stab inputs
  yawSign = -1, yawOffset = 0,   -- yaw motor; deg with the barrel along hull +z (1_aim_hull TUNE.yawOffset)
  pitchSign = 1, pitchZero = -0.8,   -- pitch motor; deg with the barrel along the deck (2_synaim CFG.pitchZero)
  pitchMin = -14, pitchMax = 89,     -- deg above the deck
}

-- what the programs see in place of CC peripherals: each runs in its own environment, as on its own computer.
-- (LuaJ counts the locals of enclosing functions too: 1_aim_hull leaves room for few, so the helpers live in this block)
local ENV = {}
do
  local atan2 = math.atan2 or math.atan
  local WATCH = {}               -- Luacuit status lines, sent every step (the block shows only the last step's)

  -- LuaJ's string.format ignores width, precision and flags of %f and %s
  local rawFormat = string.format
  local function pad(s, flags, width)
    width = tonumber(width) or 0
    if #s >= width then return s end
    if flags:find("-", 1, true) then return s .. (" "):rep(width - #s) end
    if flags:find("0", 1, true) then
      local sign, rest = s:match("^([+%- ]?)(.*)$")
      return sign .. ("0"):rep(width - #s) .. rest
    end
    return (" "):rep(width - #s) .. s
  end
  local function signed(neg, digits, flags)
    if neg then return "-" .. digits end
    if flags:find("+", 1, true) then return "+" .. digits end
    if flags:find(" ", 1, true) then return " " .. digits end
    return digits
  end
  local function fixed(v, prec, flags)
    if v ~= v then return "nan" end
    if math.abs(v) >= 1e15 then return tostring(v) end
    local digits = rawFormat("%d", math.floor(math.abs(v) * 10 ^ prec + 0.5))
    if prec > 0 then
      if #digits <= prec then digits = ("0"):rep(prec - #digits + 1) .. digits end
      digits = digits:sub(1, -prec - 1) .. "." .. digits:sub(-prec)
    end
    return signed(v < 0, digits, flags)
  end
  local function format(fmt, ...)
    local args, i = table.pack(...), 0
    return (fmt:gsub("%%([-+ #0]*)(%d*)(%.?)(%d*)([%a%%])", function(flags, width, dot, prec, conv)
      if conv == "%" then return "%" end
      i = i + 1
      local v = args[i]
      if conv == "f" or conv == "F" or conv == "d" or conv == "i" then
        local n = tonumber(v)
        if not n then error(("bad argument #%d to 'format' (number expected, got %s)"):format(i + 1, type(v)), 3) end
        if conv == "d" or conv == "i" then
          return pad(signed(n < 0, rawFormat("%d", math.floor(math.abs(n))), flags), flags, width)
        end
        return pad(fixed(n, dot == "" and 6 or tonumber(prec) or 0, flags), flags, width)
      elseif conv == "s" then
        local s = tostring(v)
        if dot ~= "" then s = s:sub(1, tonumber(prec) or 0) end
        return pad(s, flags, width)
      end
      return rawFormat("%" .. flags .. width .. dot .. prec .. conv, v)
    end))
  end

  -- ===== THE VEHICLE IN PLACE OF CC PERIPHERALS =====
  -- sleep for the programs: one "luacuit_step" event a step wakes them all at once. CC's sleep makes a timer per
  -- call, and every timer event resumes every waiting coroutine: a Luacuit coroutine is a Java thread, and those
  -- hand-offs alone ran a step past Luacuit's 250 ms
  local STEP = "luacuit_step"
  local function stepSleep(time)
    local due = os.clock() + (time or 0)
    repeat os.pullEvent(STEP) until os.clock() >= due
  end
  local function tick() stepSleep(0) end   -- a CC main-thread call: answers on the next tick

  local function busBool(dev, port) return bus.read(dev, port, false) == true end
  local function clamp(v, lo, hi) return math.max(lo, math.min(hi, v)) end
  local function busNum(dev, port, def)
    local v = bus.read(dev, port, def)
    return type(v) == "number" and v or def
  end
  local function busVec(dev, port)     -- nil when absent or zero: the mount gives (0, 0, 0) for "none"
    local v = bus.read(dev, port, false)
    return type(v) == "table" and v.x and (v.x ~= 0 or v.y ~= 0 or v.z ~= 0) and v or nil
  end

  local function inSight()
    local post = busNum(HW.sight, "station", -1)
    for _, n in ipairs(HW.sightPosts) do
      if n == post then return true end
    end
    return false
  end
  -- the sight turns the linked bearings itself, every tick, by the joint turn from the barrel as it points now to its
  -- target (closed loop: no zero angles to calibrate). While it does, the script writes nothing to the motors
  local AIMAT = {}   -- the target point given to the sight station (filled in below, with STAB)
  local function sightDrives()
    if not HW.sightDrive then return false end
    if not inSight() then return AIMAT.active() end   -- the station lays the gun on the point we gave it
    local s = "s" .. busNum(HW.sight, "station", 0) .. "_"
    return busBool(HW.sight, s .. "looked") and busBool(HW.sight, s .. "drives")
  end
  local function seated() return busBool(HW.gun, "gunner") end
  local function thirdPerson() return busBool(HW.chair, "f5") end
  -- a chair control, or the same one of the sight while looking through it (the sight takes the controls)
  local function control(port) return bus.read(inSight() and HW.sight or HW.chair, port, false) end
  local function level(v) return math.floor(math.max(0, math.min(1, v)) * 15 + 0.5) end   -- chair axis -> redstone
  local function chairAxis(port) return busNum(HW.chair, port, 0) end

  -- the redstone a program's sides got from the chair wires
  local function chairRedstone(sides)
    local rs = {}
    function rs.getAnalogInput(side)
      local v = sides[side] and sides[side]()
      if v == true then return 15 end
      return type(v) == "number" and v or 0
    end
    function rs.getInput(side) return rs.getAnalogInput(side) > 0 end
    return rs
  end

  -- Sable's CC API on the Luacuit's own body (velocity in blocks/s, spin in rad/s, world axes)
  local SUBLEVEL = {}
  function SUBLEVEL.isInPlotGrid() return true end
  function SUBLEVEL.getLogicalPose()
    tick()
    local q, p = phys.quaternionToWorld(), phys.positionCenter()
    return { orientation = { v = { x = q.x, y = q.y, z = q.z }, a = q.w }, position = { x = p.x, y = p.y, z = p.z } }
  end
  function SUBLEVEL.getVelocity()
    tick()
    local v = phys.velocity()
    return { x = v.x, y = v.y, z = v.z }
  end
  function SUBLEVEL.getAngularVelocity()
    tick()
    local w = phys.angularVelocity()
    return { x = w.x, y = w.y, z = w.z }
  end

  -- synaxis_dynamic_motor in Angle mode on the bus
  local function busMotor(dev)
    local m = {}
    local function deg()
      local a = bus.read(dev, "angle", false)
      return type(a) == "number" and math.deg(a) or nil
    end
    function m.getMotorRuntime()
      tick()
      local a = deg()
      if not a then return nil end
      return { currentAngleDegrees = a, currentSpeed = busNum(dev, "speed", 0), connected = true }
    end
    function m.getAngleDegrees() tick(); return deg() end
    m.getCurrentAngleDegrees = m.getAngleDegrees
    function m.setTarget(rad) tick(); if sightDrives() then return end; bus.write(dev, "target", rad) end
    function m.getMode() return true end
    function m.setMode() end
    function m.getMotorConfig() return { driveBackend = "joint", jointGainP = HW.jointP, jointGainD = HW.jointD } end
    function m.getGainP() return HW.jointP end
    function m.getGainI() return 0 end
    function m.getGainD() return HW.jointD end
    return m
  end

  -- player detector: the look of whoever sits (or looks through the sight: its gaze, seen from the muzzle), the
  -- cannon's muzzle and axis
  local LOOK = {}
  function LOOK.getPlayer()
    tick()
    local g = HW.gun
    local d, f, m, a = busVec(g, "look_dir"), busVec(g, "look_from"), busVec(g, "muzzle"), busVec(g, "axis")
    local tg   -- the sight's own solution: the barrel direction that puts the shell on its crosshair
    if inSight() then
      local s = "s" .. busNum(HW.sight, "station", 0) .. "_"
      d, f = busVec(HW.sight, "gaze"), m
      tg = d and busVec(HW.sight, s .. "target")
      if tg then   -- a frame mismatch would turn it far off the gaze: then the gaze is used
        local tn, gn = math.sqrt(tg.x * tg.x + tg.y * tg.y + tg.z * tg.z), math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        if tn < 1e-6 or gn < 1e-6 or (tg.x * d.x + tg.y * d.y + tg.z * d.z) / (tn * gn) < 0.9 then tg = nil end
      end
      -- no target from the sight: aim from the muzzle at the crosshair point (the sight sits off the gun)
      local pt = not tg and m and d and busNum(HW.sight, s .. "range", -1) >= 0 and busVec(HW.sight, s .. "point")
      if pt then
        local x, y, z = pt.x - m.x, pt.y - m.y, pt.z - m.z
        local n = math.sqrt(x * x + y * y + z * z)
        if n > 2 then d = { x = x / n, y = y / n, z = z / n } end
      end
    end
    if not (d and f and m and a) then return nil end
    local pv = busVec(g, "pivot") or m   -- known with the shot
    local n = math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
    local tn = tg and math.sqrt(tg.x * tg.x + tg.y * tg.y + tg.z * tg.z)
    return { yaw = math.deg(atan2(-d.x, d.z)), pitch = -math.deg(math.asin(clamp(d.y / n, -1, 1))),
      tyaw = tg and math.deg(atan2(-tg.x, tg.z)), tpitch = tg and -math.deg(math.asin(clamp(tg.y / tn, -1, 1))),
      x = f.x, y = f.y, z = f.z, mx = m.x, my = m.y, mz = m.z, ax = a.x, ay = a.y, az = a.z,
      px = pv.x, py = pv.y, pz = pv.z }
  end

  -- the cannon mount's fire control: the shot solved with the gun's own flight model (any CBC gun, read from its
  -- load or learned from its first shot). nil while the gun is not known
  local FC = {}
  function FC.solve(x, y, z)
    bus.write(HW.gun, "target", { x = x, y = y, z = z }); tick(); tick()
    local d = busVec(HW.gun, "t_aim")
    return d and { dir = d, ticks = busNum(HW.gun, "t_time", -1), ok = busBool(HW.gun, "t_ok"),
      speed = busNum(HW.gun, "speed", 0) }
  end
  -- where a shell fired now along the barrel strikes the world: p nil if nowhere
  function FC.fall()
    local speed = busNum(HW.gun, "speed", 0)
    return speed > 0 and { p = busVec(HW.gun, "fall"), ticks = busNum(HW.gun, "fall_time", -1), speed = speed } or nil
  end

  -- the real flight, all from the mount (no radio, no zero angles, no hull offsets): the muzzle and the barrel's own axis, where the
  -- shell comes down (a flight stepped with the gun's model and block rays) and when. The path between them is the
  -- constant pull that joins the two ends; n+1 points, the last one is the impact. nil while the gun is not known
  function FC.flight(n)
    local speed, T = busNum(HW.gun, "speed", 0), busNum(HW.gun, "fall_time", -1)
    local m, a, p = busVec(HW.gun, "muzzle"), busVec(HW.gun, "axis"), busVec(HW.gun, "fall")
    if not (speed > 0 and T > 0 and m and a and p) then return nil end
    local an = math.sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
    if an < 1e-6 then return nil end
    local vx, vy, vz = a.x / an * speed, a.y / an * speed, a.z / an * speed   -- blocks per tick
    local k = 2 / (T * T)
    local ax, ay, az = k * (p.x - m.x - vx * T), k * (p.y - m.y - vy * T), k * (p.z - m.z - vz * T)
    local pts = {}
    for i = 0, n do
      local t = T * i / n
      pts[#pts + 1] = { m.x + (vx + ax * t / 2) * t, m.y + (vy + ay * t / 2) * t, m.z + (vz + az * t / 2) * t }
    end
    pts[#pts] = { p.x, p.y, p.z }
    return pts, { p.x, p.y, p.z }
  end

  -- the cannon mount's rangefinder: lases along the look on a rising edge
  local LASER = {}
  -- looking through the sight, its channel's range (its own lase button, set to Space): the crosshair point
  function LASER.sight()
    if not inSight() then return nil end
    local s = "s" .. busNum(HW.sight, "station", 0) .. "_"
    return busNum(HW.sight, s .. "range", -1) >= 0 and busVec(HW.sight, s .. "point") or nil
  end
  -- the shared range: a range taken outside the sight (chair lase, knob) goes to the sight too, through the
  -- sight's sN_range_set input (Modern Arsenal patched with it). The value flips by 0.01 so a repeat is a change
  function LASER.setSightRange(dist, force)
    if LASER.noSet or not dist or not HW.shareRange then return end
    if not force and LASER.sent and math.abs(dist - LASER.sent) < 1 then return end
    LASER.sent, LASER.flip = dist, not LASER.flip
    local v = math.floor(dist + 0.5) + (LASER.flip and 0.01 or 0)
    for _, n in ipairs(HW.sightPosts) do
      if not pcall(bus.write, HW.sight, "s" .. n .. "_range_set", v) then LASER.noSet = true end
    end
  end
  function LASER.lase()
    bus.write(HW.gun, "lase", true); tick()
    bus.write(HW.gun, "lase", false); tick(); tick()
    return busBool(HW.gun, "lased") and busVec(HW.gun, "point") or nil
  end

  -- the target point for the mod: the sight station lays the gun on a world point by itself (sN_aim_at), every tick,
  -- stabilised, closed loop on the real barrel. Bus writes happen only on a change, so a point that did not move is
  -- not sent again, and a station that is not aiming gets the point again with a 1 mm flip
  local function aimPost() return HW.sightPosts[1] or 1 end
  function AIMAT.send(x, y, z)
    local n = aimPost()
    if not HW.modAim or AIMAT.noSet then return end
    local s = "s" .. n .. "_"
    local aiming = busBool(HW.sight, s .. "aiming")
    local l = AIMAT.last
    if aiming and l and AIMAT.on and math.abs(x - l[1]) < 0.1 and math.abs(y - l[2]) < 0.1 and math.abs(z - l[3]) < 0.1 then
      AIMAT.at = os.clock(); return
    end
    if AIMAT.offPending then pcall(bus.write, HW.sight, s .. "aim_off", false); AIMAT.offPending = false end
    AIMAT.flip = not AIMAT.flip
    local f = AIMAT.flip and 0.001 or 0
    if not pcall(bus.write, HW.sight, s .. "aim_at", { x = x + f, y = y, z = z }) then AIMAT.noSet = true; return end
    AIMAT.last, AIMAT.on, AIMAT.at = { x, y, z }, true, os.clock()
  end
  function AIMAT.release()
    if not AIMAT.on then return end
    AIMAT.on, AIMAT.last = false, nil
    pcall(bus.write, HW.sight, "s" .. aimPost() .. "_aim_off", true)
    AIMAT.offPending = true
  end
  -- the mod holds the point and turns the bearings: the script writes nothing to the motors
  function AIMAT.active()
    if not (HW.modAim and AIMAT.on) or os.clock() - (AIMAT.at or -9) > 0.6 then return false end
    local s = "s" .. aimPost() .. "_"
    return busBool(HW.sight, s .. "aiming") and busBool(HW.sight, s .. "drives")
  end

  -- the Stab resistor and tank_stab.lua: 1_aim_hull packs its world aim into the ratio (1 = no command), every
  -- step it becomes yaw and pitch motor targets with the hull's own tilt
  local STAB = { ratio = 1 }
  function STAB.setRatio(r) tick(); STAB.ratio = r end   -- a CC peripheral call: motorLoop runs once a tick
  local function wrapPi(a) return (a + math.pi) % (2 * math.pi) - math.pi end
  local function nearest(cur, want) return cur + wrapPi(want - cur) end
  local function toHull(q, x, y, z)   -- world -> hull frame (by the conjugate)
    local qx, qy, qz, w = -q.x, -q.y, -q.z, q.w
    local tx, ty, tz = 2 * (qy * z - qz * y), 2 * (qz * x - qx * z), 2 * (qx * y - qy * x)
    return x + w * tx + (qy * tz - qz * ty), y + w * ty + (qz * tx - qx * tz), z + w * tz + (qx * ty - qy * tx)
  end
  -- the sight's own view of the open loop: its barrel (where the gun points now) against its target (where it has to
  -- point for the shell to land on the crosshair). What the zero angles got wrong stands there as a steady difference,
  -- taken out by a slow integral that runs only while both stand still. Kept once learned: it is a calibration
  STAB.biasYaw, STAB.biasElev = 0, 0
  STAB.saved = { yaw = 0, elev = 0 }
  do   -- start from the correction learned earlier
    local okf, f = pcall(function() return HW.sightTrimFile and fs.exists(HW.sightTrimFile) and fs.open(HW.sightTrimFile, "r") end)
    if okf and f then
      local okr, t = pcall(function() local r = f.readAll(); f.close(); return textutils.unserialize(r) end)
      if okr and type(t) == "table" and tonumber(t.yaw) and tonumber(t.elev) then
        local m = HW.sightTrimMax
        STAB.biasYaw, STAB.biasElev = clamp(tonumber(t.yaw), -m, m), clamp(tonumber(t.elev), -m, m)
        STAB.saved = { yaw = STAB.biasYaw, elev = STAB.biasElev }
      end
    end
  end
  function STAB.saveTrim()
    if not HW.sightTrimFile then return end
    pcall(function()
      local f = fs.open(HW.sightTrimFile, "w")
      f.write(textutils.serialize({ yaw = STAB.biasYaw, elev = STAB.biasElev }))
      f.close()
    end)
    STAB.saved = { yaw = STAB.biasYaw, elev = STAB.biasElev }
    STAB.savedAt = os.clock()
  end
  local function wrap180(a) return (a + 180) % 360 - 180 end
  local function yawElev(v)
    local n = math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    return math.deg(atan2(-v.x, v.z)), math.deg(math.asin(clamp(v.y / n, -1, 1)))
  end
  function STAB.trim()
    if not (HW.sightTrim and inSight()) then STAB.last = nil; return end
    local s = "s" .. busNum(HW.sight, "station", 0) .. "_"
    local b, t = busVec(HW.sight, s .. "barrel"), busVec(HW.sight, s .. "target")
    if not (b and t) then STAB.last = nil; return end
    local by, be = yawElev(b)
    local ty, te = yawElev(t)
    local now, last = os.clock(), STAB.last
    STAB.last = { at = now, by = by, be = be, ty = ty, te = te }
    if not last then return end
    local dt = now - last.at
    if dt <= 0 or dt > 0.2 or math.abs(be) > 70 then return end
    local still = (math.abs(wrap180(by - last.by)) + math.abs(be - last.be)) / dt < 3
      and (math.abs(wrap180(ty - last.ty)) + math.abs(te - last.te)) / dt < 3
    local ey, ee = wrap180(ty - by), te - be
    STAB.errYaw, STAB.errElev = ey, ee
    if still and math.abs(ey) < 3 and math.abs(ee) < 3 then
      local k, m = HW.sightTrimRate * dt, HW.sightTrimMax
      STAB.biasYaw = clamp(STAB.biasYaw + ey * k, -m, m)
      STAB.biasElev = clamp(STAB.biasElev + ee * k, -m, m)
      -- settled (error small) and changed since the last save: keep it, at most once in 10 s
      if math.abs(ey) < 0.1 and math.abs(ee) < 0.1
        and (math.abs(STAB.biasYaw - STAB.saved.yaw) > 0.05 or math.abs(STAB.biasElev - STAB.saved.elev) > 0.05)
        and now - (STAB.savedAt or -100) > 10 then
        STAB.saveTrim()
      end
    end
  end
  function STAB.step()
    if sightDrives() then return end   -- the mod lays the gun through the sight
    STAB.trim()
    local r = STAB.ratio
    if r >= 1 or r < -1 then return end
    local n = math.floor((r + 1) * 2 ^ 31 + 0.5)
    local yaw, elev = math.floor(n / 65536) / 65536 * 2 * math.pi, (n % 65536 / 65535 - 0.5) * math.pi
    yaw, elev = yaw + math.rad(STAB.biasYaw), elev + math.rad(STAB.biasElev)
    local x, y, z = -math.sin(yaw) * math.cos(elev), math.sin(elev), math.cos(yaw) * math.cos(elev)
    -- where the aim sits in the hull frame once the joint spring catches up (D / P s): turned by -spin * lag
    local w = phys.angularVelocity()
    local wn = math.sqrt(w.x * w.x + w.y * w.y + w.z * w.z)
    local a = wn * HW.jointD / HW.jointP
    if a > 1e-6 then
      local kx, ky, kz = -w.x / wn, -w.y / wn, -w.z / wn
      local c, s, kd = math.cos(a), math.sin(a), (kx * x + ky * y + kz * z) * (1 - math.cos(a))
      x, y, z = x * c + (ky * z - kz * y) * s + kx * kd, y * c + (kz * x - kx * z) * s + ky * kd,
        z * c + (kx * y - ky * x) * s + kz * kd
    end
    local hx, hy, hz = toHull(phys.quaternionToWorld(), x, y, z)
    local yawCur = bus.read(HW.yawMotor, "angle", 0)
    bus.write(HW.yawMotor, "target", nearest(yawCur, math.rad(HW.yawOffset) + HW.yawSign * atan2(-hx, hz)))
    local p = math.rad(HW.pitchZero) + clamp(math.asin(clamp(hy, -1, 1)), math.rad(HW.pitchMin), math.rad(HW.pitchMax))
    local ps = HW.pitchSign
    bus.write(HW.pitchMotor, "target", nearest(bus.read(HW.pitchMotor, "angle", 0) * ps, p) * ps)
  end

  -- rednet between the programs: the last message of each protocol
  local RADIO = { box = {}, seen = {} }
  function RADIO.broadcast(msg, protocol)
    local b = RADIO.box[protocol] or { n = 0 }
    b.n, b.msg = b.n + 1, msg
    RADIO.box[protocol] = b
  end
  function RADIO.receive(protocol)
    while true do
      local b = RADIO.box[protocol]
      if b and b.n ~= RADIO.seen[protocol] then
        RADIO.seen[protocol] = b.n
        return 0, b.msg, protocol
      end
      tick()
    end
  end

  -- each program draws on its own hidden terminal, as on its own computer
  local function screen()
    local w = window.create(term.native(), 1, 1, 51, 19, false)
    return setmetatable({ current = function() return w end, native = term.native, redirect = term.redirect },
      { __index = w })
  end

  -- short lines for the Luacuit's watch panel (it cuts a long one): the sight's barrel against its gaze and target
  local function sightDbg()
    if not inSight() then WATCH.sight, WATCH.sightEl, WATCH.trim = "not in a sight post", nil, nil; return end
    local s = "s" .. busNum(HW.sight, "station", 0) .. "_"
    local g, b, t = busVec(HW.sight, "gaze"), busVec(HW.sight, s .. "barrel"), busVec(HW.sight, s .. "target")
    local function len(v) return math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z) end
    local function el(v) return v and format("%+.2f", math.deg(math.asin(clamp(v.y / len(v), -1, 1)))) or "-" end
    local off = "-"
    if b and t then
      off = format("%.2f", math.deg(math.acos(clamp((b.x * t.x + b.y * t.y + b.z * t.z) / (len(b) * len(t)), -1, 1))))
    end
    WATCH.sight = format("range %.1f  drives %s  looked %s", busNum(HW.sight, s .. "range", -1),
      tostring(busBool(HW.sight, s .. "drives")), tostring(busBool(HW.sight, s .. "looked")))
    WATCH.sightEl = format("gaze %s  barrel %s  target %s  off %s", el(g), el(b), el(t), off)
    WATCH.modAim = AIMAT.on and (AIMAT.active() and "mod lays" or "point sent") or "off"
    WATCH.trim = format("trim yaw %+.2f elev %+.2f  err %+.2f/%+.2f", STAB.biasYaw, STAB.biasElev,
      STAB.errYaw or 0, STAB.errElev or 0)
  end

  for k, v in pairs({ HW = HW, WATCH = WATCH, format = format, busMotor = busMotor, LOOK = LOOK, sublevel = SUBLEVEL,
    RADIO = RADIO, screen = screen, sleep = stepSleep, STEP = STEP, chairRedstone = chairRedstone, seated = seated, inSight = inSight,
    level = level, chairAxis = chairAxis, LASER = LASER, STAB = STAB, FC = FC, AIMAT = AIMAT,
    thirdPerson = thirdPerson, control = control, sightDbg = sightDbg }) do
    ENV[k] = v
  end
end

-- ====================================================================================================
-- 1_aim_hull: turret, ballistics, rangefinder, AR HUD
-- ====================================================================================================
local function AIM_HULL(_ENV)
-- 1_aim_hull.lua: turret stabilizer + AR HUD; the cannon mount solves the shot

local CFG = {}

-- ===== TANK =====
local PLAYER_NAME = "dimamarttt"

local TANK = {
  radio = "t72b3m",   -- tank radio name: same in 2_synaim.lua, different for every tank
  -- sides
  redstoneSide = "bottom",
  manualLeftSide = "back",
  manualRightSide = "top",
  hudSide = "left",
  scopeSide = "right",

  -- switches
  hudMode = "hold",
  hudInvert = false,
  scopeMode = "hold",
  scopeInvert = true,

  -- ground
  groundBelowFeet = 2.8,   -- blocks from the gun pivot down to the ground (look with nothing lased)
  gunBack = 0,         -- blocks the turret axis sits behind the eye along the hull

  -- camera
  view = "chair",
  chairBack = 1,       -- chair menu: 3rd person backward scale
  chairUp = 1,         -- chair menu: 3rd person vertical scale
  chairBase = 11,      -- chair body (turret) block bounds max-min X+Y+Z (4+3+4); camera = eye - look*base*Back + up*base/3*Up
  lookInHull = false,  -- start value (V on the computer flips it, saved in look_mode.txt):
                       -- true  = chair "Follow Ship": player look is in hull axes
                       -- false = chair "Absolute":    player look is already world axes
  lookSide = "",       -- optional redstone side: powered = ABSOLUTE (world look), unpowered = FOLLOW SHIP
  lookInvert = false,

  -- scope
  scopeFwd = 2.3,
  scopeRight = -1,
  scopeUp = 0,
  scopePitch = 3.1,
  scopePivot = 1,
  scopeOnGun = true,

  -- laser rangefinder: Synaxis camera in the barrel (follow body), its ray relayed by the gun computer
  -- (2_synaim, same ID). A pulse on laseSide aims the barrel straight at points of the look line (first the
  -- ground, then the range of what the barrel hit, its height plane, nearer when nothing returns); a steady
  -- hit on the look line is taken. The gun sees from below the camera: what it cannot see fails, not lies
  camAim = true,
  camFwd = 0,          -- blocks the camera centre sits ahead of the gun pivot along the barrel (in the chamber, on the pitch axis)
  camUp = -0.36,       -- m the camera ray runs above the gun pivot (its hits on flat ground came out this much low)
  camTimeout = 0.5,    -- s: relay message age
  laseSide = "front",  -- chair Space (b2): lases while held, release cancels
  rangeRate = 60,      -- m/s: range knob (chair Roll T/Y through the gun computer), up to x5 when held 1 s
  laseGate = 0.5,      -- deg: camera ray off the look-line point for a shot
  camPitch = 0.18,     -- deg: camera ray elevation minus the barrel command (elevTrim excluded) at rest ("LASE timeout ... camera elevation")
  laseSettle = 0.1,    -- s the barrel stays on the point before a sample (camera ray period 2 ticks)
  laseSamples = 3,     -- relay messages in a row with the same ray (range and direction) before a sample
  laseSteady = 0.2,    -- deg: ray direction change that still counts as the same ray
  laseTime = 8,        -- s before giving up
  laseMin = 3,         -- m: a shorter ray means something covers the lens, not a target
  laseTol = 0.8,       -- m (+ 0.5 % of the range): a hit this close to the look line is what you look at
  laseGround = 0.6,    -- m: a hit this close to the ground plane at or past the aimed point = you look at the ground
  laseFloor = 40,      -- m along the look: the nearest point the no-return sweep tries (nearer lifts the barrel)
  laseUnder = 2,       -- m (+ 1 %): a hit this far under the look line is the target's face the gun sees from below,
                       -- taken when the look point itself is out of the gun's sight
  laseShots = 6,       -- shots at most
  laseMode = "fixed",  -- "auto":  lased point while you look that way (laseHold), else the ground plane
                       -- "fixed": lased range kept for any direction until the next lase (War Thunder);
                       --          the ground plane only before the first lase
  laseHold = 3,        -- deg ("auto"): look off the lasing direction before falling back to the ground plane
  laseBeamHold = 2,    -- s the HUD beam stays on the measured point (green = taken, red = failed)
  laseBeamColor = 0xFFFF3030,  -- beam while lasing

  -- HUD
  hudLegend = true,
  hudLabels = true,
  hudCalib = false,
  hudDebug = false,
}

-- ===== TUNING =====
local TUNE = {
  -- axes
  invertRedstone  = false,
  yawSign         = -1,
  headingSign     = -1,
  hullYawOffset   = -90,
  aimYawOffset    = -90,
  yawOffset       = 0,     -- deg, motor angle with the barrel along hull +z

  -- manual
  manualMaxRate   = 60,
  manualAccel     = 180,
  manualDecel     = 360,
  manualDeadzone  = 1,
  manualCurve     = 2.5,
  manualHold      = 0.5,
  manualFall      = 0.3,

  -- aim
  maxRate         = 90,
  maxAccel        = 360,
  rateKp          = 4.0,
  stopRadius      = 0.3,
  aimFF           = 1.0,
  aimFFEma        = 0.5,

  -- stabilizer
  luaStab         = true,   -- auto aim through the Luacuit: world aim -> kinetic resistor "Stab", it drives both motors
  elevRate        = 30,     -- deg/s, deg/s^2: world elevation planner for the Luacuit
  elevAccel       = 120,
  hullLead        = 0.05,
  hullPredict     = 1.0,
  dampLead        = "auto",
  accelLead       = "auto",
  maxLead         = 30,
  tiltAim         = true,
  tiltMin         = 1,
  groundTilt      = 3,
  groundSmooth    = 2,      -- s, the feet bob on the springs; the ground under them does not
  groundJump      = 1.5,    -- blocks: a new ground level is taken at once
  hullRateSource  = "physics",
  hullRateSmooth  = 0.2,
  requireJoint    = true,
  jointMaxP       = 36,
  clockScale      = 1,      -- os.clock here counts game ticks: calibrating under lag halved every rate
  qHoldTicks      = 20,

  -- guard
  guardRate       = 40,
  guardFlips      = 4,
  guardWindow     = 1.0,
  guardMaxRate    = 400,
  guardQuiet      = 15,
  guardRelease    = 1.0,
  stabScaleMin    = 0.25,

  -- ballistics
  ballistic       = true,
  rangeMax        = 500,
  swingSmooth     = 0.5,    -- share of the old turret slew rate kept each reading

  -- HUD look
  hud             = true,
  hudPeriod       = 0.2,    -- s, ~400 AR calls a frame
  hudRingDist     = 64,
  hudRingSize     = 1.0,
  hudSightRadius  = 16,
  hudOnTarget     = 0.5,
  hudEyeHeight    = 1.62,
  hudHullFront    = 0,
  hudGunTimeout   = 0.5,
  hudTextX        = 8,
  hudTextY        = 170,
  hudArc          = true,
  hudTrueFall     = true,   -- the impact mark and the shell line from the mount's own muzzle, axis and fall point (false: rebuilt from motor angles)
  hudArcSegments  = 12,
  hudArcColor     = 0xFF40FFFF,
  hudArcWidth     = 1,      -- strokes across the shell line
  hudArcSpread    = 0.15,   -- m between strokes: a fixed size, thin without zoom, readable in zoom
  hudCrossMax     = 1.5,    -- m: impact mark arm length cap (keeps it small in zoom)
  hudDebugFile    = "hud_debug.txt",

  -- radio, logs
  radioPeriod     = 0.1,
  monitorScale    = 0.5,
  stateLogFile    = "hull_state_log.txt",
  stateLogPeriod  = 1.0,
  stateLogMaxBytes = 150000,   -- a Luacuit's files: 1 MB
  eventLogMaxBytes = 32000,
}
for _, t in ipairs({ TANK, TUNE }) do
  for k, v in pairs(t) do
    if CFG[k] == nil then CFG[k] = v end
  end
end

CFG.barrelLength, CFG.elevTrim = 0, 0   -- the mount gives the barrel; its flight model needs no trim

local NAMES = {   -- files and radio protocols
  log = "hull_jumps.txt",
  aim = "aim_" .. CFG.radio,
  gun = "gun_" .. CFG.radio,
  cam = "cam_" .. CFG.radio,
  myMotor = "hull_motor.txt",
  otherMotor = "pitch_motor.txt",
  ground = "ground_y.txt",
  look = "look_mode.txt",
  stateHeader = "# time clock mode aim tgt ref world err drift cmd drive stab mot act hull hr hrPose ff lr loop_ms (rates: deg per game second)",
}

-- ===== PERIPHERALS =====
local function readSide(path)
  if not fs.exists(path) then return nil end
  local f = fs.open(path, "r")
  local s = f.readAll(); f.close()
  s = s and s:gsub("%s+", "")
  return (s and s ~= "") and s or nil
end

local function writeSide(path, side)
  local f = fs.open(path, "w"); f.write(side); f.close()
end

local motorSide = HW.yawMotor
local motor = busMotor(HW.yawMotor)

local det = LOOK

local modemSide = "built-in"

assert(sublevel, "sublevel API not available")
assert(sublevel.isInPlotGrid and sublevel.isInPlotGrid(),
  "computer is not inside a Sable plot grid")

local mon = peripheral.find("monitor")
if mon then
  pcall(mon.setTextScale, CFG.monitorScale)
  mon.setBackgroundColor(colors.black)
  mon.setTextColor(colors.white)
  mon.clear()
end

local ar = CFG.hud and peripheral.find("ar_controller") or nil
local stab = CFG.luaStab and STAB or nil

local clockScale = 1
local function gnow() return os.clock() / clockScale end
local function calibrateClock()
  if CFG.clockScale > 0 then
    clockScale = CFG.clockScale; return
  end
  local c0, e0 = os.clock(), os.epoch("utc")
  sleep(1)
  local real = (os.epoch("utc") - e0) / 1000
  if real > 0.2 then
    clockScale = math.max(0.5, math.min(4, (os.clock() - c0) / real))
  end
end

-- ===== LOGS =====
local function freeSpace() return fs.getFreeSpace("/") or 0 end
local function fileSize(p)
  local ok, s = pcall(fs.getSize, p)
  return ok and s or 0
end
local function rotate(p)
  local old = (p:gsub("%.txt$", "")) .. "_old.txt"
  if fs.exists(old) then pcall(fs.delete, old) end
  if fs.exists(p) then pcall(fs.move, p, old) end
end
local function stamp() return ("%s %8.2f"):format(os.date("%H:%M:%S"), os.clock()) end

local stateLogF, stateLogBytes, stateLogLines = nil, 0, 0

local function openStateLog()
  rotate(CFG.stateLogFile)
  stateLogBytes = 0
  local ok, h = pcall(fs.open, CFG.stateLogFile, "w")
  stateLogF = (ok and h) or nil
  if stateLogF then
    pcall(function() stateLogF.writeLine(NAMES.stateHeader) end)
  end
end

local function stateLog(line)
  if not stateLogF then return end
  if stateLogBytes + #line > CFG.stateLogMaxBytes then
    pcall(function() stateLogF.close() end)
    openStateLog()
    if not stateLogF then return end
  end
  if freeSpace() < 4000 then
    pcall(function() stateLogF.close() end); stateLogF = nil; return
  end
  if not pcall(function() stateLogF.writeLine(line) end) then
    pcall(function() stateLogF.close() end); stateLogF = nil; return
  end
  stateLogBytes = stateLogBytes + #line + 1
  stateLogLines = stateLogLines + 1
  if stateLogLines % 5 == 0 then pcall(function() stateLogF.flush() end) end
end

local function logEvent(text)
  local line = ("[%s] %s"):format(stamp(), text)
  stateLog("EV " .. line)
  if freeSpace() < 4000 then return end
  if fileSize(NAMES.log) > CFG.eventLogMaxBytes then rotate(NAMES.log) end
  pcall(function()
    local f = fs.open(NAMES.log, "a")
    if not f then return end
    f.writeLine(line)
    f.close()
  end)
end

local function dumpCFG()
  stateLog("=== START " .. os.date() .. " ===")
  for k, v in pairs(CFG) do stateLog(("CFG.%-20s = %s"):format(k, tostring(v))) end
  stateLog(("motorSide  = %s"):format(tostring(motorSide)))
  stateLog("--- RUNTIME ---")
end

-- ===== MATH =====
local atan2 = math.atan2 or math.atan
local function wrap180(a)
  while a > 180 do a = a - 360 end
  while a < -180 do a = a + 360 end
  return a
end
local function clamp(v, lo, hi) return math.max(lo, math.min(hi, v)) end
local function viewDir(y, p)
  local ry, rp = math.rad(y), math.rad(p)
  return -math.sin(ry) * math.cos(rp), -math.sin(rp), math.cos(ry) * math.cos(rp)
end
local function rotateByInverse(q, vx, vy, vz)
  local qx, qy, qz, qw = -q[1], -q[2], -q[3], q[4]
  local tx = 2 * (qy * vz - qz * vy)
  local ty = 2 * (qz * vx - qx * vz)
  local tz = 2 * (qx * vy - qy * vx)
  return vx + qw * tx + (qy * tz - qz * ty),
      vy + qw * ty + (qz * tx - qx * tz),
      vz + qw * tz + (qx * ty - qy * tx)
end
local function rotateBy(q, vx, vy, vz)
  return rotateByInverse({ -q[1], -q[2], -q[3], q[4] }, vx, vy, vz)
end
local function cross(ax, ay, az, bx, by, bz)
  return ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx
end
local function norm(x, y, z)
  local n = math.sqrt(x * x + y * y + z * z)
  if n < 1e-9 then return 0, 0, 0 end
  return x / n, y / n, z / n
end

-- ===== INPUTS =====
local active
do
  local lastRaw, lastRawChange, activeState = false, 0, false
  function active()
    local raw = redstone.getInput(CFG.redstoneSide)
    if CFG.invertRedstone then raw = not raw end
    local now = os.clock()
    if raw ~= lastRaw then lastRaw, lastRawChange = raw, now end
    if raw ~= activeState and (now - lastRawChange) > 0.3 then activeState = raw end
    return activeState
  end
end

-- the held signal is jumpy (15 -> 8 -> 15 every 0.2 s): hold its peak so
-- the dips don't jerk the turret; release still stops at once
local readManualRaw
do
  local manLevel, manLevelDir, manLevelT, manPeakT = 0, 0, nil, nil

  function readManualRaw()
    local l, r = 0, 0
    if CFG.manualLeftSide ~= "" then l = redstone.getAnalogInput(CFG.manualLeftSide) or 0 end
    if CFG.manualRightSide ~= "" then r = redstone.getAnalogInput(CFG.manualRightSide) or 0 end
    if l <= CFG.manualDeadzone then l = 0 end
    if r <= CFG.manualDeadzone then r = 0 end
    if (l > 0 and r > 0) or (l == 0 and r == 0) then
      manLevelDir = 0
      return 0, 0, l, r
    end
    local dir = (l > 0) and -1 or 1
    local raw, now = math.max(l, r), gnow()
    if dir ~= manLevelDir or raw >= manLevel then
      manLevel, manPeakT = raw, now
    elseif now - manPeakT > CFG.manualHold then
      manLevel = manLevel + (raw - manLevel) * clamp((now - manLevelT) / CFG.manualFall, 0, 1)
    end
    manLevelDir, manLevelT = dir, now
    return dir, clamp((manLevel / 15) ^ CFG.manualCurve, 0, 1), l, r
  end
end

local SIDES = { "bottom", "top", "left", "right", "front", "back" }
local function inputs()
  local t = {}
  for _, s in ipairs(SIDES) do t[#t + 1] = s .. "=" .. (redstone.getAnalogInput(s) or 0) end
  return table.concat(t, " ")
end

local function switch(side, mode, invert, on)
  local s = { on = on, last = nil }
  function s.read()
    if side ~= "" then
      local raw = redstone.getInput(side)
      if mode == "hold" then
        s.on = raw ~= invert
      else
        if raw and s.last == false then s.on = not s.on end
        s.last = raw
      end
    end
    return s.on
  end
  return s
end
local hudSw = switch(CFG.hudSide, CFG.hudMode, CFG.hudInvert, true)
local scopeSw = switch(CFG.scopeSide, CFG.scopeMode, CFG.scopeInvert, false)

local S = {
  ok = false,
  servo = false,
  hudOn = false, calib = CFG.hudCalib, scope = false,
  q = nil, qMissingTicks = 0,
  hull = nil, hullRate = 0,
  cur = nil, mSpd = 0, curRate = 0,
  modeNow = nil,
  manualDir = 0, manualSpd = 0, manualL = 0, manualR = 0, manualRampSpd = 0,
  aimYawRate = 0, aimYawAt = 0,
  trim = CFG.elevTrim,
}

do
  local m = readSide(NAMES.look)
  if m == "hull" then S.lookHull = true
  elseif m == "world" then S.lookHull = false
  else S.lookHull = CFG.lookInHull end
end

-- hull = true: player yaw/pitch are in hull axes (Follow Ship camera)
-- hull = false: they are world axes (Absolute camera)
local function setLook(hull, why)
  if S.lookHull == hull then return end
  S.lookHull = hull
  S.aimYawAt, S.aimYawRate = 0, 0     -- no feed-forward spike from the frame change
  pcall(writeSide, NAMES.look, hull and "hull" or "world")
  logEvent("LOOK: " .. (hull and "HULL (follow ship)" or "WORLD (absolute)") .. " by " .. (why or "?"))
end

local function autoMode()
  return active() and not S.scope
end

local function relativeAim()
  if not (S.aimYaw and S.aimPitch) then return nil end
  if S.q then
    local vx, vy, vz = rotateByInverse(S.q, viewDir(S.aimYaw, S.aimPitch))
    return math.deg(atan2(-vx, vz)), -math.deg(math.asin(clamp(vy, -1, 1)))
  end
  if S.hull then return wrap180(S.aimYaw - S.hull), S.aimPitch end
  return nil
end

-- camera ray from the gun computer: world dir, dist from 0.6 ahead of the camera centre
local function camRay()
  local c = S.cam
  if CFG.camAim and c and gnow() - c.at < CFG.camTimeout then return c end
end

local function playerLoop()
  while true do
    if not (active() or S.hudOn) then
      S.ok = false
      S.aimYawRate, S.aimYawAt, S.aimPitchRate = 0, 0, 0
      S.sightTgt = false
      sleep(0.1)
    else
      local okp, p = pcall(det.getPlayer, PLAYER_NAME, 4)
      if okp and p and p.yaw and p.pitch and p.x then
        local nowT = gnow()
        local yaw, pitch = p.yaw, p.pitch
        S.rawYaw, S.rawPitch = yaw, pitch
        if S.lookHull and S.q then
          local x, y, z = rotateBy(S.q, viewDir(yaw, pitch))
          yaw, pitch = math.deg(atan2(-x, z)), -math.deg(math.asin(clamp(y, -1, 1)))
        end
        if S.aimYaw and S.aimYawAt > 0 and nowT > S.aimYawAt then
          local rawRate = wrap180(yaw - S.aimYaw) / (nowT - S.aimYawAt)
          S.aimYawRate = S.aimYawRate * (1 - CFG.aimFFEma) + rawRate * CFG.aimFFEma
        else
          S.aimYawRate = 0
        end
        if S.aimPitch and S.aimYawAt > 0 and nowT > S.aimYawAt then
          local rawP = (pitch - S.aimPitch) / (nowT - S.aimYawAt)
          S.aimPitchRate = (S.aimPitchRate or 0) * (1 - CFG.aimFFEma) + rawP * CFG.aimFFEma
        else
          S.aimPitchRate = 0
        end
        S.aimYaw, S.aimPitch = yaw, pitch
        local ty, tp = p.tyaw, p.tpitch
        if ty and S.lookHull and S.q then
          local x, y, z = rotateBy(S.q, viewDir(ty, tp))
          ty, tp = math.deg(atan2(-x, z)), -math.deg(math.asin(clamp(y, -1, 1)))
        end
        if ty then
          if S.sightTgt and S.sightAt and nowT > S.sightAt then
            local dtT, k = nowT - S.sightAt, CFG.aimFFEma
            S.sightYawRate = (S.sightYawRate or 0) * (1 - k) + wrap180(ty - S.sightYaw) / dtT * k
            S.sightPitchRate = (S.sightPitchRate or 0) * (1 - k) + (tp - S.sightPitch) / dtT * k
          else
            S.sightYawRate, S.sightPitchRate = 0, 0
          end
          S.sightYaw, S.sightPitch, S.sightAt, S.sightTgt = ty, tp, nowT, true
        else
          S.sightTgt, S.sightYawRate, S.sightPitchRate = false, 0, 0
        end
        -- the gun pivot stands in for the player, the camera is the mount's look_from
        S.px, S.py, S.pz, S.peye = p.px, p.py, p.pz, 0
        CFG.barrelLength = math.sqrt((p.mx - p.px) ^ 2 + (p.my - p.py) ^ 2 + (p.mz - p.pz) ^ 2)
        S.cx, S.cy, S.cz = p.x, p.y, p.z
        S.aimYawAt = nowT
        S.ok = true
      else
        S.ok = false; S.aimYawRate = 0; S.aimPitchRate = 0; S.sightTgt = false; sleep(0.1)
      end
    end
  end
end

local function manualLoop()
  local wasActive = autoMode()
  local last = gnow()
  while true do
    local now = gnow()
    local dt = clamp(now - last, 0.02, 0.3); last = now
    if CFG.lookSide ~= "" then
      setLook(redstone.getInput(CFG.lookSide) == CFG.lookInvert, "redstone")
    end
    local isActive = autoMode()
    S.servo = isActive
    if isActive ~= wasActive then
      S.manualRampSpd = 0
      logEvent(isActive and "MODE: MANUAL -> AUTO" or "MODE: AUTO -> MANUAL")
    end
    wasActive = isActive
    if isActive then
      S.manualDir, S.manualSpd, S.manualL, S.manualR = 0, 0, 0, 0
      S.manualRampSpd = 0
    else
      S.manualDir, S.manualSpd, S.manualL, S.manualR = readManualRaw()
      local targetRate = S.manualDir * S.manualSpd * CFG.manualMaxRate
      local err = targetRate - S.manualRampSpd
      local step = ((S.manualDir == 0) and CFG.manualDecel or CFG.manualAccel) * dt
      if math.abs(err) <= step then
        S.manualRampSpd = targetRate
      else
        S.manualRampSpd = S.manualRampSpd + (err > 0 and step or -step)
      end
    end
    sleep(0.03)
  end
end

-- ===== SENSORS =====
local turretRate
do
  local lastAngle, lastAngleT
  function turretRate()
    local now = gnow()
    if lastAngle and now - lastAngleT >= 0.05 then
      local k = CFG.swingSmooth
      S.curRate = S.curRate * k + wrap180(S.cur - lastAngle) / (now - lastAngleT) * (1 - k)
    end
    if not lastAngle or now - lastAngleT >= 0.05 then lastAngle, lastAngleT = S.cur, now end
  end
end

local function angleLoop()
  local runtime = motor.getMotorRuntime
  while true do
    local got = false
    if runtime then
      local ok, r = pcall(runtime)
      if ok and type(r) == "table" and type(r.currentAngleDegrees) == "number" then
        S.cur = r.currentAngleDegrees
        if type(r.currentSpeed) == "number" then S.mSpd = math.deg(r.currentSpeed) end
        got = true
      else
        runtime = nil
      end
    end
    if not got then
      local ok, v = pcall(motor.getAngleDegrees)
      if ok and type(v) == "number" then S.cur = v else sleep(0.05) end
    end
    if S.cur then turretRate() end
  end
end

local readPose
do
  local hullLastH, hullLastT
  function readPose()
    local ok, pose = pcall(sublevel.getLogicalPose)
    if ok and pose and pose.orientation and pose.position then
      local ori = pose.orientation
      local x, y, z, w = ori.v.x, ori.v.y, ori.v.z, ori.a
      local n = math.sqrt(x * x + y * y + z * z + w * w)
      if n > 0.5 then
        x, y, z, w = x / n, y / n, z / n, w / n
        S.q = { x, y, z, w }; S.qMissingTicks = 0
        if type(pose.position.y) == "number" then S.hullY = pose.position.y end
        local fx = 2 * (x * z + w * y)
        local fz = 1 - 2 * (x * x + y * y)
        local h = wrap180(math.deg(atan2(fx, fz)) * CFG.headingSign + CFG.hullYawOffset)
        local now = gnow()
        if hullLastH and now > hullLastT then
          local r = wrap180(h - hullLastH) / (now - hullLastT)
          local k = CFG.hullRateSmooth
          S.hullRatePose = (S.hullRatePose or 0) * k + r * (1 - k)
        end
        if now > (hullLastT or -1) then hullLastH, hullLastT = h, now end
        S.hull, S.hullT = h, now
        if CFG.hullRateSource ~= "physics" then S.hullRate = S.hullRatePose or 0 end
      end
      return true
    end
    S.qMissingTicks = S.qMissingTicks + 1
    if S.qMissingTicks > CFG.qHoldTicks then S.q = nil end
    return false
  end
end

local function poseLoop()
  while true do
    if not readPose() then sleep(0.05) end
  end
end

-- hull yaw rate for the stabilizer; hull velocity for the ballistics,
-- because cbc_aero_velocity_fix adds the vehicle's velocity to every shell
local function motionLoop()
  while true do
    local okl, v = pcall(sublevel.getVelocity)
    if okl and type(v) == "table" and type(v.x) == "number" then
      S.vel = { v.x / 20, v.y / 20, v.z / 20 }   -- blocks/tick, world axes
    else
      S.vel = nil
      sleep(0.05)
    end
    local okv, av = pcall(sublevel.getAngularVelocity)
    if okv and type(av) == "table" and type(av.y) == "number" then
      S.spin = { av.x, av.y, av.z }               -- rad/s, world axes
      if CFG.hullRateSource == "physics" then S.hullRate = math.deg(av.y) * CFG.headingSign end
    else
      S.spin = nil
      if CFG.hullRateSource == "physics" then S.hullRate = S.hullRatePose or 0 end
      sleep(0.05)
    end
  end
end

-- ===== STABILIZER =====
local yawOffset = CFG.yawOffset
local cmdRate = 0
local ref = nil
local dampLead = 0
local accelLead = 0
-- share of the hull-rate lead. The lead gives the hull negative damping: on grass
-- friction eats it, on a slippery floor the hull spins up. Halved on each GUARD
local stabScale = 1
local guard = { on = false, lastSign = 0, flips = {}, lockTgt = nil, quietSince = nil,
  repeats = 0, offAt = -100 }

local function guardCheck(now, hullRate)
  local g = guard
  if math.abs(hullRate) > CFG.guardRate then
    local sgn = hullRate > 0 and 1 or -1
    if sgn ~= g.lastSign then
      if g.lastSign ~= 0 then g.flips[#g.flips + 1] = now end
      g.lastSign = sgn
    end
  end
  while g.flips[1] and now - g.flips[1] > CFG.guardWindow do table.remove(g.flips, 1) end
  if not g.on and (#g.flips >= CFG.guardFlips or math.abs(hullRate) > CFG.guardMaxRate) then
    g.on, g.quietSince, g.lockTgt = true, nil, S.cur
    g.repeats = (now - g.offAt < 30) and math.min(g.repeats + 1, 3) or 0
    stabScale = math.max(CFG.stabScaleMin, stabScale * 0.5)
    logEvent(("GUARD ON: hull rocking (rate %+.0f deg/s, %d flips) -> turret locked to hull, release after %.0f s calm, hull lead x%.2f"):format(
      hullRate, #g.flips, CFG.guardRelease * 2 ^ g.repeats, stabScale))
  end
  if g.on then
    if math.abs(hullRate) < CFG.guardQuiet then
      g.quietSince = g.quietSince or now
      if now - g.quietSince > CFG.guardRelease * 2 ^ g.repeats then
        g.on, g.flips, g.lastSign, g.offAt = false, {}, 0, now
        logEvent("GUARD OFF: hull calm -> stabilizer on")
      end
    else
      g.quietSince = nil
    end
  end
  return g.on
end

local function modeLoop()
  while true do
    local okm, m = pcall(motor.getMode)
    if okm and m ~= nil then
      S.modeNow = m
      if m ~= true then
        pcall(motor.setMode, true)
        if S.cur then pcall(motor.setTarget, math.rad(S.cur)) end
        cmdRate, ref = 0, nil
        logEvent("motor was not in angle mode -> angle mode")
      end
    end
    sleep(1)
  end
end

local function approachRate(err, kp, maxRate, accel)
  local a = math.abs(err)
  local r = math.min(kp * a, math.sqrt(2 * (accel or CFG.maxAccel) * a), maxRate)
  return err > 0 and r or -r
end

-- tilted hull: the turret turns in the deck plane, so heading = hull + turret
-- is off. Hull-relative turret yaw that puts the barrel on world heading h
-- (planner units) at world elevation e
local function tiltYaw(h, e)
  local x, _, z = rotateByInverse(S.q, viewDir(h - CFG.aimYawOffset, -e))
  if x * x + z * z < 1e-6 then return nil end
  return math.deg(atan2(-x, z))
end

-- world elevation the barrel is going to: ballistic solution, else the gun now
local function aimElev()
  local b = S.bal
  if S.servo and b and b.elev and gnow() - b.at < 0.5 and not S.sightTgt then return b.elev end
  if S.gunAt and S.gunAimPitch and S.cur then
    local _, y = rotateBy(S.q, viewDir((S.cur - yawOffset) * CFG.yawSign, S.gunAimPitch))
    return math.deg(math.asin(clamp(y, -1, 1)))
  end
  return S.aimPitch and -S.aimPitch or 0
end

-- deg the barrel is turned off the target bearing so the vehicle's velocity
-- carries the shell onto it
local function yawLead()
  if S.sightTgt then return 0 end   -- the sight's target already has the shot solved
  local a = S.lasing and S.laseAim
  if a and gnow() - a.at < 0.5 then return a.yawLead end
  local b = S.bal
  return b and b.yawLead and gnow() - b.at < 0.5 and b.yawLead or 0
end

-- correction (deg) added to the level formula; 0 on a level hull
local function tiltCorr(h)
  if not (CFG.tiltAim and S.q and h) then return 0 end
  local q = S.q
  local upY = 1 - 2 * (q[1] * q[1] + q[3] * q[3])
  if upY > math.cos(math.rad(CFG.tiltMin)) then return 0 end
  local ry = tiltYaw(h, aimElev())
  if not ry then return 0 end
  return wrap180(ry - wrap180(h - S.hull))
end

-- Luacuit stab: world aim -> resistor ratio, n = MC yaw * 65536 + elevation, 16 bits each; ratio 1 = no command.
-- One table: CC counts the main chunk's locals into every function's limit of 200
local LS = { elev = nil, rate = 0 }   -- elev, rate: world elevation planner (deg, deg/s)
-- looking through a Modern Arsenal sight the barrel has to stay on the crosshair, as the sight's own drive does:
-- the planner limits (tuned for a free look from the chair) are lifted, the dead zone is gone, and the
-- elevation follows the look's rate too
LS.sight = { rate = 400, accel = 4000, kp = 20, stop = 0.02, elevRate = 200, elevAccel = 2000 }
LS.fast = false
function LS.pack(h, e)
  local iy = math.floor((h - CFG.aimYawOffset) % 360 / 360 * 65536 + 0.5) % 65536
  local ip = math.floor((clamp(e, -90, 90) / 180 + 0.5) * 65535 + 0.5)
  return (iy * 65536 + ip) / 2 ^ 31 - 1
end
function LS.send(r)
  if r == LS.sent then sleep(0.05); return end
  if pcall(stab.setRatio, r) then LS.sent = r else sleep(0.05) end
end
function LS.off()
  if stab and LS.sent ~= 1 then LS.send(1) end
end
-- lasing point, ballistic solution, else the look; starts from the barrel's elevation
function LS.plan(dt)
  local la, b, now = S.lasing and S.laseAim, S.bal, gnow()
  local want = (la and now - la.at < 0.5 and la.elev) or (b and b.elev and now - b.at < 0.5 and b.elev)
    or (S.ok and S.aimPitch and -S.aimPitch) or nil
  if S.sightTgt and S.sightPitch then want = -S.sightPitch end
  if not LS.elev and S.gunAt and S.gunAimPitch and S.cur and S.q then
    local _, y = rotateBy(S.q, viewDir((S.cur - yawOffset) * CFG.yawSign, S.gunAimPitch))
    LS.elev = math.deg(math.asin(clamp(y, -1, 1)))
  end
  LS.elev = LS.elev or want or 0
  want = want or LS.elev
  local sp = LS.fast and LS.sight
  local acc, kp, top = sp and sp.elevAccel or CFG.elevAccel, sp and sp.kp or CFG.rateKp, sp and sp.elevRate or CFG.elevRate
  local err, step = want - LS.elev, acc * dt
  local e = math.abs(err)
  local rate = math.min(kp * e, math.sqrt(2 * acc * e), top)
  rate = err < 0 and -rate or rate
  if sp and S.ok then   -- the look's own rate (elevation = -pitch)
    if S.sightTgt then
      rate = rate - (S.sightPitchRate or 0)
    elseif not (la and now - la.at < 0.5) and not (b and b.elev and now - b.at < 0.5) then
      rate = rate - (S.aimPitchRate or 0)
    end
  end
  LS.rate = LS.rate + clamp(rate - LS.rate, -step, step)
  LS.elev = LS.elev + LS.rate * dt
end

local function motorLoop()
  local last = gnow()
  while true do
    local now = gnow()
    S.loopDt = now - last
    local dt = clamp(now - last, 0.02, 0.3); last = now
    local lua = stab ~= nil and S.servo
    LS.fast = S.servo and inSight ~= nil and inSight() or false
    local sp = LS.fast and LS.sight
    if not lua then LS.elev, LS.rate = nil, 0 end
    if S.cur and S.hull and S.modeNow == true and not lua and guardCheck(now, S.hullRate or 0) then
      LS.off()
      pcall(motor.setTarget, math.rad(guard.lockTgt or S.cur))
      cmdRate, ref = 0, nil
      S.dbgTgt = guard.lockTgt
    elseif S.cur and S.hull and S.modeNow == true then
      local hullRate = S.hullRate or 0
      local hullNow  = S.hull + hullRate * CFG.hullPredict * clamp(now - (S.hullT or now), 0, 0.2)
      local corr     = tiltCorr(ref or wrap180(hullNow + (S.cur - yawOffset) * CFG.yawSign))
      local world    = wrap180(hullNow + (S.cur - yawOffset) * CFG.yawSign - corr)
      local want, err = 0, 0
      ref = ref or world

      if S.servo and S.aimYaw then
        local aimTarget = wrap180((S.sightTgt and S.sightYaw or S.aimYaw) + yawLead() + CFG.aimYawOffset)
        local aimErr = wrap180(aimTarget - ref)
        if math.abs(aimErr) > (sp and sp.stop or CFG.stopRadius) then
          want = approachRate(aimErr, sp and sp.kp or CFG.rateKp, sp and sp.rate or CFG.maxRate, sp and sp.accel or CFG.maxAccel)
        end
        want = want + (S.ok and ((S.sightTgt and S.sightYawRate or S.aimYawRate) or 0) * CFG.aimFF or 0)
        err = wrap180(aimTarget - world)
        S.dbgWTarget = aimTarget
      elseif not S.servo then
        want = S.manualRampSpd
        S.dbgWTarget = ref
      end
      local topRate = sp and sp.rate or CFG.maxRate
      want = clamp(want, -topRate, topRate)
      local step = (sp and sp.accel or CFG.maxAccel) * dt
      local cmdAcc = clamp(want - cmdRate, -step, step) / dt
      cmdRate = cmdRate + cmdAcc * dt
      ref = wrap180(ref + cmdRate * dt)

      local drift = wrap180(ref - world)
      if math.abs(drift) > CFG.maxLead then
        ref = wrap180(world + (drift > 0 and CFG.maxLead or -CFG.maxLead))
        drift = wrap180(ref - world)
      end

      local tgt
      if lua then
        -- the Luacuit holds this world aim every physics step; the lead covers the joint spring lag
        LS.plan(dt)
        LS.send(LS.pack(ref + cmdRate * dampLead, LS.elev + LS.rate * dampLead))
      else
        LS.off()
        local hullAhead = hullNow + hullRate * CFG.hullPredict * CFG.hullLead * stabScale
        tgt = yawOffset + wrap180(ref - hullAhead + corr) * CFG.yawSign
        tgt = wrap180(tgt + (cmdRate - hullRate * CFG.hullPredict * stabScale) * CFG.yawSign * dampLead)
        tgt = wrap180(tgt + cmdAcc * CFG.yawSign * accelLead)
        local ok = pcall(motor.setTarget, math.rad(tgt))
        if not ok then sleep(0.05) end
      end

      S.dbgTgt, S.dbgWorld, S.dbgErr, S.dbgRef, S.dbgDrift = tgt, world, err, ref, drift
      S.dbgCorr = corr
      S.dbgWorldRate = (S.mSpd or 0) * CFG.yawSign + hullRate
      S.dbgTgtWr = cmdRate
    else
      cmdRate, ref = 0, nil
      LS.off()
      sleep(0.05)
    end
  end
end

local function stateLoop()
  while true do
    stateLog(("%s %s%s aim=%+.1f t=%+.1f ref=%+.1f w=%+.1f e=%+.1f d=%+.2f cmd=%+.0f wr=%+.0f tgt=%+.1f cur=%+.1f spd=%+.0f hull=%+.1f hr=%+.0f hrp=%+.0f ff=%+.0f lr=%d/%d lp=%d tc=%+.1f hud=%s scope=%s look=%s raw=%+.1f/%+.1f in[%s] sgt=%s"):format(
      stamp(), S.servo and "A" or "M", S.ok and " " or "?",
      S.aimYaw or 0, S.dbgWTarget or 0, S.dbgRef or 0, S.dbgWorld or 0,
      S.dbgErr or 0, S.dbgDrift or 0,
      S.dbgTgtWr or 0, S.dbgWorldRate or 0, S.dbgTgt or 0, S.cur or 0, S.mSpd or 0,
      S.hull or 0, S.hullRate or 0, S.hullRatePose or 0,
      S.aimYawRate or 0,
      S.manualL or 0, S.manualR or 0, math.floor((S.loopDt or 0) * 1000 + 0.5), S.dbgCorr or 0,
      tostring(S.hudOn), tostring(S.scope), S.lookHull and "H" or "W",
      S.rawYaw or 0, S.rawPitch or 0, inputs(), tostring(S.sightTgt)) .. " " .. (S.balDbg or ""))
    sleep(CFG.stateLogPeriod)
  end
end

-- ===== BALLISTICS =====
local function eyePos()
  return S.px, S.py + (S.peye or CFG.hudEyeHeight), S.pz
end

local function gunPivot() return eyePos() end

-- ground under the tank: measured from the feet while the hull is level,
-- kept while it is tilted (climbing a block raises the feet, not the ground);
-- saved to a file, so a restart while tilted keeps the last level value
local function groundY()
  local q = S.q
  local level = not q or 1 - 2 * (q[1] * q[1] + q[3] * q[3]) > math.cos(math.rad(CFG.groundTilt))
  local now = gnow()
  if level then
    local g = S.py - CFG.groundBelowFeet
    if not S.groundY or math.abs(g - S.groundY) > CFG.groundJump then
      S.groundY = g
    else
      S.groundY = S.groundY + (g - S.groundY) * (1 - math.exp(-(now - S.groundAt) / CFG.groundSmooth))
    end
    if not S.groundSaved or math.abs(S.groundY - S.groundSaved) > 0.3 then
      S.groundSaved = S.groundY
      writeSide(NAMES.ground, ("%.2f"):format(S.groundY))
    end
  elseif not S.groundY then
    S.groundY = tonumber(readSide(NAMES.ground) or "") or S.py - CFG.groundBelowFeet
  end
  S.groundAt = now
  return S.groundY
end

local function turretRelYaw(cur)
  if not (cur and S.hull) then return nil end
  local world = S.hull + (cur - yawOffset) * CFG.yawSign
  return wrap180(world - CFG.aimYawOffset + (S.hull - CFG.hullYawOffset) * CFG.headingSign)
end

local function scopeDir()
  local tYaw = turretRelYaw(S.cur)
  if not tYaw then return nil end
  local p = CFG.scopeOnGun and S.gunAt and S.gunAimPitch or 0
  local x, y, z = viewDir(tYaw, p - CFG.scopePitch)
  if S.q then x, y, z = rotateBy(S.q, x, y, z) end
  return x, y, z
end

local function viewAngles()
  if S.scope then
    local x, y, z = scopeDir()
    if x then return math.deg(atan2(-x, z)), -math.deg(math.asin(clamp(y, -1, 1))) end
  end
  return S.aimYaw, S.aimPitch
end

-- the camera of whoever looks from the vehicle: chair, 3rd person or sight
local function camPos() return S.cx, S.cy, S.cz end


-- barrel direction in the world for hull-frame turret yaw tYaw and gun pitch (MC, + = down).
-- The gun computer sends its up vector taken with the barrel angle: the elevation is built on it, so a
-- hull that pitched since that radio message does not swing the barrel here.
local function gunWorldDir(tYaw, pitch)
  if not S.q then return viewDir(tYaw, pitch) end
  local fx, fy, fz = rotateBy(S.q, viewDir(tYaw, 0))
  local ux, uy, uz
  if S.gunUp then ux, uy, uz = S.gunUp[1], S.gunUp[2], S.gunUp[3] else ux, uy, uz = rotateBy(S.q, 0, 1, 0) end
  local d = fx * ux + fy * uy + fz * uz
  fx, fy, fz = norm(fx - d * ux, fy - d * uy, fz - d * uz)
  local a = math.rad(-pitch)
  local c, s = math.cos(a), math.sin(a)
  return fx * c + ux * s, fy * c + uy * s, fz * c + uz * s
end

-- camera centre: camUp over the gun pivot (hull frame), then camFwd along the barrel unless lineOnly
local function camOrigin(lineOnly)
  local px, py, pz = gunPivot()
  local ux, uy, uz = 0, CFG.camUp, 0
  if S.q then ux, uy, uz = rotateBy(S.q, 0, CFG.camUp, 0) end
  px, py, pz = px + ux, py + uy, pz + uz
  local tYaw = turretRelYaw(S.cur)
  if lineOnly or not (tYaw and S.gunAt and S.gunAimPitch) then return px, py, pz end
  local gx, gy, gz = gunWorldDir(tYaw, S.gunAimPitch)
  return px + gx * CFG.camFwd, py + gy * CFG.camFwd, pz + gz * CFG.camFwd
end

-- velocity the shell gets on top of v0 (blocks/tick, world): the gun body's speed at the muzzle
-- (cbc_aero_velocity_fix) = hull velocity + hull spin x lever + the turret slewing; the gun's own pitch
-- does not count
local function muzzleVel(mx, my, mz)
  local v = S.vel or { 0, 0, 0 }
  local x, y, z = 0, 0, 0
  if S.spin then
    local ex, ey, ez = eyePos()
    x, y, z = cross(S.spin[1], S.spin[2], S.spin[3], mx - ex, my - ey, mz - ez)
  end
  local tYaw = turretRelYaw(S.cur)
  if tYaw and S.q then
    local ax, ay, az = rotateBy(S.q, viewDir(tYaw, 0))
    local bx, by, bz = rotateBy(S.q, viewDir(turretRelYaw(S.cur + 1), 0))
    local k = S.curRate * CFG.barrelLength
    x, y, z = x + (bx - ax) * k, y + (by - ay) * k, z + (bz - az) * k
  end
  return { v[1] + x / 20, v[2] + y / 20, v[3] + z / 20 }
end

-- scope: the sight is fixed to the gun, so the range comes from where a shell fired now comes down
local function scopeImpact()
  local f = FC.fall()
  local tYaw = turretRelYaw(S.cur)
  if not (f and tYaw and S.gunAt and S.gunAimPitch) then return nil end
  if not f.p then return { at = gnow(), out = true, D = CFG.rangeMax, hd = CFG.rangeMax } end
  local gx, gy, gz = gunWorldDir(tYaw, S.gunAimPitch + S.trim)
  local ex, _, ez = eyePos()
  local px, py, pz = gunPivot()
  local r = { at = gnow(), v0 = f.speed, u = muzzleVel(px, py, pz), shell = S.gunShell, dir = { x = gx, y = gy, z = gz },
    tx = f.p.x, ty = f.p.y, tz = f.p.z, tof = f.ticks }
  local hn = math.sqrt((r.tx - ex) ^ 2 + (r.tz - ez) ^ 2)
  if hn < 1 then return nil end
  r.D, r.hd = hn, math.sqrt((r.tx - px) ^ 2 + (r.tz - pz) ^ 2)
  r.hx, r.hz = (r.tx - ex) / hn, (r.tz - ez) / hn
  r.elev = math.deg(math.asin(clamp(gy, -1, 1)))
  r.relPitch = S.gunAimPitch
  return r
end

-- distance along the look line (camera k, direction d) to its point that lies dist from the gun pivot
local function lookRange(kx, ky, kz, dx, dy, dz, dist)
  local gx, gy, gz = gunPivot()
  local wx, wy, wz = kx - gx, ky - gy, kz - gz
  local bb = dx * wx + dy * wy + dz * wz
  local disc = bb * bb - (wx * wx + wy * wy + wz * wz - dist * dist)
  return disc >= 0 and -bb + math.sqrt(disc) or dist
end

local function ballisticSolve()
  if S.lasing or not (S.ok and S.aimYaw and S.px) then return nil end
  if S.scope and CFG.scopeOnGun then return scopeImpact() end
  local dx, dy, dz = viewDir(viewAngles())
  local ex, ey, ez = eyePos()
  local kx, ky, kz = camPos()
  local D = CFG.rangeMax
  if dy < -1e-3 then D = math.min(D, (groundY() - ky) / dy) end
  local tx, ty, tz = kx + dx * D, ky + dy * D, kz + dz * D
  local P = S.range
  local lased = false
  if P and CFG.laseMode == "fixed" then
    local t = lookRange(kx, ky, kz, dx, dy, dz, P.dist)
    tx, ty, tz, lased = kx + dx * t, ky + dy * t, kz + dz * t, true
  elseif P then
    lased = P.lx * dx + P.ly * dy + P.lz * dz >= math.cos(math.rad(CFG.laseHold))
    if lased then tx, ty, tz = P[1], P[2], P[3] end
  end
  D = math.sqrt((tx - ex) ^ 2 + (tz - ez) ^ 2)
  if D < 1 then return nil end
  local eyeYaw = atan2(-(tx - kx), tz - kz)   -- the look's bearing: the camera is on the look line
  local px0, py0, pz0 = gunPivot()
  local u = muzzleVel(px0, py0, pz0)
  local r = { at = gnow(), D = D, u = u, shell = S.gunShell, lased = lased, tx = tx, ty = ty, tz = tz,
    hd = math.sqrt((tx - px0) ^ 2 + (tz - pz0) ^ 2) }
  -- the shell keeps the vehicle's velocity: aimed off by its drift over the last flight time
  local lead = S.bal and S.bal.tof or 0
  local a = FC.solve(tx - u[1] * lead, ty - u[2] * lead, tz - u[3] * lead)
  S.balWhy = not a and "gun not known: load it or fire once" or nil
  if not a then return nil end
  if HW.modAim and not inSight() and S.servo and a.ok then   -- the mod lays the gun on this point, every tick
    AIMAT.send(tx - u[1] * lead, ty - u[2] * lead, tz - u[3] * lead)
  end
  local d = a.dir
  local ah = math.sqrt(d.x * d.x + d.z * d.z)
  if not a.ok or ah < 1e-6 then r.out = true; return r end
  local hx, hz = d.x / ah, d.z / ah
  if not S.scope then
    r.yawLead = wrap180(math.deg(atan2(-hx, hz) - eyeYaw))
  end
  local th = atan2(d.y, ah) + math.rad(S.trim)
  local wx, wy, wz = hx * math.cos(th), math.sin(th), hz * math.cos(th)
  if S.q then
    local _, vy = rotateByInverse(S.q, wx, wy, wz)
    r.relPitch = -math.deg(math.asin(clamp(vy, -1, 1)))
  else
    r.relPitch = -math.deg(th)
  end
  r.elev, r.tof, r.hx, r.hz, r.v0, r.dir = math.deg(th), a.ticks, hx, hz, a.speed, d
  S.balDbg = ("bal %s tgt=%.1f,%.2f,%.1f el=%+.2f t=%.1f v0=%.2f"):format(
    P and ((P.manual and "MAN" or "LASE") .. math.floor(P.dist + 0.5)) or "GND", tx, ty, tz, r.elev, a.ticks, a.speed)
  return r
end

local function ballisticLoop()
  if not CFG.ballistic then
    while true do sleep(60) end
  end
  while true do
    local ok, r = pcall(ballisticSolve)
    if not (ok and r and r.dir and S.servo) or inSight() then AIMAT.release() end
    if ok then
      S.bal = r
    else
      S.bal = nil
      logEvent("BALLISTIC error: " .. tostring(r))
      sleep(2)
    end
    sleep(CFG.radioPeriod)
  end
end

-- a shell fired now along the barrel: the solved flight's mean pull (gravity and drag, from its launch, time and
-- landing point) applied from the barrel's direction; ends where it reaches the target's distance
local function flightPath(bal, gx, gy, gz)
  local ex, ey, ez = gunPivot()
  local L = CFG.barrelLength
  local mx, my, mz = ex + gx * L, ey + gy * L, ez + gz * L
  local pts, hit = { { mx, my, mz } }, nil
  local d, T, v, u = bal.dir, bal.tof, bal.v0, bal.u
  if not (d and T and T > 0 and bal.tx) then return pts, nil end
  local k = 2 / (T * T)
  local ax = k * (bal.tx - ex - d.x * L - (d.x * v + u[1]) * T)
  local ay = k * (bal.ty - ey - d.y * L - (d.y * v + u[2]) * T)
  local az = k * (bal.tz - ez - d.z * L - (d.z * v + u[3]) * T)
  local vx, vy, vz = gx * v + u[1], gy * v + u[2], gz * v + u[3]
  local n, lastH = CFG.hudArcSegments, 0
  for i = 1, 2 * n do
    local t = T * i / n
    local x, y, z = mx + (vx + ax * t / 2) * t, my + (vy + ay * t / 2) * t, mz + (vz + az * t / 2) * t
    local h = math.sqrt((x - mx) ^ 2 + (z - mz) ^ 2)
    if h >= bal.hd then
      local p = pts[#pts]
      local f = (bal.hd - lastH) / math.max(h - lastH, 1e-9)
      hit = { p[1] + (x - p[1]) * f, p[2] + (y - p[2]) * f, p[3] + (z - p[3]) * f }
      pts[#pts + 1] = hit
      break
    end
    pts[#pts + 1] = { x, y, z }
    lastH = h
  end
  return pts, hit
end

-- ===== RADIO =====
local function radioLoop()
  while true do
    if S.ok and S.servo then
      local _, relPitch = relativeAim()
      local bal, msg = S.bal, nil
      local la = S.lasing and S.laseAim
      if la and gnow() - la.at < 0.5 then
        msg = { pitch = la.relPitch, elevW = la.elev, hx = la.hx, hz = la.hz }
      elseif bal and bal.relPitch and gnow() - bal.at < 0.5 then
        msg = { pitch = bal.relPitch, ballistic = true, elevW = bal.elev, hx = bal.hx, hz = bal.hz }
      elseif relPitch then
        local vx, _, vz = viewDir(S.aimYaw, 0)
        msg = { pitch = relPitch, elevW = -S.aimPitch, hx = vx, hz = vz }
      end
      if msg and S.q then msg.hu = { rotateBy(S.q, 0, 1, 0) } end
      if msg then msg.lua = LS.sent ~= nil and LS.sent ~= 1 end   -- 2_synaim leaves the pitch motor to the Luacuit
      if msg then rednet.broadcast(msg, NAMES.aim) end
    end
    sleep(CFG.radioPeriod)
  end
end

local function camRxLoop()
  while true do
    local _, msg = rednet.receive(NAMES.cam)
    if type(msg) == "table" and type(msg.dist) == "number" and type(msg.dir) == "table" and #msg.dir == 3 then
      local x, y, z = norm(msg.dir[1], msg.dir[2], msg.dir[3])
      S.cam = { dist = msg.dist, hit = msg.dist > 0 and msg.dist < (tonumber(msg.range) or math.huge) - 0.5,
        x = x, y = y, z = z, at = gnow() }
    end
  end
end

-- laser rangefinder: chair Space lases along the look with the cannon mount, the vehicle left out. The range
-- holds for any direction until the next lase ("fixed"); the knob (chair T / Y) moves it. Through the sight the
-- range is the sight channel's, as it shows it
local function laseLoop()
  local last = false
  while true do
    local on = CFG.laseSide ~= "" and redstone.getInput(CFG.laseSide)
    local sp = S.ok and LASER.sight()
    if sp then
      local gx, gy, gz = gunPivot()
      local dx, dy, dz = viewDir(viewAngles())
      S.range = { sp.x, sp.y, sp.z, lx = dx, ly = dy, lz = dz, sight = true,
        dist = math.sqrt((sp.x - gx) ^ 2 + (sp.y - gy) ^ 2 + (sp.z - gz) ^ 2) }
    elseif on and not last and S.ok then
      local p = LASER.lase()
      local dx, dy, dz = viewDir(viewAngles())
      if p then
        local gx, gy, gz = gunPivot()
        S.range = { p.x, p.y, p.z, lx = dx, ly = dy, lz = dz,
          dist = math.sqrt((p.x - gx) ^ 2 + (p.y - gy) ^ 2 + (p.z - gz) ^ 2) }
        S.laseBeam = { p.x, p.y, p.z, ok = true, at = gnow() }
        LASER.setSightRange(S.range.dist, true)
        logEvent(("LASE %d m"):format(math.floor(S.range.dist)))
      else
        S.laseBeam = nil
        logEvent("LASE nothing on the look line")
      end
    end
    last = on
    local now = gnow()
    local knob = S.gunAt and now - S.gunAt < 0.5 and S.rangeIn or 0
    if knob ~= 0 and S.aimYaw and not sp then
      local kx, ky, kz = camPos()
      local dx, dy, dz = viewDir(viewAngles())
      local dist = S.range and S.range.dist
      if not dist then
        local R = dy < -1e-3 and math.min(CFG.rangeMax, (groundY() - ky) / dy) or 100
        local gx, gy, gz = gunPivot()
        dist = math.sqrt((kx + dx * R - gx) ^ 2 + (ky + dy * R - gy) ^ 2 + (kz + dz * R - gz) ^ 2)
      end
      S.knobT = S.knobT or now
      dist = clamp(dist + knob * CFG.rangeRate * math.min(5, 1 + 4 * (now - S.knobT)) * clamp(now - (S.knobAt or now), 0, 0.2),
        10, CFG.rangeMax)
      local t = lookRange(kx, ky, kz, dx, dy, dz, dist)
      S.range = { kx + dx * t, ky + dy * t, kz + dz * t, lx = dx, ly = dy, lz = dz, dist = dist, manual = true }
      LASER.setSightRange(dist)
    else
      S.knobT = nil
    end
    S.knobAt = now
    sleep(0.05)
  end
end

local function gunRxLoop()
  while true do
    local _, msg = rednet.receive(NAMES.gun)
    if type(msg) == "table" and type(msg.aimPitch) == "number" then
      S.gunAimPitch, S.gunElev, S.gunAt = msg.aimPitch, msg.elev, gnow()
      S.gunUp = type(msg.up) == "table" and #msg.up == 3 and msg.up or nil
      S.gunLead = tonumber(msg.lead) or 0
      S.gunShell = type(msg.shell) == "string" and msg.shell or nil
      S.gunAmmo = type(msg.ammo) == "table" and msg.ammo or nil
      S.rangeIn = tonumber(msg.range) or 0
    end
  end
end

-- ===== COMPUTER SCREEN =====
local motorPID, motorBackend, motorCfgText = "?", nil, "?"
local jointP

local function render(lines)
  local targets = { term.current() }
  if mon then targets[2] = mon end
  for _, t in ipairs(targets) do
    local w, h = t.getSize()
    for i = 1, h do
      t.setCursorPos(1, i); t.clearLine()
      local s = lines[i]
      if s then t.write(s:sub(1, w)) end
    end
  end
end

local function screenLoop()
  while true do
    local on = S.servo
    local L = {}
    local sep = string.rep("-", 38)

    L[#L + 1] = "=== YAW STABILIZER ==="
    L[#L + 1] = ("Mode   : %-6s"):format(on and "AUTO" or "MANUAL")
    L[#L + 1] = ("Look   : %s  raw %+.0f/%+.0f"):format(
      S.lookHull and "HULL (follow)" or "WORLD (absol)", S.rawYaw or 0, S.rawPitch or 0)
    if guard.on then L[#L + 1] = "!! STAB LOCKED: hull rocking" end
    L[#L + 1] = sep
    L[#L + 1] = ("Hull   : %+7.2f"):format(S.hull or 0)
    L[#L + 1] = ("World  : %+7.2f -> %+7.2f"):format(S.dbgWorld or 0, S.dbgWTarget or 0)
    L[#L + 1] = ("Rate   : %+7.2f  tgt %+6.2f"):format(S.dbgWorldRate or 0, S.dbgTgtWr or 0)
    L[#L + 1] = ("Motor  : tgt %+7.2f cur %+7.2f"):format(S.dbgTgt or 0, S.cur or 0)
    if S.ok then
      local relYaw, relPitch = relativeAim()
      L[#L + 1] = ("Rel Aim: y%+6.2f p%+6.2f"):format(relYaw or 0, relPitch or 0)
    else
      L[#L + 1] = "Rel Aim: NO DATA"
    end
    local b = S.bal
    if not CFG.ballistic then
      L[#L + 1] = "Ballist: off"
    elseif not b then
      L[#L + 1] = "Ballist: " .. (S.balWhy or "no aim")
    elseif b.out then
      L[#L + 1] = ("Ballist: %dm OUT OF RANGE"):format(math.floor(b.D))
    else
      L[#L + 1] = ("Ballist: %dm el %+.2f t %.1fs"):format(math.floor(b.D), b.elev, b.tof / 20)
    end
    L[#L + 1] = sep
    L[#L + 1] = ("Redstone: %s (%s)"):format(CFG.redstoneSide, active() and "ON" or "OFF")
    L[#L + 1] = ("Man L/R : %s / %s"):format(CFG.manualLeftSide, CFG.manualRightSide)
    L[#L + 1] = ("View    : %s"):format(S.scope and "SCOPE" or CFG.view)
    L[#L + 1] = ("AR      : %s (%s, %s)  cal %s"):format(S.hudOn and "ON" or "OFF",
      CFG.hudSide == "" and "-" or CFG.hudSide, CFG.hudMode, S.calib and "on" or "off")
    L[#L + 1] = ("Motor   : %s  joint P/D %s"):format(tostring(motorSide), motorPID)
    L[#L + 1] = ("Backend : %s  clock x%.2f"):format(tostring(motorBackend), clockScale)
    L[#L + 1] = ("Modem   : %s"):format(modemSide)
    for _, s in ipairs(SIDES) do
      local pt = peripheral.getType(s)
      L[#L + 1] = ("%-7s : rs %2d  %s"):format(s, redstone.getAnalogInput(s) or 0, pt or "-")
    end
    L[#L + 1] = ("Trim    : %+.2f deg"):format(S.trim)
    L[#L + 1] = sep
    L[#L + 1] = "Q = quit   V = look hull/world"
    render(L)
    WATCH.mode = (on and "AUTO" or "MANUAL") .. (S.scope and "  SCOPE" or "") .. (guard.on and "  STAB LOCK" or "")
    WATCH.turret = S.cur and ("hull %+.1f  turret %+.1f"):format(S.hull or 0, S.cur) or "no motor " .. HW.yawMotor
    WATCH.range = not S.ok and "no look from " .. HW.gun .. " (sit in the chair)"
      or S.range and ("%s %d m"):format(S.range.sight and "sight" or S.range.manual and "knob" or "lased",
        math.floor(S.range.dist))
      or "ground under the look (Space: lase)"
    for _, l in ipairs(L) do
      if l:find("^Ballist: ") then WATCH.ballistic = l:sub(10) end
    end
    sleep(0.25)
  end
end

local function keyLoop()
  while true do
    local _, k = os.pullEvent("key")
    if k == keys.q then
      logEvent("Q"); return
    elseif k == keys.v then
      setLook(not S.lookHull, "key V")
    end
  end
end

-- ===== AR HUD =====
local COL = { white = 0xFFFFFFFF, green = 0xFF50FF50, yellow = 0xFFFFD040,
  red = 0xFFFF5050, dim = 0xA0FFFFFF, plate = 0x80000000, shade = 0xC0000000 }

local function hudStatic()
  ar.clear()
  ar.setLabel("Tank HUD")
  local r, n = CFG.hudSightRadius, 32
  local function pt(i)
    local a = 2 * math.pi * i / n
    return math.floor(math.cos(a) * r + 0.5), math.floor(math.sin(a) * r + 0.5)
  end
  for i = 1, n do
    local x1, y1 = pt(i - 1)
    local x2, y2 = pt(i)
    ar.drawLine2D("ch" .. i, COL.white, 1, x1, y1, x2, y2)
    ar.setAnchor("ch" .. i, 0.5, 0.5)
  end
end

local function rotLine(id, col, w, x1, y1, x2, y2, a, ax, ay)
  local c, s = math.cos(math.rad(a)), math.sin(math.rad(a))
  local function r(x, y)
    return math.floor(x * c - y * s + 0.5), math.floor(x * s + y * c + 0.5)
  end
  local p1x, p1y = r(x1, y1)
  local p2x, p2y = r(x2, y2)
  ar.drawLine2D(id, col, w, p1x, p1y, p2x, p2y)
  ar.setAnchor(id, ax, ay)
end

local function label3D(id, col, x, y, z, text)
  if not CFG.hudLabels then return end
  local ex, ey, ez = camPos()
  local d = math.sqrt((x - ex) ^ 2 + (y - ey) ^ 2 + (z - ez) ^ 2)
  local size = 0.04 * math.max(d, 2)
  ar.drawText3D(id, col, x, y + 4.5 * 0.03 * size, z, 0, viewAngles() or 0, size, text, false)
end

local function hudDebugLine(text)
  if fileSize(CFG.hudDebugFile) > CFG.eventLogMaxBytes * 4 then rotate(CFG.hudDebugFile) end
  local f = fs.open(CFG.hudDebugFile, "a")
  if f then f.writeLine(text); f.close() end
end

-- rangefinder beam: from the barrel to where the camera ray hits, live while lasing, then held on the result
local function hudBeam()
  local c = S.lasing and camRay()
  local b = S.laseBeam
  local ox, oy, oz = camOrigin()
  local x, y, z, col
  if c then
    local s = c.dist + 0.6
    x, y, z, col = ox + c.x * s, oy + c.y * s, oz + c.z * s, c.hit and CFG.laseBeamColor or COL.dim
  elseif b and gnow() - b.at < CFG.laseBeamHold then
    x, y, z, col = b[1], b[2], b[3], b.ok and COL.green or COL.red
  end
  if not x then
    for _, id in ipairs({ "beam", "beamA", "beamB", "beamT" }) do ar.delete(id) end
    return
  end
  ar.drawLine3D("beam", col, ox, oy, oz, x, y, z)
  local kx, ky, kz = camPos()
  local vx, vy, vz = norm(x - kx, y - ky, z - kz)
  local rx, ry, rz = norm(cross(vx, vy, vz, 0, 1, 0))
  local lx, ly, lz = cross(rx, ry, rz, vx, vy, vz)
  local s = math.sqrt((x - kx) ^ 2 + (y - ky) ^ 2 + (z - kz) ^ 2) * math.tan(math.rad(0.6))
  ar.drawLine3D("beamA", col, x - rx * s, y - ry * s, z - rz * s, x + rx * s, y + ry * s, z + rz * s)
  ar.drawLine3D("beamB", col, x - lx * s, y - ly * s, z - lz * s, x + lx * s, y + ly * s, z + lz * s)
  local d = math.sqrt((x - ox) ^ 2 + (y - oy) ^ 2 + (z - oz) ^ 2)
  local text = c and not c.hit and "--" or not c and not b.ok and "FAIL" or ("%d m"):format(math.floor(d + 0.5))
  label3D("beamT", col, x + rx * s * 1.5, y + ry * s * 1.5, z + rz * s * 1.5, text)
end

-- shell path from 8 blocks off the eye to the impact: nArc segments of hudArcWidth strokes and a zigzag
-- across them (seen from behind the path is a line up the screen, the zigzag shows its bends); -> segments drawn
local function hudArc(arc, ex, ez, kx, ky, kz)
  local nArc = CFG.hudArc and arc and CFG.hudArcSegments or 0
  if nArc > 0 then
    local first = 1
    while first < #arc and (arc[first][1] - ex) ^ 2 + (arc[first][3] - ez) ^ 2 < 64 do
      first = first + 1
    end
    local span = #arc - first
    nArc = math.min(nArc, span)   -- a short path (it ends at the impact) has fewer points than segments
    local w = CFG.hudArcWidth
    for i = 1, nArc do
      local p = arc[first + math.floor(span * (i - 1) / nArc)]
      local q = arc[first + math.floor(span * i / nArc)]
      local nx, ny, nz = norm(cross(q[1] - p[1], q[2] - p[2], q[3] - p[3],
        (p[1] + q[1]) / 2 - kx, (p[2] + q[2]) / 2 - ky, (p[3] + q[3]) / 2 - kz))
      for k = 1, w do
        local a = (k - (w + 1) / 2) * CFG.hudArcSpread
        ar.drawLine3D("arc" .. i .. ":" .. k, CFG.hudArcColor, p[1] + nx * a, p[2] + ny * a, p[3] + nz * a,
          q[1] + nx * a, q[2] + ny * a, q[3] + nz * a)
      end
      local e = (i % 2 * 2 - 1) * (w - 1) / 2 * CFG.hudArcSpread
      ar.drawLine3D("arc" .. i .. ":z", CFG.hudArcColor, p[1] - nx * e, p[2] - ny * e, p[3] - nz * e,
        q[1] + nx * e, q[2] + ny * e, q[3] + nz * e)
    end
  end
  return nArc
end

-- impact mark: two horizontal strokes from gap to rad either side of o, the shell line shows between them;
-- col nil = gun unknown, hidden
local function hudCross(col, o, u, rad, gap)
  for k, sg in ipairs({ -1, 1 }) do
    local id = "pl" .. k
    if col then
      local a, b = sg * gap, sg * rad
      ar.drawLine3D(id, col, o[1] + u[1] * a, o[2] + u[2] * a, o[3] + u[3] * a, o[1] + u[1] * b, o[2] + u[2] * b, o[3] + u[3] * b)
    else
      ar.delete(id)
    end
  end
  for k = 3, 6 do ar.delete("pl" .. k) end
end

local function hudFrame()
  local camYaw, camPitch = relativeAim()
  local tYaw = turretRelYaw(S.cur)
  if S.scope and tYaw then camYaw = tYaw end
  if not (camYaw and tYaw and S.px) then
    for i = 1, 6 do ar.delete("pl" .. i) end
    ar.drawText2D("st1", COL.red, 8, 8, "HUD: no data", false)
    ar.update()
    return
  end

  local gunOk = S.gunAt and gnow() - S.gunAt < CFG.hudGunTimeout
  local gPitch = gunOk and S.gunAimPitch + S.trim or camPitch

  local gx, gy, gz = gunWorldDir(tYaw, gPitch)
  local cx, cy, cz = viewDir(camYaw, camPitch + (gunOk and S.gunLead or 0))
  if S.q then cx, cy, cz = rotateBy(S.q, cx, cy, cz) end
  local ex, ey, ez = eyePos()
  local kx, ky, kz = camPos()

  -- while lasing the mark sits on the barrel line at the lased point, so it meets the circle
  local R, px, py, pz = CFG.hudRingDist, ex, ey, ez
  local la = S.lasing and S.laseAim
  if la then
    R = la.dist
    px, py, pz = gunPivot()
  end
  local ox, oy, oz = px + gx * R, py + gy * R, pz + gz * R
  local bal = S.bal
  if not (bal and gnow() - bal.at < 0.5) then bal = nil end
  local arc, hit = nil, nil
  local real = false
  if CFG.hudTrueFall then
    arc, hit = FC.flight(CFG.hudArcSegments)
    if arc then real, gunOk = true, true end
  end
  if not arc and bal and gunOk then arc, hit = flightPath(bal, gx, gy, gz) end
  if hit then ox, oy, oz = hit[1], hit[2], hit[3] end

  local ax, ay, az = ox - kx, oy - ky, oz - kz
  R = math.sqrt(ax * ax + ay * ay + az * az)
  ax, ay, az = ax / R, ay / R, az / R

  local off
  if hit then
    local vx, vy, vz = viewDir(viewAngles())
    off = math.deg(math.acos(clamp(ax * vx + ay * vy + az * vz, -1, 1)))
  else
    off = math.deg(math.acos(clamp(gx * cx + gy * cy + gz * cz, -1, 1)))
  end
  local col = COL.yellow
  if guard.on then col = COL.red
  elseif off <= CFG.hudOnTarget then col = COL.green end
  if not gunOk then col = COL.dim end

  local ux, uy, uz = norm(cross(ax, ay, az, 0, 1, 0))
  if ux == 0 and uy == 0 and uz == 0 then ux, uy, uz = 1, 0, 0 end
  local rad = math.min(R * math.tan(math.rad(CFG.hudRingSize)), CFG.hudCrossMax)

  local nArc = hudArc(arc, ex, ez, kx, ky, kz)
  for i = nArc + 1, CFG.hudArcSegments do
    for k = 1, CFG.hudArcWidth do ar.delete("arc" .. i .. ":" .. k) end
    ar.delete("arc" .. i .. ":z")
  end

  if CFG.hudDebug and gnow() - (S.hudDbgAt or 0) >= 1 then
    S.hudDbgAt = gnow()
    local _, hfy = 0, 0
    if S.q then _, hfy = rotateBy(S.q, 0, 0, 1) end
    hudDebugLine(("%s eye=%.2f,%.2f,%.2f hullY=%s camPos=%.2f,%.2f,%.2f raw=%.1f/%.1f cam=%.1f/%.1f tur=%.1f gun=%.1f lead=%.1f"
      .. " gElevW=%.2f cElevW=%.2f hullPitchW=%.2f ring=%.2f,%.2f,%.2f q=%s"):format(
      stamp(), ex, ey, ez, tostring(S.hullY), kx, ky, kz, S.aimYaw or 0, S.aimPitch or 0,
      camYaw, camPitch, tYaw, gPitch, S.gunLead or 0,
      math.deg(math.asin(clamp(gy, -1, 1))), math.deg(math.asin(clamp(cy, -1, 1))),
      math.deg(math.asin(clamp(hfy, -1, 1))), ox, oy, oz,
      S.q and ("%.3f,%.3f,%.3f,%.3f"):format(S.q[1], S.q[2], S.q[3], S.q[4]) or "nil"))
  end

  if S.calib then
    local vx, vy, vz = viewDir(viewAngles())
    local rx, ry, rz = norm(cross(vx, vy, vz, 0, 1, 0))
    local lx, ly, lz = cross(rx, ry, rz, vx, vy, vz)
    for i, d in ipairs({ 8, 32, 128 }) do
      local s = d * math.tan(math.rad(1))
      local qx, qy, qz = kx + vx * d, ky + vy * d, kz + vz * d
      ar.drawLine3D("cal" .. i .. "a", COL.red, qx - rx * s, qy - ry * s, qz - rz * s,
        qx + rx * s, qy + ry * s, qz + rz * s)
      ar.drawLine3D("cal" .. i .. "b", COL.red, qx - lx * s, qy - ly * s, qz - lz * s,
        qx + lx * s, qy + ly * s, qz + lz * s)
      label3D("cal" .. i .. "t", COL.red, qx + rx * s * 1.3, qy, qz + rz * s * 1.3, "cal " .. d)
    end
  else
    for i = 1, 3 do
      ar.delete("cal" .. i .. "a"); ar.delete("cal" .. i .. "b"); ar.delete("cal" .. i .. "t")
    end
  end
  hudBeam()

  hudCross(gunOk and col, { ox, oy, oz }, { ux, uy, uz }, rad, rad * 0.35)
  if gunOk then
    local cap = (arc and (bal or real)) and "HIT" or "GUN"
    label3D("ringT", col, ox + ux * rad * 1.3, oy + uy * rad * 1.3, oz + uz * rad * 1.3, cap)
  else
    ar.delete("ringT")
  end

  local front = turretRelYaw(yawOffset)
  local hullA = front + CFG.hudHullFront - camYaw
  local turA = tYaw - camYaw
  local AX, AY = 0.5, 0.86
  local hw, hl = 7, 12
  rotLine("hl1", COL.dim, 1, -hw, -hl, hw, -hl, hullA, AX, AY)
  rotLine("hl2", COL.dim, 1, hw, -hl, hw, hl, hullA, AX, AY)
  rotLine("hl3", COL.dim, 1, hw, hl, -hw, hl, hullA, AX, AY)
  rotLine("hl4", COL.dim, 1, -hw, hl, -hw, -hl, hullA, AX, AY)
  rotLine("hl5", COL.dim, 1, -3, -hl - 3, 3, -hl - 3, hullA, AX, AY)
  rotLine("tur", col, 2, 0, 0, 0, -18, turA, AX, AY)

  local TX, TY = CFG.hudTextX, CFG.hudTextY
  local legend = CFG.hudLegend and {
    { COL.white,  "O circle: where you look" },
    { col,        "+ cross: where the shell lands" },
    { CFG.hudArcColor, "| line: shell path (hidden = hit)" },
    S.calib and { COL.red, "x cal: must sit in the centre" } or nil,
  } or {}
  local LY = TY + (CFG.ballistic and 56 or 34) + 4
  ar.drawRect2D("plate", COL.plate, TX - 4, TY - 4, TX + 190, LY + #legend * 11)
  for i = 1, 6 do
    local l = legend[i]
    if l then ar.drawText2D("lg" .. i, l[1], TX, LY + (i - 1) * 11, l[2], false)
    else ar.delete("lg" .. i) end
  end
  local mode = (S.servo and "AUTO" or "MANUAL") .. (S.scope and "  SCOPE" or "") .. (S.lookHull and "" or "  ABS")
  if guard.on then mode = mode .. "  STAB LOCK" end
  ar.drawText2D("st1", guard.on and COL.red or COL.white, TX, TY, mode, false)
  ar.drawText2D("st2", COL.white, TX, TY + 11, gunOk
    and ("GUN %+5.1f  TUR %+6.1f"):format(S.gunElev or 0, wrap180(tYaw - front))
    or "GUN ?  (no radio from pitch)", false)
  ar.drawText2D("st3", col, TX, TY + 22, gunOk
    and ("OFF %4.1f"):format(off) or "restart 2_synaim", false)
  if CFG.ballistic then
    local b = S.bal
    local name = (S.gunShell or "?"):gsub("^.*:", "")
    local left = S.gunAmmo and S.gunShell and S.gunAmmo[S.gunShell]
    ar.drawText2D("st4", COL.white, TX, TY + 33, name .. (left and (" x%d"):format(left) or ""), false)
    local t5
    if not b then t5 = "BAL: " .. (S.balWhy or "no aim")
    elseif b.out then t5 = "OUT OF RANGE"
    else t5 = ("%+.1f deg  %.1fs"):format(b.elev, b.tof / 20) end
    ar.drawText2D("st5", b and b.out and COL.red or COL.white, TX, TY + 44, t5, false)
    -- range readout above the panel: LASE = rangefinder point, GND = ground plane
    local rt, rc = "RANGE ---", COL.white
    if S.lasing then rt, rc = "LASING...", COL.yellow
    elseif b and b.out then rt, rc = ("RANGE > %d m"):format(CFG.rangeMax), COL.red
    elseif b then rt, rc = ("RANGE %d m  %s"):format(math.floor(b.D + 0.5),
      b.lased and (S.range and S.range.manual and "MAN" or "LASE") or "GND"), b.lased and COL.green or COL.white end
    ar.drawRect2D("rngP", COL.plate, TX - 4, TY - 22, TX + 120, TY - 7)
    ar.drawText2D("rng", rc, TX, TY - 18, rt, false)
  end
  ar.update()
end

local function hudLoop()
  if not ar then
    while true do sleep(60) end
  end
  local shown = false
  while true do
    S.scope = scopeSw.read()
    S.hudOn = hudSw.read()
    local want = S.ok and S.hudOn
    if want and not shown then
      shown = pcall(hudStatic)
    elseif not want and shown then
      pcall(function() ar.clear(); ar.update() end)
      shown = false
    end
    if shown then
      local ok, e = pcall(hudFrame)
      if not ok then
        logEvent("HUD error: " .. tostring(e))
        sleep(2)
      end
    end
    sleep(CFG.hudPeriod)
  end
end

-- ===== START =====
do
  local okc, mc = false, nil
  if motor.getMotorConfig then okc, mc = pcall(motor.getMotorConfig) end
  local jp, jd
  if okc and type(mc) == "table" then
    motorBackend = mc.driveBackend and tostring(mc.driveBackend):lower()
    jp, jd = tonumber(mc.jointGainP), tonumber(mc.jointGainD)
    jointP = jp
    motorPID = ("%s/%s"):format(tostring(mc.jointGainP), tostring(mc.jointGainD))
    motorCfgText = ("backend=%s joint=%s counter=%s autoLock=%s"):format(
      tostring(mc.driveBackend), motorPID, tostring(mc.shouldCounter),
      tostring(mc.autoLockEnabled))
  end
  if type(CFG.dampLead) == "number" then
    dampLead = CFG.dampLead
  elseif jp and jd and jp > 0 then
    dampLead = clamp(jd / jp + 0.025, 0, 0.5)
  else
    dampLead = 0.1
  end
  if type(CFG.accelLead) == "number" then
    accelLead = CFG.accelLead
  elseif jp and jp > 0 then
    accelLead = clamp(1 / jp, 0, 0.05)
  end
end
if motorBackend == "joint" and jointP and jointP > CFG.jointMaxP then
  -- a stiff joint makes the turret's reaction rock the hull on its tracks
  printError(("Yaw motor Joint Gain P=%s is too stiff: set P 36 / D 7.5 in the motor UI"):format(tostring(jointP)))
  logEvent(("WARN Joint Gain %s: hull will rock, set 36/7.5 in the motor UI"):format(motorPID))
end
if CFG.requireJoint and motorBackend ~= "joint" then
  printError(("Yaw motor backend is '%s', need 'joint'."):format(tostring(motorBackend)))
  print("Open the motor UI, set Drive Backend = joint, then run again.")
  print("(set requireJoint = false to skip this check)")
  return
end

do
  local okr, r = pcall(motor.getMotorRuntime)
  if okr and type(r) == "table" and type(r.currentAngleDegrees) == "number" then
    S.cur = r.currentAngleDegrees
  end
  pcall(motor.setMode, true)
  if S.cur then pcall(motor.setTarget, math.rad(S.cur)) end
  local okm, m = pcall(motor.getMode)
  S.modeNow = okm and m or nil
end
calibrateClock()
openStateLog()
dumpCFG()
logEvent(("START side=%s ANGLE mode=%s dampLead=%.3f clockScale=%.2f %s"):format(
  tostring(motorSide), tostring(S.modeNow), dampLead, clockScale, motorCfgText))
do
  local list = {}
  for _, n in ipairs(peripheral.getNames()) do
    list[#list + 1] = n .. "=" .. table.concat({ peripheral.getType(n) }, "/")
  end
  logEvent("PERIPH " .. table.concat(list, " ") .. "  | IN " .. inputs())
end


local ok, err = pcall(parallel.waitForAny,
  playerLoop, manualLoop, angleLoop, modeLoop, poseLoop, motionLoop,
  motorLoop, stateLoop, radioLoop, screenLoop, keyLoop, gunRxLoop, laseLoop, hudLoop,
  ballisticLoop)
if not ok then
  logEvent("FATAL: " .. tostring(err)); printError(err)
end
pcall(AIMAT.release)
if stab then pcall(stab.setRatio, 1) end
if S.cur then pcall(motor.setTarget, math.rad(S.cur)) end
if ar then pcall(function() ar.clear(); ar.update() end) end
if stateLogF then
  pcall(function()
    stateLogF.flush(); stateLogF.close()
  end)
end
end

-- ====================================================================================================
-- 2_synaim: gun elevation
-- ====================================================================================================
local function SYNAIM(_ENV)
-- 2_synaim.lua: gun elevation via Synaxis dynamic motor (servo)
-- Reads rednet "aim_<radio>" pitch from aim_hull.lua.
-- Auto-discovers PITCH motor (excludes hull_motor.txt side).
--
-- Calibration: edit pitch_synaxis_state.txt (single number, degrees)
-- or set CFG.pitchZero below. File overrides CFG if present.

-- ===== CONFIG =====
local CFG = {
  radio = "t72b3m",   -- tank radio name: same in 1_aim_hull.lua, different for every tank
  -- pitch
  pitchSign   = -1,
  motorSign   = 1,    -- +1 if a positive motor angle raises the barrel
  pitchOffset = 0,

  pitchOffset2Enable = false,
  pitchOffset2Amount = 10,
  pitchOffset2Side   = "bottom",
  pitchOffset2Invert = false,

  pitchZero = -0.8,

  minPitch = -15,
  maxPitch =  90,
  limitMargin = 1.0,

  -- drive
  maxSpeed = 30,
  maxAccel = 120,
  rateKp   = 4,
  snapEps  = 0.1,
  deadEps  = 0.05,
  clockScale = 1,   -- os.clock here counts game ticks

  timeout = 0.3,
  autoLoseTime = 1.0,

  -- stabilizer
  stab = true,
  stabLead = "auto",
  stabMaxTilt = 5,
  stabRateMin = 2,
  stabHold = 0.05,

  -- manual
  manualUpSide   = "left",
  manualDownSide = "right",
  manualDeadzone = 1,
  manualCurve = 2.5,
  manualMaxSpeed = 40,
  manualHold = 0.5,
  manualFall = 0.3,

  -- range knob for 1_aim_hull (chair Roll: T farther on top, Y nearer on front)
  rangeUpSide   = "top",
  rangeDownSide = "front",

  -- logs
  logJumps      = true,
  jumpThreshold = 5,

  monitorScale = 0.5,

  -- ammo rack
  rackMatch  = "ammo_rack",
  rackPeriod = 0.25,
  rackIgnore = { "cartridge", "powder_charge", "casing", "fuze" },
}

local STATE_FILE       = "pitch_synaxis_state.txt"
local SHELL_FILE       = "loaded_shell.txt"
local LOG_FILE         = "pitch_synaxis_log.txt"
local PROTOCOL         = "aim_" .. CFG.radio
local GUN_PROTOCOL     = "gun_" .. CFG.radio  -- barrel state for the hull computer's AR HUD
local MY_MOTOR_FILE    = "pitch_motor.txt"
local OTHER_MOTOR_FILE = "hull_motor.txt"
local CAM_PROTOCOL     = "cam_" .. CFG.radio  -- Synaxis camera ray for the hull computer


-- ============================================================
-- MOTOR DISCOVERY
-- ============================================================
local motorSide = HW.pitchMotor
local motor = busMotor(HW.pitchMotor)


local mon = peripheral.find("monitor")
if mon then
  pcall(mon.setTextScale, CFG.monitorScale)
  mon.setBackgroundColor(colors.black)
  mon.setTextColor(colors.white)
  mon.clear()
end

-- ============================================================
local function log(t)
  local f = fs.open(LOG_FILE, "a")
  if f then f.writeLine(("[%d] %s"):format(math.floor(os.clock()), t)); f.close() end
end
local function clamp(v, lo, hi) return math.max(lo, math.min(hi, v)) end

-- os.clock() runs faster than game time with sable-cc-tick-sync; the motor
-- works in game seconds, so drive rates use gnow().
local clockScale = 1
local function gnow() return os.clock() / clockScale end
local function calibrateClock()
  if CFG.clockScale and CFG.clockScale > 0 then
    clockScale = CFG.clockScale; return
  end
  local c0, e0 = os.clock(), os.epoch("utc")
  sleep(1)
  local real = (os.epoch("utc") - e0) / 1000
  if real > 0.2 then
    clockScale = math.max(0.5, math.min(4, (os.clock() - c0) / real))
  end
end

-- Permanent state log (like hull_state_log.txt), rotates to *_old.txt
local STATE_LOG = "pitch_state_log.txt"
local STATE_LOG_MAX = 100000
local stateF, stateBytes = nil, 0
local function openStateLog()
  if fs.exists(STATE_LOG) then stateBytes = fs.getSize(STATE_LOG) end
  stateF = fs.open(STATE_LOG, "a")
end
local function stateLog(line)
  if not stateF then return end
  if stateBytes > STATE_LOG_MAX then
    stateF.close()
    if fs.exists("pitch_state_log_old.txt") then fs.delete("pitch_state_log_old.txt") end
    fs.move(STATE_LOG, "pitch_state_log_old.txt")
    stateF, stateBytes = fs.open(STATE_LOG, "w"), 0
  end
  stateF.writeLine(line); stateF.flush()
  stateBytes = stateBytes + #line + 1
end

local luaAt = -10  -- last aim the hull sent through the Luacuit: it drives the pitch motor then

local function currentPitchOffset()
  local off = CFG.pitchOffset
  if CFG.pitchOffset2Enable then
    local sig = redstone.getInput(CFG.pitchOffset2Side)
    if CFG.pitchOffset2Invert then sig = not sig end
    if sig then off = off + CFG.pitchOffset2Amount end
  end
  return off
end

local pitchZero = CFG.pitchZero or 0
if fs.exists(STATE_FILE) then
  local f = fs.open(STATE_FILE, "r")
  pitchZero = tonumber(f.readAll()) or pitchZero
  f.close()
end

local viewPitch, lastMsg, received = nil, 0, 0
local ballisticIn = false  -- hull computer already solved the shell drop
local rack = { name = nil, counts = nil, loaded = nil, prev = nil } -- see AMMO RACK

-- Offset added to the view pitch. 0 when the hull computer sends a
-- ballistic solution (that pitch already includes the drop).
local function aimOffset()
  if ballisticIn then return 0 end
  return currentPitchOffset()
end
-- ============================================================
-- VERTICAL STABILIZER (world-frame elevation)
-- ============================================================
local atan2 = math.atan2 or math.atan
local SL = (sublevel and sublevel.isInPlotGrid and sublevel.isInPlotGrid()) and sublevel or nil
local pose = { u = nil, at = -10, w = { 0, 0, 0 } }  -- our up (world), angular vel (rad/s)
local world = { elev = nil, hx = 0, hz = 1, at = -10 }  -- target from aim_hull
local stabOk, tiltBadSince, tiltErr = false, nil, nil
local stabLead = 0.1
local refElev, refRate = nil, 0  -- planned world elevation (deg) and its rate

local function wrap180(a) return (a + 180) % 360 - 180 end

local function poseLoop()
  if not SL then while true do sleep(60) end end
  while true do
    local ok, p = pcall(SL.getLogicalPose)
    if ok and p and p.orientation then
      local o = p.orientation
      local x, y, z, w = o.v.x, o.v.y, o.v.z, o.a
      local n = math.sqrt(x * x + y * y + z * z + w * w)
      if n > 0.5 then
        x, y, z, w = x / n, y / n, z / n, w / n
        pose.u = { 2 * (x * y - w * z), 1 - 2 * (x * x + z * z), 2 * (y * z + w * x) }
        pose.at = os.clock()
      end
    else
      sleep(0.05)
    end
  end
end

local function angVelLoop()
  if not SL then while true do sleep(60) end end
  while true do
    local ok, av = pcall(SL.getAngularVelocity)
    if ok and type(av) == "table" and type(av.x) == "number" then
      local w = pose.w
      pose.w = { (w[1] + av.x) / 2, (w[2] + av.y) / 2, (w[3] + av.z) / 2 }
    else
      sleep(0.05)
    end
  end
end

-- our up vector predicted dt seconds ahead
local function upAhead(dt)
  local u, w = pose.u, pose.w
  local m = math.sqrt(w[1] * w[1] + w[2] * w[2] + w[3] * w[3])
  local db = math.rad(CFG.stabRateMin)
  local k = m > db and (m - db) / m or 0
  w = { w[1] * k, w[2] * k, w[3] * k }
  local x = u[1] + (w[2] * u[3] - w[3] * u[2]) * dt
  local y = u[2] + (w[3] * u[1] - w[1] * u[3]) * dt
  local z = u[3] + (w[1] * u[2] - w[2] * u[1]) * dt
  local n = math.sqrt(x * x + y * y + z * z)
  return { x / n, y / n, z / n }
end

-- the barrel aimed at world heading (hx, hz) and elevation e sits this far
-- above our deck: angle between the barrel and the deck plane (aim_hull turns
-- the turret so the barrel points along (hx, hz) even on a tilted hull)
local function relFromWorld(e, hx, hz, u)
  local r = math.rad(e)
  local d = hx * math.cos(r) * u[1] + math.sin(r) * u[2] + hz * math.cos(r) * u[3]
  return math.deg(math.asin(clamp(d, -1, 1)))
end

-- inverse: world elevation for deck angle phi toward (hx, hz)
local function worldFromRel(phi, hx, hz, u)
  local A, B = hx * u[1] + hz * u[3], u[2]
  local R = math.sqrt(A * A + B * B)
  if R < 1e-6 then return nil end
  local s = clamp(math.sin(math.rad(phi)) / R, -1, 1)
  return math.deg(atan2(B, A) - math.acos(s))
end

-- our up must match the hull's (computer on hull or turret, not on the gun)
local function checkTilt(hu)
  if not (pose.u and type(hu) == "table" and #hu == 3) then return end
  local dot = pose.u[1] * hu[1] + pose.u[2] * hu[2] + pose.u[3] * hu[3]
  tiltErr = math.deg(math.acos(clamp(dot, -1, 1)))
  if tiltErr <= CFG.stabMaxTilt then
    tiltBadSince = nil
    if not stabOk then stabOk = true; log(("stab on (tilt diff %.1f)"):format(tiltErr)) end
  else
    tiltBadSince = tiltBadSince or os.clock()
    if stabOk and os.clock() - tiltBadSince > 2 then
      stabOk = false; log(("stab off: tilt diff %.1f deg"):format(tiltErr))
    end
  end
end

local function stabActive()
  local now = os.clock()
  return CFG.stab and stabOk and world.elev ~= nil and pose.u ~= nil
    and now - world.at < CFG.timeout and now - pose.at < CFG.timeout
end

local curAngle, cmdAngle, targetAngle, lastSent, prevCur
local cmdRate = 0  -- planned barrel speed (deg/s)
local status, sentCount, holdsCount = "idle", 0, 0
local manualDir, manualSpd, manualL, manualR = 0, 0, 0, 0
local manualWant = 0  -- manual barrel speed request (deg/s, + = up)
local modeNow, modeErr, wantAuto = nil, nil, true

-- getMotorRuntime() (synaxis_patchpack) gives angle + speed + torque +
-- connected in one call; getAngleDegrees is an alias of the same angle.
local rt = {}  -- last runtime: speed (deg/s), torque, connected
local function readMotorDeg()
  local s = CFG.motorSign
  if motor.getMotorRuntime then
    local ok, r = pcall(motor.getMotorRuntime)
    if ok and type(r) == "table" and type(r.currentAngleDegrees) == "number" then
      rt.speed = type(r.currentSpeed) == "number" and math.deg(r.currentSpeed) * s or nil
      rt.torque, rt.connected = r.appliedTorque, r.connected
      return r.currentAngleDegrees * s
    end
  end
  if motor.getCurrentAngleDegrees then
    local ok, v = pcall(motor.getCurrentAngleDegrees)
    if ok and type(v) == "number" then return v * s end
  end
  local ok, v = pcall(motor.getAngleDegrees)
  if ok and type(v) == "number" then return v * s end
end

-- the held signal is jumpy (15 -> 8 -> 15 every 0.2 s): hold its peak so
-- the dips don't jerk the gun; release still stops at once
local manLevel, manLevelDir, manLevelT, manPeakT = 0, 0, nil, nil

local function readManualRaw()
  local u, d = 0, 0
  if CFG.manualUpSide ~= "" then u = redstone.getAnalogInput(CFG.manualUpSide) or 0 end
  if CFG.manualDownSide ~= "" then d = redstone.getAnalogInput(CFG.manualDownSide) or 0 end
  if u <= CFG.manualDeadzone then u = 0 end
  if d <= CFG.manualDeadzone then d = 0 end
  if (u > 0 and d > 0) or (u == 0 and d == 0) then
    manLevelDir = 0
    return 0, 0, u, d
  end
  local dir = (u > 0) and 1 or -1
  local raw, now = math.max(u, d), gnow()
  if dir ~= manLevelDir or raw >= manLevel then
    manLevel, manPeakT = raw, now
  elseif now - manPeakT > CFG.manualHold then
    manLevel = manLevel + (raw - manLevel) * clamp((now - manLevelT) / CFG.manualFall, 0, 1)
  end
  manLevelDir, manLevelT = dir, now
  local spd = clamp((manLevel/15)^CFG.manualCurve, 0, 1)
  return dir, spd, u, d
end

-- The motor always stays in servo (angle) mode; auto and manual only move
-- the planned angle differently, so switching between them never jumps.
local switching = false  -- driveLoop must not send angles mid mode change
local function enterServo()
  switching = true
  local ok = pcall(motor.setMode, true)
  if not ok then modeErr = "setMode failed"; switching = false; return false end
  local okm, m = pcall(motor.getMode)
  modeNow = okm and m or nil
  if modeNow == true then
    modeErr = nil
    local a = readMotorDeg(); if a then cmdAngle = a; lastSent = nil end
    cmdRate, targetAngle = 0, nil
  else
    modeErr = "mode did not change"
  end
  switching = false
  return modeNow == true
end

-- Gun limits (minPitch..maxPitch) as motor angles near angle a
local function limitsNear(a)
  local rel = (a - pitchZero + 180) % 360 - 180
  return a + (CFG.minPitch + CFG.limitMargin - rel),
         a + (CFG.maxPitch - CFG.limitMargin - rel)
end

local function stepAuto(dt)
  local a = readMotorDeg()
  if a then prevCur, curAngle = a, a end
  if not curAngle then status = "no motor data"; return end
  local offset = aimOffset()
  local wanted = viewPitch * CFG.pitchSign + offset
  local wantRel = clamp(wanted, CFG.minPitch + CFG.limitMargin,
                        CFG.maxPitch - CFG.limitMargin)
  -- The motor angle counts whole turns (gun may have spun before):
  -- aim at the nearest equivalent angle instead of unwinding turns.
  local curRel = (curAngle - pitchZero + 180) % 360 - 180
  targetAngle = curAngle + ((wantRel - curRel + 180) % 360 - 180)
  if cmdAngle == nil then cmdAngle = curAngle end
  -- driveLoop moves the motor toward targetAngle
  status = (stabActive() and "STAB " or "")
    .. (cmdRate ~= 0 and "drive err %+.2f" or "hold  err %+.2f"):format(targetAngle - curAngle)
end

-- Drive loop (runs next to main): advances the planned angle and sends it
-- every tick. The joint motor is a stiff spring: big target steps (one per
-- slow main loop) made the gun jerk and rock the turret.
local function driveLoop()
  local tickS = function() return 0.05 * clockScale end  -- one game tick
  local last = gnow()
  while true do
    local now = gnow()
    local dt = clamp(now - last, 0.01, 0.3); last = now
    local auto = wantAuto and targetAngle
    if wantAuto and os.clock() - luaAt < CFG.timeout then
      -- follow the barrel so manual starts where the Luacuit left it
      cmdAngle, cmdRate, refElev, lastSent = curAngle or cmdAngle, 0, nil, nil
      status = "LUACUIT"
      sleep(tickS())
    elseif modeNow == true and not switching and cmdAngle then
      local step = CFG.maxAccel * dt
      if auto and stabActive() then
        -- Stabilizer: the planner moves the WORLD elevation; every tick it is
        -- turned into a deck angle with our own (predicted) tilt
        local u = pose.u
        if refElev == nil then
          refElev = worldFromRel(wrap180(cmdAngle - pitchZero), world.hx, world.hz, u) or world.elev
          refRate = 0
        end
        local err = world.elev - refElev
        if math.abs(err) < CFG.snapEps and math.abs(refRate) < step then
          refElev, refRate = world.elev, 0
        else
          local e = math.abs(err)
          local want = math.min(CFG.rateKp * e, math.sqrt(2 * CFG.maxAccel * e), CFG.maxSpeed)
          if err < 0 then want = -want end
          refRate = refRate + clamp(want - refRate, -step, step)
          refElev = refElev + refRate * dt
        end
        local phi = relFromWorld(refElev + refRate * stabLead, world.hx, world.hz, upAhead(stabLead))
        if phi then
          phi = clamp(phi, CFG.minPitch + CFG.limitMargin, CFG.maxPitch - CFG.limitMargin)
          local d = wrap180(phi - wrap180(cmdAngle - pitchZero))
          if refRate ~= 0 or math.abs(d) > CFG.stabHold then cmdAngle = cmdAngle + d end
        end
        cmdRate = refRate
      elseif auto then
        refElev = nil
        -- Planner: cmdAngle moves toward target at <= maxSpeed, speeds up and
        -- brakes at maxAccel (fastest rate that still stops on target).
        local err = targetAngle - cmdAngle
        if math.abs(err) < CFG.snapEps and math.abs(cmdRate) < step then
          cmdAngle, cmdRate = targetAngle, 0
        else
          local e = math.abs(err)
          local want = math.min(CFG.rateKp * e, math.sqrt(2 * CFG.maxAccel * e), CFG.maxSpeed)
          if err < 0 then want = -want end
          cmdRate = cmdRate + clamp(want - cmdRate, -step, step)
          cmdAngle = cmdAngle + cmdRate * dt
        end
      else
        refElev = nil
        -- Manual: requested speed, same accel, brakes in time for the limits
        local lo, hi = limitsNear(cmdAngle)
        local want = manualWant
        if want > 0 then
          want = math.min(want, math.sqrt(2 * CFG.maxAccel * math.max(0, hi - cmdAngle)))
        elseif want < 0 then
          want = math.max(want, -math.sqrt(2 * CFG.maxAccel * math.max(0, cmdAngle - lo)))
        end
        cmdRate = cmdRate + clamp(want - cmdRate, -step, step)
        local prev = cmdAngle
        cmdAngle = cmdAngle + cmdRate * dt
        -- stop at a limit, but never pull a gun that is already outside
        if cmdRate > 0 and cmdAngle > hi then
          cmdAngle, cmdRate = math.max(hi, prev), 0
        elseif cmdRate < 0 and cmdAngle < lo then
          cmdAngle, cmdRate = math.min(lo, prev), 0
        end
      end
      if lastSent == nil or math.abs(cmdAngle - lastSent) > CFG.deadEps then
        local t0 = gnow()
        if pcall(motor.setTarget, math.rad(cmdAngle * CFG.motorSign)) then
          lastSent = cmdAngle; sentCount = sentCount + 1
        else
          status = "setTarget ERR"
        end
        -- setTarget may already have waited a tick (main-thread call)
        if gnow() - t0 < 0.04 then sleep(tickS()) end
      else
        holdsCount = holdsCount + 1
        sleep(tickS())
      end
    else
      sleep(tickS())
    end
  end
end

local function stepManual()
  local a = readMotorDeg(); if a then curAngle = a end
  if not curAngle then status = "no motor data"; return end
  -- driveLoop turns this into angle steps (same planner limits as auto)
  manualWant = manualDir * manualSpd * CFG.manualMaxSpeed
  targetAngle = nil
  status = ("MANUAL dir %+d  spd %.2f"):format(manualDir, manualSpd)
end

local switchModeLast, lastFreshAt = -10, 0
local function tick(dt)
  local age = os.clock() - lastMsg
  local fresh = viewPitch ~= nil and age < CFG.timeout
  if fresh then
    wantAuto = true; lastFreshAt = os.clock()
  elseif os.clock() - lastFreshAt > CFG.autoLoseTime then
    wantAuto = false
  end
  if viewPitch == nil then wantAuto = false end
  if modeNow ~= true then
    if os.clock() - switchModeLast > 0.5 then
      switchModeLast = os.clock()
      enterServo()
    end
    if modeNow ~= true then return end
  end
  if wantAuto then
    manualWant = 0
    stepAuto(dt)
  else
    local d, spd, u, r = readManualRaw()
    manualDir, manualSpd, manualL, manualR = d, spd, u, r
    stepManual()
  end
end

local function render(lines)
  local targets = { term.current() }
  if mon then targets[2] = mon end
  for _, t in ipairs(targets) do
    local w, h = t.getSize()
    for i = 1, h do
      t.setCursorPos(1, i); t.clearLine()
      local s = lines[i]
      if s then t.write(s:sub(1, w)) end
    end
  end
end

local function screen()
  local L = {}
  local sep = string.rep("-", 40)
  L[#L+1] = "=== PITCH (Synaxis servo) ==============="
  L[#L+1] = ("Mode   : %-6s   servo %s"):format(
    wantAuto and "AUTO" or "MANUAL",
    modeNow == true and "on" or modeNow == false and "off" or "?")
  L[#L+1] = ("Motor  : %-6s   radio %d"):format(tostring(motorSide or "?"), received)
  L[#L+1] = sep
  L[#L+1] = ("Cur    : %+8.2f deg"):format(curAngle or 0)
  L[#L+1] = ("Target : %+8.2f deg"):format(targetAngle or 0)
  L[#L+1] = ("Cmd    : %+8.2f deg"):format(lastSent or 0)
  L[#L+1] = ("View in: %+8.2f deg"):format(viewPitch or 0)
  L[#L+1] = ("Offset : %+8.2f deg  (base %+7.2f)%s"):format(
    aimOffset(), CFG.pitchOffset, ballisticIn and "  BALLISTIC" or "")
  L[#L+1] = ("Shell  : %s%s"):format(tostring(rack.loaded or "?"),
    rack.name and "" or "  (no rack)")
  L[#L+1] = sep
  L[#L+1] = ("Status : %s"):format(status)
  if not wantAuto then
    L[#L+1] = ("Manual : up=%2d down=%2d spd %.2f"):format(
      manualL or 0, manualR or 0, manualSpd or 0)
  end
  if modeErr then L[#L+1] = "Err    : " .. modeErr end
  L[#L+1] = ("Stab   : %s  lead %.2fs  tilt diff %s"):format(
    stabActive() and "ON" or (not SL and "no sublevel" or not stabOk and "off" or "idle"),
    stabLead, tiltErr and ("%.1f"):format(tiltErr) or "?")
  L[#L+1] = ("Zero   : %+8.2f deg  (file %s)"):format(
    pitchZero, fs.exists(STATE_FILE) and "yes" or "no")
  L[#L+1] = ("Sent %d   Holds %d"):format(sentCount, holdsCount)
  L[#L+1] = sep
  L[#L+1] = "Q = quit"
  render(L)
  WATCH.pitch = (wantAuto and "AUTO  " or "MANUAL  ") .. status
end

-- ============================================================
-- AMMO RACK: which shell is in the gun
-- ============================================================
if fs.exists(SHELL_FILE) then
  local f = fs.open(SHELL_FILE, "r")
  local s = f.readAll(); f.close()
  if s and s ~= "" then rack.loaded = s end
end

local function findRack()
  for _, n in ipairs(peripheral.getNames()) do
    local t = peripheral.getType(n) or ""
    if (n:find(CFG.rackMatch, 1, true) or t:find(CFG.rackMatch, 1, true))
        and peripheral.hasType(n, "inventory") then
      return n
    end
  end
end

local function isShell(name)
  for _, s in ipairs(CFG.rackIgnore or {}) do
    if name:find(s, 1, true) then return false end
  end
  return true
end

local function rackLoop()
  while true do
    rack.name = rack.name or findRack()
    local ok, items = false, nil
    if rack.name then ok, items = pcall(peripheral.call, rack.name, "list") end
    if ok and type(items) == "table" then
      local counts, kinds, only = {}, 0, nil
      for _, it in pairs(items) do
        if isShell(it.name) then
          if not counts[it.name] then kinds = kinds + 1; only = it.name end
          counts[it.name] = (counts[it.name] or 0) + it.count
        end
      end
      -- exactly one shell of one type taken out = it went into the gun;
      -- the loaded type coming back = it was only taken out, undo
      local best, changed, back = nil, 0, false
      if rack.counts then
        local seen = {}
        for name in pairs(rack.counts) do seen[name] = true end
        for name in pairs(counts) do seen[name] = true end
        for name in pairs(seen) do
          local d = (rack.counts[name] or 0) - (counts[name] or 0)
          if d ~= 0 then changed = changed + 1 end
          if d == 1 then best = name end
          if d < 0 and name == rack.loaded then back = true end
        end
      end
      if changed ~= 1 then best = nil end
      if back and rack.prev then best = rack.prev end
      if best and best ~= rack.loaded then
        rack.prev = rack.loaded
        rack.loaded = best
        local f = fs.open(SHELL_FILE, "w"); f.write(best); f.close()
        log("loaded " .. best .. (back and " (shell put back)" or ""))
      elseif not rack.loaded and kinds == 1 then
        rack.loaded = only
      end
      rack.counts = counts
    else
      rack.name = nil
    end
    sleep(CFG.rackPeriod)
  end
end

local function main()
  term.clear()
  log("start side=" .. tostring(motorSide) .. " offset=" .. CFG.pitchOffset)
  openStateLog()
  local pid = "?"
  local ok1, p = pcall(motor.getGainP)
  local ok2, i = pcall(motor.getGainI)
  local ok3, d = pcall(motor.getGainD)
  if ok1 and ok2 and ok3 then pid = ("%s/%s/%s"):format(tostring(p), tostring(i), tostring(d)) end
  local cfgText = "?"
  local jp, jd, backend
  if motor.getMotorConfig then
    local okc, mc = pcall(motor.getMotorConfig)
    if okc and type(mc) == "table" then
      local parts = {}
      for k, v in pairs(mc) do parts[#parts + 1] = k .. "=" .. tostring(v) end
      table.sort(parts)
      cfgText = table.concat(parts, " ")
      jp, jd = tonumber(mc.jointGainP), tonumber(mc.jointGainD)
      backend = mc.driveBackend and tostring(mc.driveBackend):lower()
    end
  end
  -- the joint spring lags by ~D/P; the tilt read is ~a tick old
  if type(CFG.stabLead) == "number" then
    stabLead = CFG.stabLead
  elseif backend == "joint" and jp and jd and jp > 0 then
    stabLead = clamp(jd / jp + 0.075, 0, 0.35)
  end
  log(("stab %s sublevel=%s lead=%.3f backend=%s joint=%s/%s"):format(
    tostring(CFG.stab), tostring(SL ~= nil), stabLead, tostring(backend), tostring(jp), tostring(jd)))
  local mods = {}
  for _, n in ipairs(peripheral.getNames()) do mods[#mods + 1] = n .. ":" .. tostring(peripheral.getType(n)) end
  stateLog(("# START %s side=%s pid=%s zero=%+.2f clock=%.1f periph=[%s]"):format(
    os.date("%H:%M:%S"), tostring(motorSide), pid, pitchZero, os.clock(), table.concat(mods, " ")))
  stateLog("# motorConfig " .. cfgText)
  local okm, m = pcall(motor.getMode); if okm then modeNow = m end
  local a = readMotorDeg(); if a then curAngle, cmdAngle, prevCur = a, a, a end
  calibrateClock()
  stateLog(("# clockScale %.2f"):format(clockScale))
  local last = gnow()
  local timer = os.startTimer(0.1)
  while true do
    local _, id = os.pullEvent("timer")
    if id == timer then
      local now = os.clock()
      local g = gnow()
      local dt = clamp(g - last, 0.01, 0.3); last = g
      tick(dt); screen()
      -- Real barrel angle for the HUD gun circle, in hull-frame view pitch
      -- (MC convention, + = down). lead = how far the barrel is meant to sit
      -- from the crosshair (stepAuto: elev = view * pitchSign + offset), so
      -- the HUD can tell "on target" while drawing the barrel where it is.
      -- up = our up vector at this angle: the hull pitches on bumps between
      -- messages, the HUD builds the barrel elevation on this one.
      if curAngle then
        local elev = (curAngle - pitchZero + 180) % 360 - 180
        rednet.broadcast({ elev = elev, aimPitch = elev * CFG.pitchSign, up = pose.u,
          lead = aimOffset() * CFG.pitchSign, range = ((CFG.rangeUpSide ~= "" and redstone.getAnalogInput(CFG.rangeUpSide)
            or 0) - (CFG.rangeDownSide ~= "" and redstone.getAnalogInput(CFG.rangeDownSide) or 0)) / 15,
          shell = rack.loaded, ammo = rack.counts }, GUN_PROTOCOL)
      end
      -- age = seconds since last radio msg, cur/tgt/cmd = motor angles (deg)
      -- elevW/ref = world elevation wanted/planned, gw = barrel world elevation now
      local gw = pose.u and curAngle and worldFromRel(wrap180(curAngle - pitchZero), world.hx, world.hz, pose.u)
      stateLog(("%s %8.2f %s servo=%s rx=%d age=%.2f view=%+.1f cur=%s tgt=%+.2f cmd=%+.2f spd=%s trq=%s conn=%s elevW=%+.2f ref=%+.2f gw=%s tilt=%s st=%s%s"):format(
        os.date("%H:%M:%S"), now, wantAuto and "A" or "M", tostring(modeNow),
        received, viewPitch and (now - lastMsg) or -1, viewPitch or 0,
        curAngle and ("%+.2f"):format(curAngle) or "nil",
        targetAngle or 0, lastSent or 0,
        rt.speed and ("%+.0f"):format(rt.speed) or "?",
        type(rt.torque) == "number" and ("%+.0f"):format(rt.torque) or "?",
        tostring(rt.connected), world.elev or 0, refElev or 0,
        gw and ("%+.2f"):format(gw) or "?", tiltErr and ("%.1f"):format(tiltErr) or "?",
        status, modeErr and (" ERR=" .. modeErr) or ""))
      timer = os.startTimer(0.1)
    end
  end
end

-- own loop: Q pressed while main waits on the motor would be lost
local function keyLoop()
  repeat local _, k = os.pullEvent("key") until k == keys.q
  log("Q")
end

-- own loop: main waits on motor calls and would drop messages meanwhile
local function radioLoop()
  while true do
    local _, p2, p3 = rednet.receive(PROTOCOL)
    if p3 == PROTOCOL and type(p2) == "table" and type(p2.pitch) == "number" then
      viewPitch = p2.pitch; lastMsg = os.clock(); received = received + 1
      if p2.lua == true then luaAt = lastMsg end
      ballisticIn = p2.ballistic == true
      if type(p2.elevW) == "number" and type(p2.hx) == "number" and type(p2.hz) == "number" then
        world.elev, world.hx, world.hz, world.at = p2.elevW + aimOffset(), p2.hx, p2.hz, os.clock()
        checkTilt(p2.hu)
      end
    end
  end
end

parallel.waitForAny(main, keyLoop, driveLoop, rackLoop, poseLoop, angVelLoop, radioLoop)
end

-- ====================================================================================================
-- 3_pump_mk2: fuel pump
-- ====================================================================================================
local function PUMP(_ENV)
local ENGINE_TYPES  = { "engine", "motor", "generator", "dynamo" } -- a peripheral type with one of these is an engine
local BATCH         = 1000  -- mB per transfer
local BALANCE_EVERY = 10    -- cycles (a cycle is at least one tick) between tank balancing
local isColor = term.isColor and term.isColor()
local colors = {
    title = isColor and colors.cyan or 1,
    error = isColor and colors.red or 1,
    success = isColor and colors.green or 1,
    wait = isColor and colors.yellow or 1,
    text = isColor and colors.white or 1,
    tanks = isColor and colors.lightGray or 1
}

term.clear()
term.setCursorPos(1, 1)
if isColor then term.setTextColor(colors.title) end
print("=== REDUNDANT FUEL PUMP ===")

-- mB in the peripheral: CC's fluid_storage has tanks(), other mods' own peripherals getFluid/getTanks
local function fluidAmount(name)
    local tank = peripheral.wrap(name)
    if not tank then return 0 end

    if tank.tanks then
        local ok, list = pcall(tank.tanks)
        if ok and type(list) == "table" then
            local total = 0
            for _, t in pairs(list) do total = total + (t.amount or 0) end
            return total
        end
    end
    if tank.getFluid then
        local ok, info = pcall(tank.getFluid)
        if ok and info and info.amount then return info.amount end
    end
    if tank.getTanks then
        local ok, info = pcall(tank.getTanks)
        if ok and type(info) == "table" and info.amount then return info.amount end
    end
    return 0
end

local function isFluidPeripheral(name)
    local p = peripheral.wrap(name)
    if not p then return false end
    return p.pushFluid ~= nil or p.pullFluid ~= nil
        or p.getFluid ~= nil or p.tanks ~= nil or p.getTanks ~= nil
end

local function isEngine(name)
    local types = { peripheral.getType(name) }
    for _, t in ipairs(types) do
        t = tostring(t):lower()
        for _, word in ipairs(ENGINE_TYPES) do
            if t:find(word, 1, true) then return true end
        end
    end
    return false
end

local function scanPeripherals()
    local tanks, engines = {}, {}
    for _, name in ipairs(peripheral.getNames()) do
        if isFluidPeripheral(name) then
            if isEngine(name) then
                engines[#engines + 1] = name
            else
                tanks[#tanks + 1] = name
            end
        end
    end
    return tanks, engines
end

-- A peripheral finds the target of pushFluid only among its own neighbours (sides, its wired modem,
-- Luacuit cables), so when the source cannot see the target, the target pulls instead
local function moveFluid(from, to, amount)
    local src, dst = peripheral.wrap(from), peripheral.wrap(to)
    local ok, moved = false, 0
    if src and src.pushFluid then ok, moved = pcall(src.pushFluid, to, amount) end
    if not ok and dst and dst.pullFluid then ok, moved = pcall(dst.pullFluid, from, amount) end
    return ok and moved or 0
end

-- Each fuller-than-average tank gives half the difference (up to BATCH) to the emptiest one
local function balanceTanks(tanks)
    if #tanks < 2 then return end

    local amounts, total = {}, 0
    for i, name in ipairs(tanks) do
        amounts[i] = fluidAmount(name)
        total = total + amounts[i]
    end
    local avg = math.floor(total / #tanks)

    for i, name in ipairs(tanks) do
        if amounts[i] > avg + 1 then
            local minIdx, minVal = nil, math.huge
            for j, amt in ipairs(amounts) do
                if j ~= i and amt < minVal then minIdx, minVal = j, amt end
            end
            local toTransfer = minIdx and math.min(math.floor((amounts[i] - minVal) / 2), BATCH) or 0
            if toTransfer > 0 then
                moveFluid(name, tanks[minIdx], toTransfer)
                amounts[i] = amounts[i] - toTransfer
                amounts[minIdx] = amounts[minIdx] + toTransfer
            end
        end
    end
end

-- Every engine takes from the first tank that gives it anything
local function pumpToEngines(tanks, engines)
    local transferred = 0
    for _, engName in ipairs(engines) do
        for _, tankName in ipairs(tanks) do
            local amount = moveFluid(tankName, engName, BATCH)
            if amount > 0 then
                transferred = transferred + amount
                break
            end
        end
    end
    return transferred
end

local function line(y, color, text)
    term.setCursorPos(1, y)
    if isColor then term.setTextColor(color) end
    term.clearLine()
    term.write(text)
end

local function amounts(names)
    local parts = {}
    for _, name in ipairs(names) do
        parts[#parts + 1] = string.format("%s: %d mB", name, fluidAmount(name))
    end
    return #parts > 0 and table.concat(parts, " | ") or "-"
end

local iteration = 0
while true do
    iteration = iteration + 1
    local tanks, engines = scanPeripherals()
    local transferred = pumpToEngines(tanks, engines)
    if iteration % BALANCE_EVERY == 0 then balanceTanks(tanks) end

    local status, color
    if #engines == 0 then
        status, color = "Error: No engine found!", colors.error
    elseif #tanks == 0 then
        status, color = "Error: No fuel source found!", colors.error
    elseif transferred > 0 then
        status, color = string.format("Pumping: +%d mB of fuel.", transferred), colors.success
    else
        status, color = "Status: Waiting / Engine is full.", colors.wait
    end

    line(2, color, status)
    line(3, colors.tanks, "Tanks:   " .. amounts(tanks))
    line(4, colors.tanks, "Engines: " .. amounts(engines))
    if isColor then term.setTextColor(colors.text) end
    WATCH.pump = status

    sleep(0.05)
end
end

-- ===== START =====
local function programEnv(own)
  for k, v in pairs(ENV) do
    if own[k] == nil then own[k] = v end
  end
  return setmetatable(own, { __index = _G })
end

-- the chair wires that went into the computers' sides
local function aimEnv()
  local E = ENV
  return programEnv({ rednet = E.RADIO, term = E.screen(), redstone = E.chairRedstone({
    bottom = function() return E.seated() or E.inSight() end,         -- AUTO
    back = function() return E.level(-E.chairAxis("lx")) end,         -- manual left
    top = function() return E.level(E.chairAxis("lx")) end,           -- manual right
    left = function() return true end,                                -- HUD on
    right = function() return E.thirdPerson() or E.inSight() end,     -- SCOPE (inverted): chair, first person
    front = function() return E.control("b2") == true end,            -- lase (Space)
  }) })
end

local function synaimEnv()
  local E = ENV
  return programEnv({ rednet = E.RADIO, term = E.screen(), redstone = E.chairRedstone({
    left = function() return E.level(-E.chairAxis("ry")) end,   -- manual up
    right = function() return E.level(E.chairAxis("ry")) end,   -- manual down
    top = function() return E.level(tonumber(E.control("rx")) or 0) end,     -- range knob farther (T)
    front = function() return E.level(-(tonumber(E.control("rx")) or 0)) end,  -- range knob nearer (Y)
  }) })
end

-- a program that stops or fails leaves the others running, as on its own computer
local function run(name, program, env)
  return function()
    local ok, err = pcall(program, env)
    ENV.WATCH[name] = ok and "stopped" or "error: " .. tostring(err)
    while true do ENV.sleep(60) end
  end
end

local function stepLoop()
  while true do
    ENV.STAB.step()
    os.queueEvent(ENV.STEP)
    sleep(0)
  end
end

local function watchLoop()
  while true do
    ENV.sightDbg()
    if debug and debug.watch then
      for k, v in pairs(ENV.WATCH) do debug.watch(k, tostring(v)) end
    end
    ENV.sleep(0)
  end
end

function define()
  defineInput.bool("tick")
  local reads = {
    [HW.chair] = { "lx", "rx", "ry", "b2", "f5" },
    [HW.gun] = { "gunner", "look_from", "look_dir", "muzzle", "axis", "lased", "point", "pivot", "speed",
      "t_aim", "t_time", "t_ok", "fall", "fall_time" },
    [HW.yawMotor] = { "angle", "speed" },
    [HW.pitchMotor] = { "angle", "speed" },
    [HW.sight] = { "station", "gaze", "rx", "b2" },
  }
  for _, n in ipairs(HW.sightPosts) do
    table.insert(reads[HW.sight], "s" .. n .. "_range")
    table.insert(reads[HW.sight], "s" .. n .. "_point")
    table.insert(reads[HW.sight], "s" .. n .. "_looked")
    table.insert(reads[HW.sight], "s" .. n .. "_barrel")
    table.insert(reads[HW.sight], "s" .. n .. "_target")
    table.insert(reads[HW.sight], "s" .. n .. "_drives")
    table.insert(reads[HW.sight], "s" .. n .. "_aiming")
  end
  for dev, ports in pairs(reads) do
    for _, port in ipairs(ports) do bus.subscribe(dev, port) end
  end
end

function main()
  string.format = ENV.format
  parallel.waitForAny(stepLoop, watchLoop, run("aim", AIM_HULL, aimEnv()), run("pitch", SYNAIM, synaimEnv()),
    run("pump", PUMP, programEnv({ term = ENV.screen() })))
end
