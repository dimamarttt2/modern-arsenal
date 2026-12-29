-- Modern Arsenal: CC mode for Luacuit.
-- A script with main() and no loop() of its own runs as a CC program: main() is a coroutine, and every
-- Luacuit step resumes it with the events that came in, as a computer does. The CC APIs written in Lua
-- are CC's own files from rom/apis, loaded the way bios.lua loads them.

local native = ...

local APIS = { "colors", "colours", "disk", "gps", "help", "io", "keys", "paintutils",
  "parallel", "rednet", "settings", "term", "textutils", "vector", "window" }

local console
local program, filter
local booted = false
local queue -- APIs still to load: one per step, since a step may allocate only so much (Luacuit budget)

-- UTF-8 for textutils (LuaJ has no utf8 library)
local function utf8lib()
  local function encode(c)
    if c < 0x80 then return string.char(c) end
    if c < 0x800 then return string.char(0xC0 + math.floor(c / 64), 0x80 + c % 64) end
    if c < 0x10000 then
      return string.char(0xE0 + math.floor(c / 4096), 0x80 + math.floor(c / 64) % 64, 0x80 + c % 64)
    end
    return string.char(0xF0 + math.floor(c / 262144), 0x80 + math.floor(c / 4096) % 64,
      0x80 + math.floor(c / 64) % 64, 0x80 + c % 64)
  end

  local function decode(s, i)
    local b = s:byte(i)
    if not b then return nil end
    if b < 0x80 then return b, i + 1 end
    local n = b >= 0xF0 and 3 or b >= 0xE0 and 2 or b >= 0xC0 and 1 or nil
    if not n then return nil end
    local c = b % 2 ^ (6 - n)
    for k = 1, n do
      local x = s:byte(i + k)
      if not x or x < 0x80 or x > 0xBF then return nil end
      c = c * 64 + x % 64
    end
    return c, i + n + 1
  end

  local lib = { charpattern = "[%z\1-\127\194-\244][\128-\191]*" }

  function lib.char(...)
    local out = {}
    for i = 1, select("#", ...) do out[i] = encode((select(i, ...))) end
    return table.concat(out)
  end

  function lib.codes(s)
    local i = 1
    return function()
      if i > #s then return nil end
      local c, nxt = decode(s, i)
      if not c then error("invalid UTF-8 code", 2) end
      local at = i
      i = nxt
      return at, c
    end
  end

  function lib.codepoint(s, i, j)
    i = i or 1
    j = j or i
    local out = {}
    while i <= j do
      local c, nxt = decode(s, i)
      if not c then error("invalid UTF-8 code", 2) end
      out[#out + 1] = c
      i = nxt
    end
    return table.unpack(out)
  end

  function lib.len(s, i, j)
    i = i or 1
    j = j or #s
    local n = 0
    while i <= j do
      local c, nxt = decode(s, i)
      if not c then return nil, i end
      n = n + 1
      i = nxt
    end
    return n
  end

  function lib.offset(s, n, i)
    i = i or 1
    for _ = 2, n do
      local _, nxt = decode(s, i)
      if not nxt then return nil end
      i = nxt
    end
    return i
  end

  return lib
end

local function setup()
  console = print
  _HOST = native.host
  _CC_DEFAULT_SETTINGS = ""

  -- cc.expect and cc.internal.exception look at the stack only to word their errors
  local registry = {}
  debug = setmetatable({
    getinfo = function() return nil end,
    getlocal = function() return nil end,
    getregistry = function() return registry end,
    getmetatable = getmetatable,
  }, { __index = debug })
  utf8 = utf8 or utf8lib()

  function load(chunk, name, mode, env)
    if type(chunk) == "function" then
      local parts = {}
      while true do
        local part = chunk()
        if part == nil or part == "" then break end
        parts[#parts + 1] = part
      end
      chunk = table.concat(parts)
    end
    if type(chunk) ~= "string" then error("bad argument #1 (string expected, got " .. type(chunk) .. ")", 2) end
    if mode == "b" then return nil, "attempt to load a text chunk (mode is 'b')" end
    local ok, fn = pcall(native.compile, chunk, name or "=(load)", env)
    if not ok then return nil, fn end
    return fn
  end

  function loadfile(path, mode, env)
    if type(mode) == "table" and env == nil then mode, env = nil, mode end
    local h = fs.open(path, "r")
    if not h then return nil, "File not found" end
    local source = h.readAll()
    h.close()
    return load(source or "", "@/" .. fs.combine(path), mode, env)
  end

  function dofile(path)
    return assert(loadfile(path, nil, _G))()
  end

  local loaded = {}
  package = { loaded = loaded, path = "rom/modules/main/?.lua;rom/modules/main/?/init.lua;?.lua;?/init.lua" }
  function require(name)
    if loaded[name] ~= nil then return loaded[name] end
    local base = name:gsub("%.", "/")
    for pattern in package.path:gmatch("[^;]+") do
      local path = pattern:gsub("%?", base)
      if fs.exists(path) and not fs.isDir(path) then
        local result = assert(loadfile(path, nil, _G))(name)
        if result == nil then result = true end
        loaded[name] = result
        return result
      end
    end
    error("module '" .. name .. "' not found", 2)
  end

  os.pullEventRaw = coroutine.yield
  function os.pullEvent(want)
    local event = table.pack(coroutine.yield(want))
    if event[1] == "terminate" then error("Terminated", 0) end
    return table.unpack(event, 1, event.n)
  end

  function sleep(time)
    local timer = os.startTimer(time or 0)
    repeat
      local _, id = os.pullEvent("timer")
    until id == timer
  end
  os.sleep = sleep

  -- Text goes to the terminal, as on a computer, and line by line to the Luacuit console
  local pending = ""
  function write(text)
    text = tostring(text)
    pending = pending .. text
    while true do
      local line, rest = pending:match("^(.-)\n(.*)$")
      if not line then break end
      console(line)
      native.log(line)
      pending = rest
    end
    local _, height = term.getSize()
    local lines, start = 0, 1
    while true do
      local nl = text:find("\n", start, true)
      local piece = text:sub(start, (nl or 0) - 1)
      if piece ~= "" then term.write(piece) end
      if not nl then break end
      local _, y = term.getCursorPos()
      if y >= height then term.scroll(1) else y = y + 1 end
      term.setCursorPos(1, y)
      lines, start = lines + 1, nl + 1
    end
    return lines
  end

  function print(...)
    local parts = {}
    for i = 1, select("#", ...) do parts[i] = tostring((select(i, ...))) end
    return write(table.concat(parts, "\t") .. "\n")
  end

  function printError(...)
    local colour = colors and term.isColour() and term.getTextColour()
    if colour then term.setTextColour(colors.red) end
    print(...)
    if colour then term.setTextColour(colour) end
  end

  -- A Luacuit has no keyboard
  function read() return "" end

  function os.version() return "CraftOS 1.9" end

  function os.run(env, path, ...)
    setmetatable(env, { __index = _G })
    local fn, err = loadfile(path, nil, env)
    if not fn then
      printError(err)
      return false
    end
    local ok, e = pcall(fn, ...)
    if not ok then
      if e and e ~= "" then printError(e) end
      return false
    end
    return true
  end

  local loading = {}
  function os.loadAPI(path)
    local name = fs.getName(path):gsub("%.lua$", "")
    if loading[name] then
      printError("API " .. name .. " is already being loaded")
      return false
    end
    loading[name] = true
    local env = setmetatable({}, { __index = _G })
    local fn, err = loadfile(path, nil, env)
    if fn then
      local ok, e = pcall(fn)
      if not ok then fn, err = nil, e end
    end
    loading[name] = nil
    if not fn then
      printError(err)
      return false
    end
    local api = {}
    for k, v in pairs(env) do
      if k ~= "_ENV" then api[k] = v end
    end
    _G[name] = api
    return true
  end

  function os.unloadAPI(name)
    if name ~= "_G" and type(_G[name]) == "table" then _G[name] = nil end
  end

end

-- One piece of the boot per call; true once it is done
local function boot()
  if not queue then
    setup()
    queue = { table.unpack(APIS) }
    return false
  end
  local name = table.remove(queue, 1)
  if name then
    os.loadAPI("rom/apis/" .. name .. ".lua")
    return false
  end
  queue = nil
  term.redirect(term.native())
  if fs.exists(".settings") then settings.load(".settings") end
  return true
end

local function start()
  return coroutine.create(function()
    if parallel and rednet then
      parallel.waitForAny(main, rednet.run)
    else
      main()
    end
  end)
end

local function resume(...)
  local ok, result = coroutine.resume(program, ...)
  if not ok then
    program = false
    native.log("program crashed: " .. tostring(result))
    error(result, 0)
  end
  if coroutine.status(program) == "dead" then program = false else filter = result end
end

-- The default loop(): a script that defines its own loop() replaces it and runs step by step as before
function loop()
  if program == false or type(main) ~= "function" or not native.ready() then return end
  if program == nil then
    if not booted then
      local ok, done = pcall(boot)
      if not ok then
        program = false
        print("[ccmode] boot failed: " .. tostring(done))
        native.log("boot failed: " .. tostring(done))
        return
      end
      booted = done
      if not booted then return end
    end
    program, filter = start(), nil
    resume()
  end
  local events = native.pump()
  for i = 1, #events do
    if not program then break end
    local e = events[i]
    if filter == nil or e[1] == filter or e[1] == "terminate" then resume(table.unpack(e, 1, e.n)) end
  end
  local status = native.status()
  if status == "reboot" then
    program, booted, queue = nil, false, nil
  elseif status == "shutdown" then
    program = false
  end
end
