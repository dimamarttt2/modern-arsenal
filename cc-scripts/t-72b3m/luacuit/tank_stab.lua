-- Tank gun stabiliser. "Tank FCS" sends the world aim along the Luacuit cable ({yaw, elev} rad, false = no command);
-- every physics step this turns it into yaw and pitch motor targets with the hull's own tilt.
local CHANNEL = 7201    -- HW.stabChannel in t72b3m_fcs.lua
local YAW = "Yaw"       -- Device Names on the bus
local PITCH = "Pitch"

function define()
  defineInput.real("yaw_sign", -1)       -- 1_aim_hull TUNE.yawSign
  defineInput.real("yaw_offset", 0)      -- deg, TUNE.yawOffset: yaw motor angle with the barrel along hull +z
  defineInput.real("pitch_sign", 1)      -- 2_synaim CFG.motorSign
  defineInput.real("pitch_zero", -0.8)   -- deg, 2_synaim CFG.pitchZero: pitch motor angle with the barrel along the deck
  defineInput.real("pitch_min", -14)     -- deg above the deck (2_synaim minPitch + limitMargin)
  defineInput.real("pitch_max", 89)
  defineInput.real("lead", 0.21)         -- s, Joint Gain D / P of the motors: the joint spring lags a hull turn by this
  bus.subscribe(YAW, "angle")
  bus.subscribe(PITCH, "angle")
end

-- the last aim from the cable: world MC yaw, elevation (rad, + = up); the channel opens on the first step it can
local aim, opened = nil, false
local function command()
  if not opened then
    for _, name in ipairs(peripheral.getNames()) do
      if name ~= "modem" and peripheral.hasType(name, "modem") then peripheral.send(name, "open", CHANNEL); opened = true end
    end
  end
  for _, e in ipairs(peripheral.events()) do
    if e[1] == "modem_message" and e[3] == CHANNEL then aim = e[5] or nil end
  end
  if type(aim) ~= "table" then return nil end
  return aim.yaw, aim.elev
end

-- d turned by -w * t: where d sits in the hull frame t seconds from now
local function ahead(d, w, t)
  local a = w:length() * t
  if a < 1e-6 then return d end
  local k = w:normalize():mul(-1)
  return d:mul(math.cos(a)):add(k:cross(d):mul(math.sin(a))):add(k:mul(k:dot(d) * (1 - math.cos(a))))
end

local function nearest(cur, want) return cur + math.wrapPi(want - cur) end

function loop()
  local yaw, elev = command()
  debug.watch("cmd", yaw and string.format("%.2f %.2f", math.deg(yaw), math.deg(elev)) or "none")
  if not yaw then return end

  local d = Vector3d:new(-math.sin(yaw) * math.cos(elev), math.sin(elev), math.cos(yaw) * math.cos(elev))
  local h = phys.quaternionToWorld():inverseTransform(ahead(d, phys.angularVelocity(), input.real("lead")))
  local rel = math.atan2(-h.x, h.z)
  local up = math.asin(math.clamp(h.y, -1, 1))

  local ys = input.real("yaw_sign")
  local y = nearest(bus.read(YAW, "angle", 0), math.rad(input.real("yaw_offset")) + ys * rel)
  bus.write(YAW, "target", y)

  local ps = input.real("pitch_sign")
  local p = math.rad(input.real("pitch_zero"))
    + math.clamp(up, math.rad(input.real("pitch_min")), math.rad(input.real("pitch_max")))
  bus.write(PITCH, "target", nearest(bus.read(PITCH, "angle", 0) * ps, p) * ps)
  debug.watch("deck", string.format("%.2f %.2f", math.deg(rel), math.deg(up)))
end
