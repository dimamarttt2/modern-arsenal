
-- 1_aim_hull.lua: turret stabilizer + AR HUD + ballistics for any gun
-- (big / dual / autocannon / heavy / rotary). One file, no other files needed.
-- Keys: Q = quit. See README.md

-- ===== GUN =====
local CFG = {
  gun = "big",
}

-- ===== GUNS =====
local GUNS = {
  big = { kind = "big", charges = 8, length = 7.5, muzzleDy = 0.45, elevTrim = 0.9 },
  -- caliber (m): Military Supplement cannon size, small 0.06, medium 0.08, large 0.125, giant 0.18
  dual = { kind = "dual", length = 7.5, muzzleDy = -1, elevTrim = 0, caliber = 0.08,
    shell = "cbcmoreshells:normal_he_shell" },
  auto = { kind = "auto", material = "steel", barrels = 4, muzzleDy = 0.2, elevTrim = 1.05,
    shell = "createbigcannons:ap_autocannon_round" },
  heavy = { kind = "heavy", material = "steel", barrels = 4, strong = true,
    muzzleDy = 0.2, elevTrim = 1.05, shell = "cbc_at:ha_apdsfs_item" },
  rotary = { kind = "rotary", material = "steel", barrels = 4,
    muzzleDy = 0.2, elevTrim = 1.05, shell = "createbigcannons:ap_autocannon_round" },
}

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
  groundBelowFeet = 0.73,
  velScale = 1,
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
  clockScale      = 0,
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
  gravScale       = 1,
  dragScale       = 1,
  rangeMax        = 500,
  balMinElev      = -20,
  balMaxElev      = 45,
  swingSmooth     = 0.5,    -- share of the old turret slew rate kept each reading

  -- HUD look
  hud             = true,
  hudPeriod       = 0.05,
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
  hudArcSegments  = 24,
  hudArcColor     = 0xFF40FFFF,
  hudArcWidth     = 3,      -- strokes across the shell line
  hudArcSpread    = 0.15,   -- m between strokes: a fixed size, thin without zoom, readable in zoom
  hudCrossMax     = 1.5,    -- m: impact mark arm length cap (keeps it small in zoom)
  hudDebugFile    = "hud_debug.txt",

  -- radio, logs
  radioPeriod     = 0.1,
  monitorScale    = 0.5,
  stateLogFile    = "hull_state_log.txt",
  stateLogPeriod  = 0.2,
  stateLogMaxBytes = 250000,
  eventLogMaxBytes = 32000,
}
for _, t in ipairs({ TANK, TUNE }) do
  for k, v in pairs(t) do
    if CFG[k] == nil then CFG[k] = v end
  end
end

do
  local g = GUNS[CFG.gun]
  if not g then error("CFG.gun = " .. tostring(CFG.gun) .. ": no such gun in GUNS", 0) end
  CFG.gunKind, CFG.gunMaterial, CFG.gunBarrels = g.kind or CFG.gun, g.material, g.barrels or 0
  CFG.strongCartridge, CFG.chargePower, CFG.gunCaliber = g.strong == true, g.charges or 8, g.caliber
  CFG.barrelLength, CFG.muzzleDy, CFG.elevTrim = g.length or 0, g.muzzleDy or 0, g.elevTrim or 0
  CFG.defaultShell = g.shell
end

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

local function pickMotor()
  local mine = readSide(NAMES.myMotor)
  if mine and peripheral.isPresent(mine)
      and peripheral.getType(mine) == "synaxis_dynamic_motor" then
    return mine
  end
  local taken = readSide(NAMES.otherMotor)
  local all = {}
  for _, s in ipairs(peripheral.getNames()) do
    if peripheral.getType(s) == "synaxis_dynamic_motor" then all[#all + 1] = s end
  end
  table.sort(all)
  for _, s in ipairs(all) do
    if s ~= taken then
      writeSide(NAMES.myMotor, s); return s
    end
  end
  return nil
end

local motorSide = pickMotor()
assert(motorSide, "No free synaxis_dynamic_motor for YAW")
local motor = peripheral.wrap(motorSide)

local det = peripheral.find("player_detector")
assert(det, "Player Detector not found")

local modem = peripheral.find("modem", function(_, m) return m.isWireless() end)
assert(modem, "Wireless modem not found")
local modemSide = peripheral.getName(modem)
rednet.open(modemSide)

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
local stab = CFG.luaStab and peripheral.find("synaxis_kinetic_resistor") or nil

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
      S.aimYawRate, S.aimYawAt = 0, 0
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
        S.aimYaw, S.aimPitch = yaw, pitch
        S.px, S.py, S.pz, S.peye = p.x, p.y, p.z, p.eyeHeight
        S.aimYawAt = nowT
        S.ok = true
      else
        S.ok = false; S.aimYawRate = 0; sleep(0.1)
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

local function approachRate(err, kp, maxRate)
  local a = math.abs(err)
  local r = math.min(kp * a, math.sqrt(2 * CFG.maxAccel * a), maxRate)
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
  if S.servo and b and b.elev and gnow() - b.at < 0.5 then return b.elev end
  if S.gunAt and S.gunAimPitch and S.cur then
    local _, y = rotateBy(S.q, viewDir((S.cur - yawOffset) * CFG.yawSign, S.gunAimPitch))
    return math.deg(math.asin(clamp(y, -1, 1)))
  end
  return S.aimPitch and -S.aimPitch or 0
end

-- deg the barrel is turned off the target bearing so the vehicle's velocity
-- carries the shell onto it
local function yawLead()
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
  if not LS.elev and S.gunAt and S.gunAimPitch and S.cur and S.q then
    local _, y = rotateBy(S.q, viewDir((S.cur - yawOffset) * CFG.yawSign, S.gunAimPitch))
    LS.elev = math.deg(math.asin(clamp(y, -1, 1)))
  end
  LS.elev = LS.elev or want or 0
  want = want or LS.elev
  local err, step = want - LS.elev, CFG.elevAccel * dt
  local e = math.abs(err)
  local rate = math.min(CFG.rateKp * e, math.sqrt(2 * CFG.elevAccel * e), CFG.elevRate)
  LS.rate = LS.rate + clamp((err < 0 and -rate or rate) - LS.rate, -step, step)
  LS.elev = LS.elev + LS.rate * dt
end

local function motorLoop()
  local last = gnow()
  while true do
    local now = gnow()
    S.loopDt = now - last
    local dt = clamp(now - last, 0.02, 0.3); last = now
    local lua = stab ~= nil and S.servo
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
        local aimTarget = wrap180(S.aimYaw + yawLead() + CFG.aimYawOffset)
        local aimErr = wrap180(aimTarget - ref)
        if math.abs(aimErr) > CFG.stopRadius then
          want = approachRate(aimErr, CFG.rateKp, CFG.maxRate)
        end
        want = want + (S.ok and (S.aimYawRate or 0) * CFG.aimFF or 0)
        err = wrap180(aimTarget - world)
        S.dbgWTarget = aimTarget
      elseif not S.servo then
        want = S.manualRampSpd
        S.dbgWTarget = ref
      end
      want = clamp(want, -CFG.maxRate, CFG.maxRate)
      local step = CFG.maxAccel * dt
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
    stateLog(("%s %s%s aim=%+.1f t=%+.1f ref=%+.1f w=%+.1f e=%+.1f d=%+.2f cmd=%+.0f wr=%+.0f tgt=%+.1f cur=%+.1f spd=%+.0f hull=%+.1f hr=%+.0f hrp=%+.0f ff=%+.0f lr=%d/%d lp=%d tc=%+.1f hud=%s scope=%s look=%s raw=%+.1f/%+.1f in[%s]"):format(
      stamp(), S.servo and "A" or "M", S.ok and " " or "?",
      S.aimYaw or 0, S.dbgWTarget or 0, S.dbgRef or 0, S.dbgWorld or 0,
      S.dbgErr or 0, S.dbgDrift or 0,
      S.dbgTgtWr or 0, S.dbgWorldRate or 0, S.dbgTgt or 0, S.cur or 0, S.mSpd or 0,
      S.hull or 0, S.hullRate or 0, S.hullRatePose or 0,
      S.aimYawRate or 0,
      S.manualL or 0, S.manualR or 0, math.floor((S.loopDt or 0) * 1000 + 0.5), S.dbgCorr or 0,
      tostring(S.hudOn), tostring(S.scope), S.lookHull and "H" or "W",
      S.rawYaw or 0, S.rawPitch or 0, inputs()) .. " " .. (S.balDbg or ""))
    sleep(CFG.stateLogPeriod)
  end
end

-- ===== BALLISTICS =====
local BAL_LIB = (function()
  -- Shell flight as cbc-realistic-ballistics 2.0.5 predicts it (no wind), tick by tick as CBC moves it:
  --   a = (0, g, 0) - v / |v| * min(k * mach(|v|) * |v|^2, |v| / 4)
  --   pos = pos + v + a / 2;  v = v + a
  -- Units: blocks (= metres) and ticks. Angles: radians, elevation + = up.
  local B = {}
  local SEA_Y, SCALE_H = 64, 8500

  local function lerp(a, b, t) return a + (b - a) * math.max(0, math.min(1, t)) end

  local function machMul(m)
    if m < 0.75 then return 1 end
    if m < 0.95 then return lerp(1, 1.65, (m - 0.75) / 0.2) end
    if m < 1.1 then return lerp(1.65, 2.05, (m - 0.95) / 0.15) end
    if m < 1.5 then return lerp(2.05, 1.45, (m - 1.1) / 0.4) end
    if m < 3 then return lerp(1.45, 1.1, (m - 1.5) / 1.5) end
    return 1.1
  end

  -- drag coefficient from the projectile id, as the mod matches its name
  function B.dragCoef(id)
    local p = (id or ""):gsub("^.*:", ""):lower()
    local function has(s) return p:find(s, 1, true) ~= nil end
    if has("trafficcone") then return 0.9 end
    if has("mortar") or has("grapeshot") then return 0.47 end
    if has("apfsds") or has("apds") then return 0.18 end
    if has("mediumcannon") then return (p:sub(1, 2) == "ap" or has("aphe")) and 0.22 or 0.25 end
    if has("apshot") or has("solidshot") then return 0.28 end
    if has("apshell") then return 0.22 end
    if has("autocannon") or has("machinegun") then return 0.2 end
    if has("shell") then return 0.25 end
    return 0.3
  end

  -- sh = { cd, d = calibre (m), mass = CBC durability mass }, y = world height of the shot:
  -- adds g (blocks/tick^2, - = down), k (drag per block) and the speed of sound (m/s)
  function B.air(sh, y, gravScale, dragScale)
    local T = 15 - math.max(0, y - SEA_Y) * 0.0065
    local rho = math.max(1e-9, math.min(3, 1.225 * math.exp(-(y - SEA_Y) / SCALE_H) * 288.15 / math.max(150, T + 273.15)))
    local A = math.pi * sh.d * sh.d / 4
    local m = math.max(0.1, 7800 * A * sh.d * 3 * 0.5 * math.sqrt(math.max(0.25, sh.mass) / 2))
    sh.g = -9.80665 / 400 * gravScale
    sh.k = 0.5 * rho * sh.cd * A / m * dragScale
    sh.sound = math.max(250, 331.3 + 0.606 * T)
    return sh
  end

  local function accel(sh, vx, vy, vz)
    local sp = math.sqrt(vx * vx + vy * vy + vz * vz)
    if sp < 1e-9 then return 0, sh.g, 0 end
    local k = math.min(sh.k * machMul(sp * 20 / sh.sound) * sp, 0.25)
    return -vx * k, -vy * k + sh.g, -vz * k
  end

  -- One tick in the vertical plane of the shot (s = horizontal distance).
  local function step2(sh, s, y, vs, vy)
    local as, ay = accel(sh, vs, vy, 0)
    return s + vs + as / 2, y + vy + ay / 2, vs + as, vy + ay
  end

  -- Height (relative to the muzzle) where a shell fired at elevation th with
  -- speed v0 crosses horizontal distance dx. Also returns the flight time
  -- (ticks, fractional). nil if it never gets that far.
  function B.heightAt(sh, v0, th, dx, maxTicks)
    local s, y = 0, 0
    local vs, vy = v0 * math.cos(th), v0 * math.sin(th)
    for t = 1, maxTicks or 400 do
      local ns, ny, nvs, nvy = step2(sh, s, y, vs, vy)
      if ns >= dx then
        local f = (dx - s) / math.max(ns - s, 1e-9)
        return y + (ny - y) * f, t - 1 + f
      end
      if nvs < 1e-4 then return nil end
      s, y, vs, vy = ns, ny, nvs, nvy
    end
    return nil
  end

  -- Low-arc elevation that hits a point dx away horizontally and dy above the
  -- muzzle. Returns th, flight ticks; nil if out of range for thMin..thMax.
  function B.solve(sh, v0, dx, dy, thMin, thMax, maxTicks)
    thMin, thMax = thMin or math.rad(-30), thMax or math.rad(45)
    local function f(th)
      local h, t = B.heightAt(sh, v0, th, dx, maxTicks)
      if not h then return nil end
      return h - dy, t
    end
    -- scan up from the lowest angle for the first crossing (low arc)
    local stepA = math.rad(2.5)
    local lo, flo = thMin, f(thMin)
    if flo and flo >= 0 then return thMin, select(2, f(thMin)) end
    local th = thMin
    while th < thMax do
      local nth = math.min(th + stepA, thMax)
      local fn = f(nth)
      if fn and fn >= 0 then
        local hi = nth
        for _ = 1, 30 do
          local mid = (lo + hi) / 2
          local fm = f(mid)
          if fm and fm >= 0 then hi = mid else lo = mid end
        end
        local _, t = f(hi)
        return hi, t
      end
      if fn then lo = nth end
      th = nth
    end
    return nil
  end

  -- 3D path from origin o (x, y, z) with velocity v (x, y, z): calls
  -- fn(t, x, y, z) every tick until fn returns false or maxTicks.
  function B.trace(sh, ox, oy, oz, vx, vy, vz, maxTicks, fn)
    local x, y, z = ox, oy, oz
    for t = 1, maxTicks do
      local ax, ay, az = accel(sh, vx, vy, vz)
      x, y, z = x + vx + ax / 2, y + vy + ay / 2, z + vz + az / 2
      vx, vy, vz = vx + ax, vy + ay, vz + az
      if fn(t, x, y, z) == false then return end
    end
  end

  return B
end)()

-- shell table
local SHELL_LIB = (function()
  -- Shells, from the mod jars (2026-11-24). mass = CBC durability mass (drag, default 2),
  -- add = extra charge power the shell adds (big cannon), dual = dual (magazine) cannon v0 (blocks/tick).
  -- Add your own: ["mod:item_id"] = { mass = 2, add = 0 },
  return {
    ["cbcmodernwarfare:ap_mediumshell"] = { mass = 5 },
    ["cbcmodernwarfare:apds_autocannon"] = { mass = 3.5 },
    ["cbcmodernwarfare:apds_mediumshell"] = { mass = 5 },
    ["cbcmodernwarfare:apds_shot"] = { mass = 8 },
    ["cbcmodernwarfare:apfsds_mediumshell"] = { mass = 6 },
    ["cbcmodernwarfare:aphe_mediumshell"] = { mass = 4 },
    ["cbcmodernwarfare:canister_autocannon"] = { mass = 1 },
    ["cbcmodernwarfare:canister_mediumshell"] = { mass = 1 },
    ["cbcmodernwarfare:he_autocannon"] = { mass = 1 },
    ["cbcmodernwarfare:he_mediumshell"] = { mass = 1 },
    ["cbcmodernwarfare:heap_mediumshell"] = { mass = 1 },
    ["cbcmodernwarfare:heap_shell"] = { mass = 2 },
    ["cbcmodernwarfare:hef_mediumshell"] = { mass = 1 },
    ["cbcmodernwarfare:hefrag_shell"] = { mass = 2 },
    ["cbcmodernwarfare:hvap_autocannon"] = { mass = 2.5 },
    ["cbcmodernwarfare:smoke_grenade"] = { mass = 0 },
    ["cbcmodernwarfare:smoke_mediumshell"] = { mass = 1 },
    ["cbcmoreshells:airdropped_shrapnel_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:airdropped_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:antiair_he_shell"] = { mass = 0.1, add = 2 },
    ["cbcmoreshells:antiair_machine_gun_bullet"] = { mass = 0.5 },
    ["cbcmoreshells:antiair_shrapnel_shell"] = { mass = 0.1, add = 2 },
    ["cbcmoreshells:ap_super_heavy_shot"] = { mass = 16.5 },
    ["cbcmoreshells:apbc_shell"] = { mass = 13 },
    ["cbcmoreshells:apbc_shot"] = { mass = 14 },
    ["cbcmoreshells:apfsds_shot"] = { mass = 14, add = 4 },
    ["cbcmoreshells:aphe_bomb"] = { mass = 24, add = 1 },
    ["cbcmoreshells:aphe_bouncing_bomb"] = { mass = 24, add = 1 },
    ["cbcmoreshells:aphe_cannon_rocket"] = { mass = 7.5 },
    ["cbcmoreshells:aphe_loitering_rocket"] = { mass = 14, add = 1 },
    ["cbcmoreshells:aphe_rocket"] = { mass = 14, add = 1 },
    ["cbcmoreshells:baguette_shot"] = { mass = 8 },
    ["cbcmoreshells:baked_apfsds_shot"] = { mass = 7, add = 4 },
    ["cbcmoreshells:ball"] = { dual = { v0 = 6 } },
    ["cbcmoreshells:beef_noodle"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:bubble_drink"] = { mass = 14, add = 1 },
    ["cbcmoreshells:cannon_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:deepwater_shrapnel_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:depth_charge"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:dual_aphe_rocket"] = { mass = 13.5, add = 1 },
    ["cbcmoreshells:dual_he_rocket"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:early_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:extended_antiair_he_shell"] = { mass = 0.1, dual = { v0 = 15 } },
    ["cbcmoreshells:extended_ap_shot"] = { mass = 8, dual = { v0 = 14 } },
    ["cbcmoreshells:extended_sap_shell"] = { dual = { v0 = 14 } },
    ["cbcmoreshells:gambler_medium_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:he_bomb"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:he_bouncing_bomb"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:he_cannon_rocket"] = { mass = 0.1 },
    ["cbcmoreshells:he_loitering_rocket"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:he_rocket"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:hesh_shell"] = { mass = 0.1 },
    ["cbcmoreshells:highspeed_long_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:highspeed_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:incendiary_he_shell"] = { mass = 0.1 },
    ["cbcmoreshells:inferior_he_shell"] = { mass = 0.1 },
    ["cbcmoreshells:light_high_speed_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:long_range_shrapnel_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:long_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:medium_range_deepwater_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:medium_range_deepwater_torpedo_typeb"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:medium_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:medium_range_torpedo_typeb"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:normal_antiair_he_shell"] = { mass = 0.1, dual = { v0 = 12 } },
    ["cbcmoreshells:normal_ap_shell"] = { mass = 6.5, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_ap_shot"] = { mass = 8.75, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_apbc_shell"] = { mass = 6.25, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_he_shell"] = { mass = 0.1, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_incendiary_he_shell"] = { mass = 0.1, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_sap_shell"] = { mass = 4.25, dual = { v0 = 10 } },
    ["cbcmoreshells:normal_sap_super_heavy_shell"] = { dual = { v0 = 8 } },
    ["cbcmoreshells:package_shell"] = { mass = 1 },
    ["cbcmoreshells:primary_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:racked_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reductive_highspeed_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reductive_long_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reductive_medium_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reinforced_long_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reinforced_medium_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reinforced_reductive_medium_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reinforced_reductive_short_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:reinforced_short_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:sap_shell"] = { mass = 7.5 },
    ["cbcmoreshells:sharpnel_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:shelless_ap_shot"] = { mass = 5, add = 6 },
    ["cbcmoreshells:shelless_he_shell"] = { mass = 0.1, add = 6 },
    ["cbcmoreshells:shelless_incendiary_he_shell"] = { mass = 0.1, add = 6 },
    ["cbcmoreshells:shelless_sap_shell"] = { mass = 5, add = 6 },
    ["cbcmoreshells:short_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:slow_long_range_torpedo"] = { mass = 0.1, add = 1 },
    ["cbcmoreshells:ultraspeed_torpedo"] = { mass = 0.1, add = 1 },
    ["createbigcannons:ap_autocannon"] = { mass = 2 },
    ["createbigcannons:ap_shell"] = { mass = 6 },
    ["createbigcannons:ap_shot"] = { mass = 8 },
    ["createbigcannons:drop_mortar_shell"] = { mass = 2, add = 2 },
    ["createbigcannons:flak_autocannon"] = { mass = 1 },
    ["createbigcannons:fluid_shell"] = { mass = 2 },
    ["createbigcannons:he_shell"] = { mass = 2 },
    ["createbigcannons:machine_gun_bullet"] = { mass = 0.5 },
    ["createbigcannons:mortar_stone"] = { mass = 4 },
    ["createbigcannons:shot"] = { mass = 3 },
    ["createbigcannons:shrapnel_shell"] = { mass = 2 },
    ["createbigcannons:smoke_shell"] = { mass = 2 },
    ["createbigcannons:traffic_cone"] = { mass = 30 },
  }
end)()

-- GUN DATA
local GUN_LIB = (function()
  -- Muzzle speed, drag data and range limit for each gun kind.
  -- Numbers are read from the mod jars.
  --   big     createbigcannons big cannon: v0 = chargePower + shell add
  --   dual    CBC Military Supplement dual cannon: v0 800 m/s (realistic ballistics) or the shell's dual v0
  --   auto    createbigcannons autocannon (also cbc_at / cbcmodernwarfare rounds)
  --   heavy   cbc_at heavy autocannon: auto materials, lifetime x3, strong cartridge x1.5
  --   rotary  cbcmodernwarfare rotary cannon: own materials, autocannon rounds
  local G = {}

  -- autocannon materials: v0 = base + per * min(barrels, maxInc) (blocks/tick),
  -- the round vanishes (flak bursts) after `life` ticks
  G.AUTO_MATERIALS = { -- createbigcannons, also the cbc_at heavy autocannon
    cast_iron = { base = 5.0, per = 2.0, maxInc = 2, life = 11, maxLen = 3 },
    bronze    = { base = 3.0, per = 1.5, maxInc = 3, life = 25, maxLen = 5 },
    steel     = { base = 3.0, per = 1.5, maxInc = 4, life = 60, maxLen = 7 },
  }
  G.ROTARY_MATERIALS = { -- cbcmodernwarfare (its nethersteel is registered under the
    -- id "steel", so after a reload a steel gun may get nethersteel numbers)
    bronze      = { base = 3.0, per = 1.5, maxInc = 2, life = 25, maxLen = 4 },
    steel       = { base = 3.0, per = 1.5, maxInc = 3, life = 60, maxLen = 5 },
    nethersteel = { base = 3.0, per = 1.5, maxInc = 4, life = 85, maxLen = 6 },
  }

  -- round item -> projectile
  local AUTO = {
    ["createbigcannons:ap_autocannon_round"]     = "createbigcannons:ap_autocannon",
    ["createbigcannons:flak_autocannon_round"]   = "createbigcannons:flak_autocannon",
    ["createbigcannons:machine_gun_round"]       = "createbigcannons:machine_gun_bullet",
    ["cbcmodernwarfare:apds_autocannon_round"]   = "cbcmodernwarfare:apds_autocannon",
    ["cbcmodernwarfare:he_autocannon_round"]     = "cbcmodernwarfare:he_autocannon",
    ["cbcmodernwarfare:hvap_autocannon_round"]   = "cbcmodernwarfare:hvap_autocannon",
    ["cbcmodernwarfare:canister_autocannon_round"] = "cbcmodernwarfare:canister_autocannon",
    ["cbc_at:apds_item"]   = "cbc_at:autocannon_apds",
    ["cbc_at:apdsfs_item"] = "cbc_at:autocannon_apdsfs",
    ["cbc_at:he_item"]     = "cbc_at:autocannon_he",
    ["cbc_at:hei_item"]    = "cbc_at:autocannon_hei",
  }
  -- the heavy cartridge item is the same for every round (the round is in its
  -- NBT), so the ammo rack can't tell them apart: set defaultShell
  local HEAVY = {
    ["cbc_at:ha_ap_item"]     = "cbc_at:ha_ap",
    ["cbc_at:ha_apds_item"]   = "cbc_at:ha_apds",
    ["cbc_at:ha_apdsfs_item"] = "cbc_at:ha_apdsfs",
    ["cbc_at:ha_he_item"]     = "cbc_at:ha_he",
    ["cbc_at:ha_hef_item"]    = "cbc_at:ha_hef",
    ["cbc_at:ha_heat_item"]   = "cbc_at:ha_heat",
    ["cbc_at:ha_smoke_item"]  = "cbc_at:ha_smoke",
  }

  -- dual cannon shells: shaolib max_distance (blocks)
  local DUAL_RANGE = {
    ["cbcmoreshells:ball"] = 750,
    ["cbcmoreshells:extended_antiair_he_shell"] = 500,
    ["cbcmoreshells:extended_ap_shot"] = 900,
    ["cbcmoreshells:extended_sap_shell"] = 900,
    ["cbcmoreshells:normal_antiair_he_shell"] = 400,
    ["cbcmoreshells:normal_sap_super_heavy_shell"] = 600,
  }

  G.KINDS = {
    big    = { default = "createbigcannons:ap_shell" },
    dual   = { default = "cbcmoreshells:normal_he_shell" },
    -- muzzle: where the shell appears, blocks past the last gun block counted
    -- from the breech centre (spawn = centre of block n+2 - 1.5, rotary + 0.75)
    auto   = { rounds = AUTO, mats = G.AUTO_MATERIALS, muzzle = 0.5,
      default = "createbigcannons:ap_autocannon_round" },
    heavy  = { rounds = HEAVY, mats = G.AUTO_MATERIALS, lifeMul = 3, muzzle = 0.5,
      default = "cbc_at:ha_ap_item" },
    rotary = { rounds = AUTO, mats = G.ROTARY_MATERIALS, muzzle = 2.75,
      default = "createbigcannons:ap_autocannon_round" },
  }

  local function roundKey(kind, id)
    if not id then return nil end
    if kind.rounds[id] then return kind.rounds[id] end
    for _, k in pairs(kind.rounds) do
      if k == id then return id end
    end
    return nil
  end

  -- calibre (m) the realistic-ballistics mod gives the projectile
  local CBC_BIG = { ap_shell = 1, ap_shot = 1, bag_of_grapeshot = 1, fluid_shell = 1, he_shell = 1, shot = 1,
    shrapnel_shell = 1, smoke_shell = 1, traffic_cone = 1 }
  local function military(id) return id:find("^cbcmoreshells:normal_") or id:find("^cbcmoreshells:extended_") end
  local function calibre(kindName, id, dualCal)
    if kindName == "heavy" then return 0.045 end
    if kindName == "auto" or kindName == "rotary" then return 0.02 end
    local ns, p = id:match("^(.-):(.*)$")
    if ns == "createbigcannons" and CBC_BIG[p] then return 0.875 end
    if ns == "createbigcannons" and (p == "drop_mortar_shell" or p == "mortar_stone") then return 0.12 end
    if ns == "cbcmodernwarfare" and p:find("medium", 1, true) then return 0.155 end
    if military(id) then return dualCal end
    return 0.8                                   -- CBC projectile hitbox
  end

  -- gun = { kind, material, barrels, strong, chargePower, caliber, default }
  -- returns sh {cd, d, mass, life, maxDist}, v0, guessed
  function G.model(gun, id, shells)
    local kindName = G.KINDS[gun.kind] and gun.kind or "big"
    local kind = G.KINDS[kindName]
    local guessed = false
    local def = gun.default or kind.default
    local function sh(pid, e, t)
      t = t or {}
      t.cd, t.d, t.mass = BAL_LIB.dragCoef(pid), calibre(kindName, pid, gun.caliber or 0.08), e and e.mass or 2
      return t
    end

    if kind.rounds then
      local key = roundKey(kind, id)
      if not key then key, guessed = roundKey(kind, def) or kind.rounds[kind.default], true end
      local m = kind.mats[gun.material] or kind.mats.steel
      local n = math.min(gun.barrels or 0, m.maxLen)
      local v0 = m.base + m.per * math.min(n, m.maxInc)
      if kindName == "heavy" and gun.strong then v0 = v0 * 1.5 end
      return sh(key, shells[key], { life = m.life * (kind.lifeMul or 1) }), v0, guessed
    end

    local e = id and shells[id]
    if kindName == "dual" then
      if not (e and e.dual) then
        id, guessed = def, true
        e = shells[def]
        if not (e and e.dual) then id, e = kind.default, shells[kind.default] end
      end
      -- the mod launches Military Supplement cannon shells at 800 m/s
      local v0 = military(id) and 40 or e.dual.v0
      return sh(id, e, { maxDist = DUAL_RANGE[id] or 750 }), v0, guessed
    end

    if not e then id, guessed = shells[def] and def or kind.default, true; e = shells[id] end
    return sh(id, e), (gun.chargePower or 8) + (e and e.add or 0), guessed
  end

  return G
end)()

local B, SHELLS, GUNLIB = nil, nil, nil
local GUN = { kind = CFG.gunKind, material = CFG.gunMaterial, barrels = CFG.gunBarrels,
  strong = CFG.strongCartridge, chargePower = CFG.chargePower, caliber = CFG.gunCaliber }

-- sh.guess = the shell in the gun is unknown/foreign, the default was used
local function shellModel(id)
  local sh, v0, guess = GUNLIB.model(GUN, id or CFG.defaultShell, SHELLS)
  B.air(sh, S.py or 64, CFG.gravScale, CFG.dragScale)
  sh.guess = guess
  return sh, v0 * CFG.velScale
end

local function eyePos()
  return S.px, S.py + (S.peye or CFG.hudEyeHeight), S.pz
end

-- gun pivot: muzzleDy up and gunBack toward the rear in the hull frame, so it tilts and turns with the hull
local function gunPivot()
  local ex, ey, ez = eyePos()
  if not S.q then return ex, ey + CFG.muzzleDy, ez end
  local ox, oy, oz = rotateBy(S.q, 0, CFG.muzzleDy, CFG.gunBack)
  return ex + ox, ey + oy, ez + oz
end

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

local function camPos()
  local ex, ey, ez = eyePos()
  if S.scope then
    local fx, fy, fz = viewDir(turretRelYaw(S.cur) or 0, 0)
    local ux, uy, uz = 0, 1, 0
    if S.q then
      fx, fy, fz = rotateBy(S.q, fx, fy, fz)
      ux, uy, uz = rotateBy(S.q, 0, 1, 0)
    end
    local rx, ry, rz = cross(fx, fy, fz, ux, uy, uz)
    -- on the gun: the camera swings with the barrel around the pivot axis
    local F, R, U = CFG.scopeFwd, CFG.scopeRight, CFG.scopeUp
    if CFG.scopeOnGun and S.gunAt and S.gunAimPitch then
      local P = CFG.scopePivot
      ex, ey, ez = ex + fx * P, ey + fy * P, ez + fz * P
      F = F - P
      local a = math.rad(-S.gunAimPitch)
      local c, s = math.cos(a), math.sin(a)
      fx, fy, fz, ux, uy, uz = fx * c + ux * s, fy * c + uy * s, fz * c + uz * s,
        ux * c - fx * s, uy * c - fy * s, uz * c - fz * s
    end
    return ex + fx * F + rx * R + ux * U, ey + fy * F + ry * R + uy * U, ez + fz * F + rz * R + uz * U
  end
  if CFG.view ~= "chair" then return ex, ey, ez end
  local base = math.max(CFG.chairBase, 4)
  local b, u = base * CFG.chairBack, base / 3 * CFG.chairUp
  local fx, fy, fz = viewDir(S.aimYaw, S.aimPitch)
  local ux, uy, uz = viewDir(S.aimYaw, S.aimPitch - 90)
  return ex - fx * b + ux * u, ey - fy * b + uy * u, ez - fz * b + uz * u
end

-- autocannon rounds vanish after sh.life ticks
local function maxTicks(v0, sh)
  local t = math.min(800, math.floor(CFG.rangeMax / math.max(v0, 0.5) * 3) + 40)
  return sh.life and math.min(t, sh.life) or t
end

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

-- scope: the sight is fixed to the gun, so the range comes from where the
-- shell really lands on the ground at the current gun angle
local function scopeImpact()
  local tYaw = turretRelYaw(S.cur)
  if not (tYaw and S.gunAt and S.gunAimPitch) then return nil end
  local gx, gy, gz = gunWorldDir(tYaw, S.gunAimPitch + S.trim)
  local ex, _, ez = eyePos()
  local px0, py0, pz0 = gunPivot()
  local L = CFG.barrelLength
  local mx, my, mz = px0 + gx * L, py0 + gy * L, pz0 + gz * L
  local ground = groundY()
  local sh, v0 = shellModel(S.gunShell)
  local u = muzzleVel(mx, my, mz)
  local r = { at = gnow(), v0 = v0, u = u, sh = sh, shell = S.gunShell or CFG.defaultShell }
  local px, py, pz = mx, my, mz
  B.trace(sh, mx, my, mz, gx * v0 + u[1], gy * v0 + u[2], gz * v0 + u[3], maxTicks(v0, sh), function(t, x, y, z)
    if y <= ground then
      local f = (py - ground) / math.max(py - y, 1e-9)
      r.tx, r.tz, r.tof = px + (x - px) * f, pz + (z - pz) * f, t - 1 + f
      return false
    end
    px, py, pz = x, y, z
    return (x - mx) ^ 2 + (z - mz) ^ 2 < (CFG.rangeMax * 1.2) ^ 2
  end)
  if not r.tx or (sh.maxDist and math.sqrt((r.tx - mx) ^ 2 + (r.tz - mz) ^ 2) > sh.maxDist) then
    r.out, r.D, r.hd = true, CFG.rangeMax, CFG.rangeMax
    return r
  end
  local hn = math.sqrt((r.tx - ex) ^ 2 + (r.tz - ez) ^ 2)
  if hn < 1 then return nil end
  r.D, r.hd = hn, math.sqrt((r.tx - mx) ^ 2 + (r.tz - mz) ^ 2)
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
  local eyeYaw = atan2(-(tx - ex), tz - ez)
  -- the barrel turns about the turret axis, not the eye: its bearing to the target differs (parallax)
  local L = CFG.barrelLength
  local px0, py0, pz0 = gunPivot()
  local hx, hz = tx - px0, tz - pz0
  local hn = math.sqrt(hx * hx + hz * hz)
  if hn < 1 then return nil end
  hx, hz = hx / hn, hz / hn
  local sh, v0 = shellModel(S.gunShell)
  local r = { at = gnow(), D = D, v0 = v0, sh = sh, shell = S.gunShell or CFG.defaultShell, lased = lased }
  -- the muzzle sits barrelLength along the RAISED barrel (flightPath starts there too):
  -- solve, move the muzzle to the found elevation, solve again
  local th, tof, ax, ay, az, ah = nil, nil, nil, nil, nil, nil
  local el = 0
  for _ = 1, 3 do
    local c = math.cos(el)
    local mx, my, mz = px0 + hx * L * c, py0 + math.sin(el) * L, pz0 + hz * L * c
    r.hd = math.sqrt((tx - mx) ^ 2 + (tz - mz) ^ 2)
    r.u = muzzleVel(mx, my, mz)
    if sh.maxDist and r.hd > sh.maxDist then r.out = true; return r end
    -- the shell flies off with v0 along the barrel + u: find the speed s on the
    -- path to the target whose barrel part (s * path - u) is exactly v0 long
    local s, u = v0, r.u
    for _ = 1, 5 do
      th, tof = B.solve(sh, s, r.hd, ty - my, math.rad(CFG.balMinElev),
        math.rad(CFG.balMaxElev), maxTicks(s, sh))
      if not th then r.out = true; return r end
      ax, ay, az = s * hx * math.cos(th) - u[1], s * math.sin(th) - u[2], s * hz * math.cos(th) - u[3]
      local miss = v0 - math.sqrt(ax * ax + ay * ay + az * az)
      if math.abs(miss) < 1e-3 then break end
      s = s + miss
    end
    ah = math.sqrt(ax * ax + az * az)
    if ah < 1e-6 then break end
    el = atan2(ay, ah)
  end
  if ah < 1e-6 then r.out = true; return r end
  local gxh, gzh = ax / ah, az / ah
  if not S.scope then
    r.yawLead = wrap180(math.deg(atan2(-gxh, gzh) - eyeYaw))
  end
  hx, hz = gxh, gzh
  th = atan2(ay, ah) + math.rad(S.trim)
  local wx, wy, wz = hx * math.cos(th), math.sin(th), hz * math.cos(th)
  if S.q then
    local _, vy = rotateByInverse(S.q, wx, wy, wz)
    r.relPitch = -math.deg(math.asin(clamp(vy, -1, 1)))
  else
    r.relPitch = -math.deg(th)
  end
  r.elev, r.tof, r.hx, r.hz = math.deg(th), tof, hx, hz
  S.balDbg = ("bal %s tgt=%.1f,%.2f,%.1f cam=%.1f,%.2f,%.1f look=%.2f eye=%.2f piv=%.2f el=%+.2f"):format(
    P and ((P.manual and "MAN" or "LASE") .. math.floor(P.dist + 0.5)) or "GND", tx, ty, tz, kx, ky, kz,
    -math.deg(math.asin(clamp(dy, -1, 1))), ey, py0, r.elev)
  return r
end

local function ballisticLoop()
  if not B then
    while true do sleep(60) end
  end
  while true do
    local ok, r = pcall(ballisticSolve)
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

local function flightPath(bal, gx, gy, gz)
  local ex, ey, ez = gunPivot()
  local L = CFG.barrelLength
  local mx, my, mz = ex + gx * L, ey + gy * L, ez + gz * L
  local pts, hit = { { mx, my, mz } }, nil
  local floor = groundY() - 40
  local v, u = bal.v0, bal.u
  local lastH = 0
  B.trace(bal.sh, mx, my, mz, gx * v + u[1], gy * v + u[2], gz * v + u[3], maxTicks(v, bal.sh), function(_, x, y, z)
    pts[#pts + 1] = { x, y, z }
    local h = math.sqrt((x - mx) ^ 2 + (z - mz) ^ 2)
    if not hit and h >= bal.hd then
      local p = pts[#pts - 1]
      local f = (bal.hd - lastH) / math.max(h - lastH, 1e-9)
      hit = { p[1] + (x - p[1]) * f, p[2] + (y - p[2]) * f, p[3] + (z - p[3]) * f }
    end
    lastH = h
    if hit then pts[#pts] = hit; return false end   -- the line ends where the shell lands
    return y > floor and h < CFG.rangeMax * 1.2
  end)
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

-- barrel straight at a world point (no gravity): turret lead off the look, hull-relative pitch
local function aimAt(qx, qy, qz)
  local px, py, pz = gunPivot()
  local ex, _, ez = eyePos()
  local hx, hz = qx - px, qz - pz
  local hn = math.sqrt(hx * hx + hz * hz)
  if hn < 1 then return nil end
  hx, hz = hx / hn, hz / hn
  local th = atan2(qy - py, hn) + math.rad(S.trim)
  local rel = -math.deg(th)
  if S.q then
    local _, vy = rotateByInverse(S.q, hx * math.cos(th), math.sin(th), hz * math.cos(th))
    rel = -math.deg(math.asin(clamp(vy, -1, 1)))
  end
  local lead = S.scope and 0 or wrap180(math.deg(atan2(-hx, hz) - atan2(-(qx - ex), qz - ez)))
  local dist = math.sqrt(hn * hn + (qy - py) ^ 2)
  return { at = gnow(), yawLead = lead, relPitch = rel, elev = math.deg(th), hx = hx, hz = hz, dist = dist }
end

-- laser rangefinder: aim the barrel at a point of the look line, measure, move the point to the
-- measured range, repeat until they agree; the hit goes to S.range
local function laseLoop()
  local last, L = false, nil
  local function finish(range, text)    -- a failed lase keeps the old range in "fixed"
    if range or CFG.laseMode ~= "fixed" then S.range = range end
    local p = range or (L and L.last)
    S.laseBeam = p and { p[1], p[2], p[3], ok = range ~= nil, at = gnow() } or nil
    S.lasing, S.laseAim, L = nil, nil, nil
    logEvent("LASE " .. text)
  end
  local function takeUnder()            -- the look point is out of the gun's sight: the face under it
    finish(L.under, ("%d m (%d shots, %.1f m under the look line: the face the gun sees)")
      :format(math.floor(L.under.dist), #L.tried, L.under.miss))
  end
  local function near(t, aim) return math.abs(t - aim) <= math.max(1.5, aim * 0.03) end   -- same range along the look
  local function queue(t, front)        -- a range along the look to aim at, unless tried or queued
    if not t or t < 2 or t > CFG.rangeMax then return end
    for _, x in ipairs(L.tried) do if near(t, x) then return end end
    for _, x in ipairs(L.guess) do if near(t, x) then return end end
    table.insert(L.guess, front and 1 or #L.guess + 1, t)
  end
  while true do
    local on = CFG.camAim and CFG.laseSide ~= "" and redstone.getInput(CFG.laseSide)
    if on and not last and S.aimYaw then
      local kx, ky, kz = camPos()
      local dx, dy, dz = viewDir(viewAngles())
      local R = CFG.rangeMax
      if dy < -1e-3 then R = math.min(R, (groundY() - ky) / dy) end
      L = { t0 = gnow(), aim = R, tried = {}, guess = {}, same = 0, k = { kx, ky, kz }, d = { dx, dy, dz } }
      S.lasing = true
    end
    last = on
    if L and not on then                 -- Space released: cancel, the old range stays
      finish(nil, "cancelled")
      S.laseBeam = nil
    end
    do                                   -- range knob: T farther, Y nearer
      local now = gnow()
      local knob = S.gunAt and now - S.gunAt < 0.5 and S.rangeIn or 0
      if knob ~= 0 and not L and S.aimYaw then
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
      else
        S.knobT = nil
      end
      S.knobAt = now
    end
    if L then
      local now = gnow()
      local k, d = L.k, L.d
      -- the barrel along the camera ray's line to the point, camPitch the other way (the ray sits that much off)
      local px, py, pz = camOrigin(true)
      local qx, qy, qz = k[1] + d[1] * L.aim - px, k[2] + d[2] * L.aim - py, k[3] + d[3] * L.aim - pz
      local hn = math.sqrt(qx * qx + qz * qz)
      local r, e = math.sqrt(hn * hn + qy * qy), atan2(qy, hn) - math.rad(CFG.camPitch)
      px, py, pz = gunPivot()
      local a = hn > 0 and aimAt(px + qx / hn * r * math.cos(e), py + r * math.sin(e), pz + qz / hn * r * math.cos(e))
        or nil
      S.laseAim = a
      local c = camRay()
      local ox, oy, oz = camOrigin()
      local el = a and math.rad(a.elev - S.trim + CFG.camPitch) or 0
      L.off = a and c and math.deg(math.acos(clamp(a.hx * math.cos(el) * c.x + math.sin(el) * c.y
        + a.hz * math.cos(el) * c.z, -1, 1))) or nil
      if L.off and L.off <= CFG.laseGate then
        L.on = L.on or now
      else
        L.on = nil
      end
      -- a ray taken while the barrel swings pairs an old range with a new direction: wait until it repeats
      local p = L.c
      if c ~= p then
        L.c = c
        L.same = c and p and math.abs(c.dist - p.dist) <= math.max(0.3, c.dist * 0.02)
          and c.x * p.x + c.y * p.y + c.z * p.z >= math.cos(math.rad(CFG.laseSteady)) and L.same + 1 or 0
      end
      local steady = L.same >= CFG.laseSamples
      local h, t, miss
      if steady then
        local s = c.dist + 0.6
        local hx, hy, hz = ox + c.x * s, oy + c.y * s, oz + c.z * s
        t = (hx - k[1]) * d[1] + (hy - k[2]) * d[2] + (hz - k[3]) * d[3]
        miss = math.sqrt((hx - k[1] - d[1] * t) ^ 2 + (hy - k[2] - d[2] * t) ^ 2 + (hz - k[3] - d[3] * t) ^ 2)
        local gx, gy, gz = gunPivot()
        h = { hx, hy, hz, lx = d[1], ly = d[2], lz = d[3],
          dist = math.sqrt((hx - gx) ^ 2 + (hy - gy) ^ 2 + (hz - gz) ^ 2) }
      end
      if steady and L.on and now - L.on >= CFG.laseSettle then
        L.tried[#L.tried + 1] = L.aim
        L.last, L.on, L.same = h, nil, 0
        logEvent(("LASE shot %d at %.0f m: ray %s, %.1f m along the look, %.1f m off it, %.2f m above the ground"):format(#L.tried,
          L.aim, c.hit and ("%.1f"):format(c.dist) or "-", t, miss, h[2] - groundY()))
        -- past where the look line goes underground the ray went through a gap: nothing you look at
        local tg = d[2] < -1e-3 and (groundY() - k[2]) / d[2] or math.huge
        local hit = c.hit and t <= tg + 2
        if c.hit and c.dist < CFG.laseMin then
          finish(nil, ("lens blocked: ray %.1f m"):format(c.dist))
        elseif hit and t > 2 and miss <= CFG.laseTol + t * 0.005 then
          -- the barrel ray met the look line on something: that is what you look at
          finish(h, ("%d m (%d shots, %.1f m off the look line)"):format(math.floor(h.dist), #L.tried, miss))
        elseif not hit and L.under then
          takeUnder()
        elseif c.hit and not L.under and t >= L.aim - 1.5 and t <= tg * 1.15 + 5
            and math.abs(h[2] - groundY()) <= CFG.laseGround then
          -- the ray landed on the ground at or just past the aimed point: the look line on the ground plane
          local gx, gy, gz = gunPivot()
          local x, y, z = k[1] + d[1] * tg, k[2] + d[2] * tg, k[3] + d[3] * tg
          finish({ x, y, z, lx = d[1], ly = d[2], lz = d[3],
            dist = math.sqrt((x - gx) ^ 2 + (y - gy) ^ 2 + (z - gz) ^ 2) },
            ("%d m (ground, %d shots, ray landed %.0f m along the look)"):format(math.floor(tg), #L.tried, t))
        else
          if hit and t > 2 and h[2] < k[2] + d[2] * t and miss <= CFG.laseUnder + t * 0.01 and not L.under then
            L.under, h.miss = h, miss
          end
          L.hit = L.hit or hit
          if hit then
            -- something else on the barrel line: aim at its range along the look (a face toward you), later
            -- at the look line through its height (ground and roofs)
            queue(t, true)
            queue(d[2] < -1e-3 and (h[2] - k[2]) / d[2])
          elseif #L.guess == 0 and not L.hit and L.aim / 2 >= CFG.laseFloor then
            queue(L.aim / 2)                 -- nothing hit yet: the target is nearer (never after a hit: barrel up)
          end
          L.aim = #L.tried < CFG.laseShots and table.remove(L.guess, 1)
          if not L.aim then
            if L.under then
              takeUnder()
            else
              finish(nil, "nothing on the look line")
            end
          end
        end
      end
      if L and now - L.t0 > CFG.laseTime and L.under then
        takeUnder()
      elseif L and now - L.t0 > CFG.laseTime then
        local why = L.off and c and a and ("camera ray %.1f deg off the point (camera elevation vs command %+.2f, bearing %+.2f)")
          :format(L.off, math.deg(math.asin(clamp(c.y, -1, 1))) - a.elev + S.trim,
            wrap180(math.deg(atan2(-c.x, c.z) - atan2(-a.hx, a.hz))))
          or (c and "no barrel command" or "no camera ray from the relay (2_synaim on the gun)")
        finish(nil, "timeout: " .. why)
      end
    end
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
    if not B then
      L[#L + 1] = "Ballist: off"
    elseif not b then
      L[#L + 1] = "Ballist: no aim"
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
  if bal and gunOk then arc, hit = flightPath(bal, gx, gy, gz) end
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
    local cap = (arc and bal) and "HIT" or "GUN"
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
  local LY = TY + (B and 56 or 34) + 4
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
  if B then
    local b = S.bal
    local name = ((b and b.shell) or S.gunShell or CFG.defaultShell):gsub("^.*:", "")
    local left = S.gunAmmo and S.gunShell and S.gunAmmo[S.gunShell]
    ar.drawText2D("st4", COL.white, TX, TY + 33, GUN.kind .. " " .. name
      .. (left and (" x%d"):format(left) or "") .. ((not S.gunShell or (b and b.sh.guess)) and " (default)" or ""), false)
    local t5
    if not b then t5 = "BAL: no aim"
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

if CFG.ballistic then
  B, SHELLS, GUNLIB = BAL_LIB, SHELL_LIB, GUN_LIB
  local kind = GUNLIB.KINDS[GUN.kind]
  if not kind then
    printError("unknown gunKind " .. tostring(GUN.kind) .. ", using big")
    GUN.kind, kind = "big", GUNLIB.KINDS.big
  end
  CFG.defaultShell = CFG.defaultShell or kind.default
  if kind.muzzle then CFG.barrelLength = (CFG.gunBarrels or 0) + kind.muzzle end
  GUN.default = CFG.defaultShell
  local sh, v0 = shellModel(nil)
  logEvent(("GUN %s %s x%d: v0 %.2f life %s muzzle %.2f (%s)"):format(GUN.kind,
    tostring(GUN.material), GUN.barrels or 0, v0, tostring(sh.life), CFG.barrelLength, CFG.defaultShell))
  if sh.guess then
    local msg = ("shell %s is not in the shell table for a %s gun: using its usual round"):format(
      CFG.defaultShell, GUN.kind)
    printError(msg); logEvent("WARN " .. msg); sleep(2)
  end
end

local ok, err = pcall(parallel.waitForAny,
  playerLoop, manualLoop, angleLoop, modeLoop, poseLoop, motionLoop,
  motorLoop, stateLoop, radioLoop, screenLoop, keyLoop, gunRxLoop, camRxLoop, laseLoop, hudLoop,
  ballisticLoop)
if not ok then
  logEvent("FATAL: " .. tostring(err)); printError(err)
end
if stab then pcall(stab.setRatio, 1) end
if S.cur then pcall(motor.setTarget, math.rad(S.cur)) end
if ar then pcall(function() ar.clear(); ar.update() end) end
if stateLogF then
  pcall(function()
    stateLogF.flush(); stateLogF.close()
  end)
end
