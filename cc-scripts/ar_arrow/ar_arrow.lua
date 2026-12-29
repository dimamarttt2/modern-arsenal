-- Marker arrow: a tall arrow stands over the lased point, drawn by a cc_ar AR controller.
-- cc_ar draws only 3D lines, so the arrow is a solid of revolution made of lines: a cylinder shaft and a cone head.
-- It looks the same from every side, so no viewer position is needed.
-- Luacuit with cables to the ar_controller and, optionally, the cannon mount.
-- Point: binoculars linked to this Luacuit (binoculars.target()), else the cannon mount's lase (lased / point).

local CFG = {
  height = 80,        -- m, arrow length above the point
  head = 12,          -- m, cone length
  headRadius = 5,     -- m
  shaftRadius = 1.2,  -- m
  shaftLines = 8,     -- lines around the shaft
  headLines = 16,     -- lines around the cone
  color = 0xFFFF5050,
}

local function watch(text)
  if debug and debug.watch then debug.watch("arrow", text) end
end

local ids = {}
for i = 1, CFG.shaftLines do ids[#ids + 1] = "arrow_s" .. i end
for i = 1, CFG.headLines do ids[#ids + 1] = "arrow_h" .. i end

local ar, gun
local function scan()
  ar, gun = nil, nil
  for _, name in ipairs(peripheral.getNames()) do
    local t = peripheral.getType(name)
    if t == "ar_controller" then ar = peripheral.wrap(name)
    elseif t == "cbc_cannon_mount" then gun = peripheral.wrap(name) end
  end
end

local function clear()
  for _, id in ipairs(ids) do pcall(ar.delete, id) end
  pcall(ar.update)
end

local function draw(x, y, z)
  local top, base = y + CFG.height, y + CFG.head
  for i = 1, CFG.shaftLines do
    local a = 2 * math.pi * (i - 1) / CFG.shaftLines
    local dx, dz = math.cos(a) * CFG.shaftRadius, math.sin(a) * CFG.shaftRadius
    ar.drawLine3D("arrow_s" .. i, CFG.color, x + dx, base, z + dz, x + dx, top, z + dz)
  end
  for i = 1, CFG.headLines do
    local a = 2 * math.pi * (i - 1) / CFG.headLines
    ar.drawLine3D("arrow_h" .. i, CFG.color, x, y, z, x + math.cos(a) * CFG.headRadius, base, z + math.sin(a) * CFG.headRadius)
  end
  ar.update()
end

local function point()
  local x, y, z = binoculars.target()
  if x then return x, y, z end
  if gun and gun.read("lased") == true then
    local p = gun.read("point")
    if p and (p.x ~= 0 or p.y ~= 0 or p.z ~= 0) then return p.x, p.y, p.z end
  end
end

local ticks, shown = 0, nil

function loop()
  ticks = ticks + 1
  if ticks % 100 == 1 then scan() end
  if not ar then watch("no ar_controller cable") return end
  local x, y, z = point()
  if not x then
    watch("no point (binoculars not linked or cleared, mount not lased)")
    if shown then shown = nil; clear() end
    return
  end
  local key = string.format("%.2f %.2f %.2f", x, y, z)
  if key == shown and ticks % 200 ~= 0 then return end   -- and now and then, for goggles put on later
  shown = key
  local ok, err = pcall(draw, x, y, z)
  watch(ok and string.format("drawn at %.0f %.0f %.0f", x, y, z) or ("draw failed: " .. tostring(err)))
end
