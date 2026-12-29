-- Modern Arsenal: peripherals on this computer's Luacuit cables join the sides and wired modems in `peripheral`,
-- so peripheral.wrap, peripheral.find and peripheral.getNames see them too.
if type(cable) ~= "table" or type(peripheral) ~= "table" then return end

-- The cables are attached on the first server tick after boot: wait for it, so startup sees them
if not cable.ready() then os.pullEvent("cable_ready") end

local sides = peripheral.getNames
function peripheral.getNames()
  local names = sides()
  for _, name in ipairs(cable.getNames()) do names[#names + 1] = name end
  return names
end

local function overCable(original, cabled)
  return function(name, ...)
    if type(name) == "string" and cable.isPresent(name) then return cabled(name, ...) end
    return original(name, ...)
  end
end

peripheral.isPresent = overCable(peripheral.isPresent, function() return true end)
peripheral.getType = overCable(peripheral.getType, cable.getType)
peripheral.hasType = overCable(peripheral.hasType, cable.hasType)
peripheral.getMethods = overCable(peripheral.getMethods, cable.getMethods)
peripheral.call = overCable(peripheral.call, cable.call)
