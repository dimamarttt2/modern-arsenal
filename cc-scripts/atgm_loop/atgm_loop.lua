-- A freshly launched ATGM flies a vertical loop and then dives onto the scouted target (Modern Arsenal 0.22+).
-- Launch roughly level, as usual (redstone on the launcher). The target comes from binoculars, either through a
-- cabled sight or binoculars linked to this Luacuit.

local CFG = {
  sight = "Sight",   -- Device Name of the sight, when none is cabled
  range = 128,       -- m, a launch this close to the Luacuit is taken
  straight = 40,     -- m, flown straight before the loop
  loopSpeed = 60,    -- m/s in the loop: its radius is about speed^2 / 98 (10 G), 37 m here
}

local sight = CFG.sight
local target                          -- last scouted point {x, y, z}
local m                               -- the missile being flown
local done = {}

local function watch(text) debug.watch("atgm", text) end

local function scout()
  for _, name in ipairs(peripheral.getNames()) do
    if peripheral.getType(name) == "modernarsenal_sight" then sight = name end
  end
  local p = fcs.locked(sight) or fcs.point(sight)
  if p then target = p return end
  local x, y, z = binoculars.target()
  if x then target = { x = x, y = y, z = z } end
end

local function length(x, y, z) return math.sqrt(x * x + y * y + z * z) end

local function fly()
  local pos, dir = fcs.steer(m.id, m.aim, m.speed)
  if not pos then
    m.silent = m.silent + 1
    if m.silent > 40 then m = nil end   -- hit or gone
    return
  end
  m.silent = 0
  if not m.from then
    local flat = length(dir.x, 0, dir.z)
    if flat < 0.1 then return end       -- launched straight up: no loop plane, leave it be
    m.from, m.hx, m.hz = pos, dir.x / flat, dir.z / flat
  end
  -- angle of the flight in the vertical plane of the launch
  local angle = math.atan2(dir.y, dir.x * m.hx + dir.z * m.hz)
  if m.phase == "straight" then
    m.aim = { x = pos.x + dir.x * 50, y = pos.y + dir.y * 50, z = pos.z + dir.z * 50 }
    if length(pos.x - m.from.x, pos.y - m.from.y, pos.z - m.from.z) >= CFG.straight then
      m.phase, m.last, m.turned = "loop", angle, 0
    end
  elseif m.phase == "loop" then
    local step = (angle - m.last + math.pi) % (2 * math.pi) - math.pi
    m.turned, m.last = m.turned + step, angle
    local a = angle + math.rad(60)      -- always ahead of the nose: the missile turns as hard as it can
    m.aim = { x = pos.x + 40 * math.cos(a) * m.hx, y = pos.y + 40 * math.sin(a), z = pos.z + 40 * math.cos(a) * m.hz }
    if m.turned >= math.rad(330) then m.phase = "attack" end
  else
    if not target then m = nil return end   -- nothing scouted: hand it back to its own guidance
    m.aim, m.speed = target, 250
  end
  watch(string.format("%s %.0f deg, target %s", m.phase, math.deg(m.turned or 0),
    target and string.format("%.0f %.0f %.0f", target.x, target.y, target.z) or "none"))
end

function loop()
  scout()
  if m then return fly() end
  local id = fcs.launched(CFG.range)
  if id and not done[id] then
    done[id] = true
    m = { id = id, phase = "straight", speed = CFG.loopSpeed, silent = 0 }
    return fly()
  end
  watch(target and "ready, launch" or "no target: scout with binoculars")
end
