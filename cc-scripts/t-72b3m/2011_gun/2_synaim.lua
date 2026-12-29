-- 2_synaim.lua: gun elevation via Synaxis dynamic motor (servo)
-- Reads rednet "aim_<radio>" pitch from aim_hull.lua.
-- Auto-discovers PITCH motor (excludes hull_motor.txt side).
-- Key: Q = quit.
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
  clockScale = 0,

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
-- CAMERA RELAY
-- A second computer with this ID sits on the gun next to the Synaxis camera: there this file only
-- sends the camera ray. getYaw/getPitch are in the camera body's axes (forward = MC yaw/pitch formula),
-- so they are turned to the world with the body's pose; the ray starts 0.6 ahead of the camera centre.
-- collect().rayRange holds the distance (neoperipheral bug), so the range comes from rayRange().
-- ============================================================
local camera = peripheral.find("synaxis_camera")
if camera then
  local modem = peripheral.find("modem", function(_, m) return m.isWireless() end)
  assert(modem, "Wireless modem not found")
  rednet.open(peripheral.getName(modem))
  local sent, shown = 0, 0
  local timer = os.startTimer(0)
  while true do
    local ev, id = os.pullEvent()
    if ev == "key" and id == keys.q then break end
    if ev == "timer" and id == timer then
      local okp, p = pcall(sublevel.getLogicalPose)
      local okc, c = pcall(camera.collect)
      if okp and okc and p and c then
        local q = p.orientation
        local x, y, z, w = q.v.x, q.v.y, q.v.z, q.a
        local yaw, pitch = math.rad(c.yaw), math.rad(c.pitch)
        local vx, vy, vz = -math.sin(yaw) * math.cos(pitch), -math.sin(pitch), math.cos(yaw) * math.cos(pitch)
        local tx, ty, tz = 2 * (y * vz - z * vy), 2 * (z * vx - x * vz), 2 * (x * vy - y * vx)
        local dx = vx + w * tx + (y * tz - z * ty)
        local dy = vy + w * ty + (z * tx - x * tz)
        local dz = vz + w * tz + (x * ty - y * tx)
        rednet.broadcast({ dist = c.distance, range = camera.rayRange(), dir = { dx, dy, dz } }, CAM_PROTOCOL)
        sent = sent + 1
        if os.clock() - shown > 0.5 then
          shown = os.clock()
          term.clear(); term.setCursorPos(1, 1)
          print(("CAMERA RELAY  sent %d  (Q = quit)"):format(sent))
          print(("dist %.1f  local %.1f / %.1f"):format(c.distance, c.yaw, c.pitch))
          print(("dir %.3f %.3f %.3f"):format(dx, dy, dz))
        end
      end
      timer = os.startTimer(0.05)
    end
  end
  return
end

-- ============================================================
-- MOTOR DISCOVERY
-- ============================================================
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

local function listMotors()
  local out = {}
  for _, s in ipairs(peripheral.getNames()) do
    if peripheral.getType(s) == "synaxis_dynamic_motor" then out[#out+1] = s end
  end
  table.sort(out)
  return out
end

local function pickMotor()
  local mine = readSide(MY_MOTOR_FILE)
  if mine and peripheral.isPresent(mine)
     and peripheral.getType(mine) == "synaxis_dynamic_motor"
  then
    return mine
  end
  -- hull_motor.txt only exists if the yaw motor is on this same computer
  local taken = readSide(OTHER_MOTOR_FILE)
  for _, s in ipairs(listMotors()) do
    if s ~= taken then
      writeSide(MY_MOTOR_FILE, s)
      return s
    end
  end
  return nil
end

local motorSide = pickMotor()
assert(motorSide, "No free synaxis_dynamic_motor for PITCH")
local motor = peripheral.wrap(motorSide)
assert(motor and motor.getAngleDegrees, "Pitch motor not found")

local modem = peripheral.find("modem", function(_, m) return m.isWireless() end)
assert(modem, "Wireless modem not found")
rednet.open(peripheral.getName(modem))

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
local STATE_LOG_MAX = 200000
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
    local _, _, p2, p3 = os.pullEvent("rednet_message")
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

local ok, err = pcall(parallel.waitForAny, main, keyLoop, driveLoop, rackLoop, poseLoop, angVelLoop, radioLoop)
if not ok then printError(err) end
