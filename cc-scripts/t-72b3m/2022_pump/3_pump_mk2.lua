-- Настройка цветов (работает на продвинутых компьютерах)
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

-- Проверка наличия периферии (если бака вообще нет физически)
local function getTankDisplayValue(name)
    if not peripheral.isPresent(name) then
        return "-"
    end

    local tank = peripheral.wrap(name)
    if not tank then return "-" end

    -- 1. Современный метод .tanks()
    if tank.tanks then
        local success, tankList = pcall(tank.tanks)
        if success and type(tankList) == "table" then
            local total = 0
            for _, t in pairs(tankList) do
                if t.amount then total = total + t.amount end
            end
            return string.format("%d", total)
        end
    end

    -- 2. Старый метод .getFluid()
    if tank.getFluid then
        local success, info = pcall(tank.getFluid)
        if success and info and info.amount then return string.format("%d", info.amount) end
    end

    -- 3. Альтернативный метод .getTanks()
    if tank.getTanks then
        local success, info = pcall(tank.getTanks)
        if success and type(info) == "table" then
            if info.amount then return info.amount end
        end
    end

    return "0"
end

-- Проверка: является ли периферия жидкостной (бак или мотор)
local function isFluidPeripheral(name)
    if not peripheral.isPresent(name) then return false end
    local p = peripheral.wrap(name)
    if not p then return false end
    return p.pushFluid ~= nil or p.pullFluid ~= nil
        or p.getFluid ~= nil or p.tanks ~= nil or p.getTanks ~= nil
end

-- Получение типа периферии в виде строки
local function getTypeString(name)
    local ok, t = pcall(peripheral.getType, name)
    if not ok or not t then return "" end
    if type(t) == "string" then return t:lower() end
    local parts = {}
    for _, v in ipairs(t) do parts[#parts + 1] = tostring(v):lower() end
    return table.concat(parts, ",")
end

-- Проверка: является ли периферия мотором (двигателем)
local function isEngine(name)
    local t = getTypeString(name)
    return t:find("engine") ~= nil or t:find("motor") ~= nil
        or t:find("generator") ~= nil or t:find("dynamo") ~= nil
end

-- Автопоиск всех баков и моторов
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

-- Принудительно "освежаем" обёртки всех периферий, чтобы CC перечитал состояние
local function refreshPeripherals()
    for _, name in ipairs(peripheral.getNames()) do
        pcall(peripheral.wrap, name)
    end
end

-- Система сообщающихся сосудов (выравнивание уровня топлива между всеми баками)
local function balanceTanks(tanks)
    if #tanks < 2 then return end

    local amounts = {}
    local total = 0
    for i, name in ipairs(tanks) do
        amounts[i] = tonumber(getTankDisplayValue(name)) or 0
        total = total + amounts[i]
    end

    local avg = math.floor(total / #tanks)

    for i, name in ipairs(tanks) do
        if amounts[i] > avg + 1 then
            local minIdx, minVal = nil, math.huge
            for j, amt in ipairs(amounts) do
                if j ~= i and amt < minVal then
                    minIdx, minVal = j, amt
                end
            end
            if minIdx then
                local toTransfer = math.floor((amounts[i] - minVal) / 2)
                if toTransfer > 1000 then toTransfer = 1000 end
                if toTransfer > 0 then
                    local src = peripheral.wrap(name)
                    pcall(function() src.pushFluid(tanks[minIdx], toTransfer) end)
                    amounts[i] = amounts[i] - toTransfer
                    amounts[minIdx] = amounts[minIdx] + toTransfer
                end
            end
        end
    end
end

-- Быстрая подача топлива во все моторы из всех баков
local function pumpToEngines(tanks, engines)
    local transferred = 0
    for _, engName in ipairs(engines) do
        for _, tankName in ipairs(tanks) do
            local src = peripheral.wrap(tankName)
            if src then
                local ok, amount = pcall(function() return src.pushFluid(engName, 1000) end)
                if ok and amount and amount > 0 then
                    transferred = transferred + amount
                    break
                end
            end
        end
    end
    return transferred
end

local iteration = 0
local lastStatus = ""
local lastStatusColor = colors.wait

while true do
    iteration = iteration + 1

    -- Каждый цикл — принудительно пересоздаём обёртки периферий,
    -- чтобы CC отдавал свежие данные даже если блок "не обновился" сам
    refreshPeripherals()

    local tanks, engines = scanPeripherals()

    -- Подача в моторы — каждый тик (самое важное — не задерживать её)
    local transferred = pumpToEngines(tanks, engines)

    -- Балансировка баков — реже (раз в 10 циклов), чтобы не тормозить подачу
    if iteration % 10 == 0 then
        balanceTanks(tanks)
    end

    -- Обновляем статус
    if #engines == 0 then
        lastStatus = "Error: No engine found!              "
        lastStatusColor = colors.error
    elseif #tanks == 0 then
        lastStatus = "Error: No fuel source found!        "
        lastStatusColor = colors.error
    elseif transferred > 0 then
        lastStatus = string.format("Pumping: +%d mB of fuel.         ", transferred)
        lastStatusColor = colors.success
    else
        lastStatus = "Status: Waiting / Engine is full.   "
        lastStatusColor = colors.wait
    end

    -- Формируем строки состояния
    local tankParts = {}
    for _, name in ipairs(tanks) do
        tankParts[#tankParts + 1] = string.format("%s: %s mB", name, getTankDisplayValue(name))
    end
    local engParts = {}
    for _, name in ipairs(engines) do
        engParts[#engParts + 1] = string.format("%s: %s mB", name, getTankDisplayValue(name))
    end

    -- Вывод на экран
    term.setCursorPos(1, 2)
    if isColor then term.setTextColor(lastStatusColor) end
    term.clearLine()
    print(lastStatus)

    if isColor then term.setTextColor(colors.tanks) end
    term.setCursorPos(1, 3)
    term.clearLine()
    print("Tanks:   " .. (#tankParts > 0 and table.concat(tankParts, " | ") or "-"))

    term.setCursorPos(1, 4)
    term.clearLine()
    print("Engines: " .. (#engParts > 0 and table.concat(engParts, " | ") or "-"))

    if isColor then term.setTextColor(colors.text) end

    -- Минимальная пауза — 1 тик (0.05 с) вместо 0.1 с
    sleep(0.05)
end