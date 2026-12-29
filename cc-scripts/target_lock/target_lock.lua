-- Add-on to the stock binoculars -> sight setup: locks the vehicle under the designated point, so the station
-- follows it with lead, and frames it in AR. The mod lays the gun; this script never writes to it.
-- Luacuit with a cable to the sight and, optionally, one to the cc_ar AR controller. Switch off with the "update" input.

local CFG = {
  sight = "Sight",     -- Device Name of a sight or optics channel on this vehicle, when no sight is cabled
  frame = 3,           -- m, half size of the lock frame
  lockColor = 0xFFFF3030,
  leadColor = 0xFFFFD030,
  drawEvery = 2,       -- ticks between AR redraws
}

local ids = {}
for i = 1, 12 do ids[i] = "lock_" .. i end
for i = 1, 4 do ids[#ids + 1] = "lead_" .. i end

local ar, drawn
local sight = CFG.sight
local ticks, last = 0, nil
local ours = false     -- a lock this script took: only that one is dropped on switching off

function define()
  defineInput.bool("update", true)
end

local function watch(text)
  debug.watch("lock", text)
end

local function findCabled()
  ar, sight = nil, CFG.sight
  for _, name in ipairs(peripheral.getNames()) do
    local t = peripheral.getType(name)
    if t == "ar_controller" then ar = peripheral.wrap(name)
    elseif t == "modernarsenal_sight" then sight = name end
  end
end

local function clear()
  if not (ar and drawn) then return end
  drawn = nil
  for _, id in ipairs(ids) do ar.delete(id) end
  ar.update()
end

-- an octahedron round the target and a cross on the lead point: readable from any side
local function draw(p, lead)
  local r = CFG.frame
  local x, y, z = p.x, p.y, p.z
  local ring = { { x + r, z }, { x, z + r }, { x - r, z }, { x, z - r } }
  for i = 1, 4 do
    local a, b = ring[i], ring[i % 4 + 1]
    ar.drawLine3D("lock_" .. i, CFG.lockColor, a[1], y, a[2], b[1], y, b[2])
    ar.drawLine3D("lock_" .. (i + 4), CFG.lockColor, a[1], y, a[2], x, y + r, z)
    ar.drawLine3D("lock_" .. (i + 8), CFG.lockColor, a[1], y, a[2], x, y - r, z)
  end
  local h = r / 2
  ar.drawLine3D("lead_1", CFG.leadColor, x, y, z, lead.x, lead.y, lead.z)
  ar.drawLine3D("lead_2", CFG.leadColor, lead.x - h, lead.y, lead.z, lead.x + h, lead.y, lead.z)
  ar.drawLine3D("lead_3", CFG.leadColor, lead.x, lead.y - h, lead.z, lead.x, lead.y + h, lead.z)
  ar.drawLine3D("lead_4", CFG.leadColor, lead.x, lead.y, lead.z - h, lead.x, lead.y, lead.z + h)
  ar.update()
end

-- where the target will be when the shell arrives, as the station reckons it
local function leadPoint(p, v)
  local weapons, _, chosen = fcs.weapons(sight)
  if not weapons then return p end
  local gun = weapons[chosen]
  if not gun then return p end
  local ahead = last or p
  local _, flight = fcs.solve(gun, ahead, "lead")
  local t = flight and flight > 0 and flight / 20 or 0
  last = { x = p.x + v.x * t, y = p.y + v.y * t, z = p.z + v.z * t }
  return last
end

local function step()
  if not input.bool("update") then
    if ours then
      ours = false
      fcs.unlock(sight)
    end
    clear()
    watch("off")
    return
  end
  local p, v = fcs.locked(sight)
  local point = fcs.point(sight)
  -- a designation: lock what is there; bare ground stays a fixed point, as without the script
  if point and ticks % 4 == 0 then
    fcs.lock(sight, point)
    ours = true
  end

  if not p then
    last = nil
    clear()
    -- a failed call answers nil and the reason
    watch(type(v) == "string" and v or point and "point, no vehicle seen there" or "no target")
    return
  end
  local lead = leadPoint(p, v)
  if ar and ticks % CFG.drawEvery == 0 then
    draw(p, lead)
    drawn = true
  end
  watch(string.format("locked %.0f %.0f %.0f, %.1f m/s", p.x, p.y, p.z, math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)))
end

-- no once-a-tick guard: a step that returns early leaves the Watch empty, and fcs takes one call a tick anyway
function loop()
  ticks = ticks + 1
  if ticks % 20 == 1 then findCabled() end
  local ok, err = pcall(step)
  if not ok then watch("ERROR " .. tostring(err)) end
end
