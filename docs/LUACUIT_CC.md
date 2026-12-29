# Luacuit + CC: кабель и периферия CC в Luacuit

Проект от 2026-12-08, этапы 1–3 написаны. Проверено в игре 2026-12-08: кабель к AR Controller (CC:AR) и Player Detector (Advanced Peripherals), одиночный Luacuit на земле, скрипт `Desktop/CC/ar_cool.lua` рисует текст над игроком (вызовы в главном потоке, `peripheral.find`, порядок вызовов за шаг). Проверено 2026-12-09: режим CC в Luacuit (загрузка API по шагам), кабель к компьютеру CC (компьютер 12, `cool.lua` с автозапуска), связь Luacuit ↔ компьютер по rednet через кабель, перекачка топлива насосом `Desktop/CC/3_pump_mk2.lua` между кабелем, модемом и сторонами. Не проверены: `send`/`result`, события, `os`, перенос кабеля сборкой тела и схематикой. Это S4 из [FEATURES.md](FEATURES.md) в расширенном виде.

Цель:
- кабелем, как проводом Drive By Wire, соединить Luacuit с любым блоком, у которого есть периферия CC, — на том же теле Sable или на другом (башня, пушка, сваренные шипы);
- дать скрипту Luacuit всё, что CC умеет делать с периферией.

Решение пользователя (2026-12-08): **просто, как в DBV**. Ни модемов, ни разъёмов, ни сети CC: кабель идёт напрямую от Luacuit к блоку.

## Что уже есть (сверено по jar)

### Sable и Drive By Wire 0.3.0

- Тела Sable живут в том же `ServerLevel`, только на дальних координатах (участки, plots). Поэтому кабель между телами — это просто пара позиций одного уровня.
- DBV держит провода в `SavedData` уровня (`WireNetworkManager`: позиция источника → грань приёмника).
- Когда Sable собирает блоки в тело, позиции меняются. DBV их переносит миксином в `SubLevelAssemblyHelper.moveBlocks(ServerLevel, AssemblyTransform, Iterable<BlockPos>)` на `RETURN`: новая позиция — `transform.apply(pos)`. Делаем так же.
- Схематики: в `sable_schematic_api` (едет внутри sable-photomancy) есть общие события `SableBlueprintEventRegistry.register(SableBlueprintEvent)`:
  - `onSaveAfterBlocks(session, tag)`: `session.blockRef(pos)` → `BlueprintBlockRef(subLevelId, localPos)`, данные пишутся в `session.globalExtraData()`;
  - `onPlaceAfterBlocks(session, tag)`: `session.mapBlock(ref)` → новая позиция.

  Блок Luacuit не наш, а маппер на тип блока может быть только один (`SableBlueprintMapperRegistry` — `Map`). Поэтому используем события, а не маппер.

### CC:Tweaked 1.120.0, вызов методов (внутренний API, `core` и `shared`)

- `ServerContext.get(server).peripheralMethods()` возвращает `MethodSupplier<PeripheralMethod>`. Отсюда `getSelfMethods(peripheral)` — карта «имя → метод». Так делает `WiredModemPeripheral$RemotePeripheralWrapper`.
- Вызов метода: `PeripheralMethod.apply(target, ILuaContext, IComputerAccess, IArguments)` → `MethodResult`.
  - Аргументы: `ObjectArguments(Object...)`, публичный API.
  - Результат: `getResult()`, а при yield — `getCallback()`, у которого `ILuaCallback.resume(Object[] event)`.
- Методы с `mainThread = true` идут через `ILuaContext.issueMainThreadTask(LuaTask)` и ждут события `task_complete`. Наш контекст исполняет задачу сразу (мы и так на серверном потоке) и тут же продолжает callback этим событием.
- Generic-периферия (инвентари, жидкости, энергия) берётся через `dan200.computercraft.impl.Peripherals.getGenericPeripheral(level, pos, side, be)`; своя периферия блоков — через `PeripheralCapability`.
- Объекты с методами, которые возвращает вызов (`LuaMethod`): поставщик `luaMethods()` есть только у `ComputerContext`, а `ServerContext` его не отдаёт. Поэтому на первом этапе такие объекты не поддерживаем (в сборке они редки).

### Synaxis 1.6.3, расширение Luacuit

- `LuacuitExtensions.register(id, LuacuitExtension)`.
- Порядок шага:
  1. `capture(EvalContext, CimulinkExecutionOwner)` — снимок перед шагом, в потоке домена;
  2. скрипт идёт **асинхронно** (`AsyncLuacuitExecutionService`) и читает снимок через `session.extensionData(ext)`;
  3. команды скрипта уходят через `session.writeExtension(ext, target, value)`. Сессия хранит **одну запись на цель** (`LinkedHashMap` по паре ext + target, порядок вызовов сохраняется), поэтому у каждого вызова периферии своя цель — сам запрос. Записи шины и расширений вместе ограничены `max_bus_writes` (128 в `synaxis-server.toml`);
  4. `apply(cmd, ctx)` применяет их в домене исполнения.
- Домены: `GAME_TICK`, `PHYSICS_SUBSTEP_CONTROL`.
- Позиция Luacuit: `CimulinkExecutionOwner.address()` → `EndpointAddress(dimension, pos, bodyId)`.
- Профили API:
  - `ENDPOINT_FULL` — блок Luacuit: периферия есть;
  - `CIRCUIT_EMBEDDED` — Lua внутри схемы: периферии нет.

**Вывод:** скрипт не может ждать ответа периферии внутри шага. Вызов ставится в очередь, исполняется на серверном потоке, а результат скрипт видит на следующем шаге.

## Кабель

### Предмет `luacuit_cable`

- ПКМ по блоку Luacuit, затем ПКМ по грани блока с периферией. Можно и в обратном порядке. Готово: блок подключён.
- Периферия берётся с той грани, по которой ткнули: `PeripheralCapability` (своя периферия блока: монитор, компьютер, AP, наш прицел), иначе generic (инвентари, жидкости, энергия) через `Peripherals.getGenericPeripheral`.
- Между ними — грань Synaxis (`SynaxisPeripheral`, 2026-12-15): своё устройство блока (канал оптики, резистор) или адаптер, который сделал бы Plant Proxy (`PlantPortProviders.tryCreate`: гусеница BnT, Tracks+, лафет CBC). Тип — вид порта (`bnt_track`, `tracks`, `cbc_cannon_mount`, `optics_module`), методы `getPorts()`, `read(port)`, `write(port, value)`. Прокси для скрипта Luacuit больше не нужны.
- Если у блока нет периферии, кабель не ставится, и в actionbar приходит сообщение.
- Имя в скрипте даётся как в CC: `тип_N`, например `monitor_0` или `minecraft:chest_1`, своё для каждого Luacuit. Имя показывается при подключении.
- Shift+ПКМ кабелем по концу снимает все его кабели.
- Расстояние и тела не важны: кабель идёт через шипы, башню и пушку. Предел длины есть только в конфиге (по умолчанию нет).
- Провод рисуется, как в DBV: линия между гранями по мировым позам тел. Видно, когда кабель в руке. Клиент получает кабели своего уровня пакетом синхронизации.

### Хранение

- `LuacuitCables` — `SavedData` уровня: позиция Luacuit → список `{pos, face, name}`.
- Блок сломан — его кабели снимаются (`BlockEvent.BreakEvent` и проверка при опросе).
- Сборка тела Sable: миксин в `moveBlocks`, как у DBV. Конфиг миксинов отдельный, с `requiredMods` sable.
- Схематики: событие blueprint. При сохранении кабели, у которых оба конца попали в схематику, пишутся ссылками `{sub, pos}`. При вставке они восстанавливаются через `mapBlock`.

## Lua API в Luacuit: `peripheral`

Имена и методы как в CC, но без ожидания внутри шага.

```lua
function loop()
  local names = peripheral.getNames()            -- всё, что подключено кабелем
  local inv = peripheral.wrap("minecraft:chest_0")
  local items = inv.list()                       -- последний результат; nil, пока не пришёл
  local t = peripheral.send("cbc_mount_0", "fire")  -- разовое действие, вернёт тикет
  local done, ok, res = peripheral.result(t)     -- done=false, пока ждём
  for _, e in ipairs(peripheral.events()) do     -- события периферии с прошлого шага
    -- e = { "monitor_touch", "monitor_0", x, y }
  end
end
```

| Функция | Что делает |
|---|---|
| `getNames()`, `isPresent(name)`, `getType(name)`, `hasType(name, type)`, `getMethods(name)` | из снимка подключённых кабелем, сразу |
| `find(type)` | список обёрток всей периферии этого типа |
| `wrap(name)` | обёртка: `p.method(...)` = опрос |
| `call(name, method, ...)` | то же, что `wrap(name).method(...)` |
| `send(name, method, ...)` | разовый вызов, возвращает тикет |
| `result(ticket)` | `done, ok, ...результаты` или `done, false, ошибка` |
| `events([max])` | события с прошлого шага |

### Опрос

- `p.method(...)` возвращает последний результат вызова с тем же методом и теми же аргументами и ставит новый вызов, не чаще раза в тик.
- Если скрипт перестал вызывать опрос, через 20 тиков кэш этого вызова забывается.
- Опрос годится для чтения: уровни, списки, датчики, радары.
- Для действий есть `send`: он исполняется ровно один раз на каждый вызов `send`.

### События

- Периферия шлёт события через `IComputerAccess.queueEvent`, например `monitor_touch`, `modem_message` или события Advanced Peripherals.
- Они собираются в очередь Luacuit; `events()` выдаёт их пачкой.
- Без этого вызова очередь ограничена 256 событиями, старые выкидываются.

### Типы

- Lua → Java: числа, строки, булевы значения, таблицы (`Map`), nil.
- Java → Lua: `Number`, `String`, `Boolean`, `Map`, `List`/`Collection`, `byte[]`/`ByteBuffer` (как строка), а также `null`.
- Объекты с методами на первом этапе не поддерживаются: вместо них приходит строка `"<object>"` и предупреждение в консоли Luacuit.

## Режим CC

Решено 2026-12-08: Luacuit запускает программы CC почти без правок. Код программы кладётся в `function main() ... end`, `loop()` не пишется. Если `loop` в скрипте нет, а `main` есть, работает режим CC; со своим `loop()` скрипт идёт как раньше, по шагам.

Как устроено:
- **Программа — корутина.** Встроенный `loop()` создаёт корутину из `main` и на каждом шаге продолжает её событиями, как компьютер CC: `os.pullEventRaw` — это `coroutine.yield`, корутина отдаёт фильтр события, `terminate` проходит всегда. Ошибка программы — ошибка Luacuit (Runtime Error) с текстом CC.
- **Вызов периферии ждёт ответа.** Внутри корутины `p.method(...)` отдаёт настоящий результат. Методы без `mainThread` вызываются сразу в потоке скрипта, как в CC из потока компьютера. Методы с `mainThread` ставят задачу на тик сервера и ждут `task_complete` через `globals.yield` из Java — как `TaskCallback` в CC. Вне корутины (в `loop()`) вызов работает опросом, как раньше.
- **API на Java — классы самого CC.** `OSAPI`, `FSAPI`, `TermAPI`, `RedstoneAPI` создаются на нашем окружении `IAPIEnvironment` (`CcMachine`), их методы зовутся через `LuaMethodSupplier.create(List.of())`. Отсюда `os` (таймеры, будильники, `queueEvent`, `clock`, `time`, `day`, `epoch`, `date`, id и метка, `shutdown`/`reboot` — перезапуск программы), `fs` и `term`.
  - `fs`: корень — папка Luacuit `computercraft/luacuit/<измерение>_<x>_<y>_<z>` (1 МБ), `rom` — ROM из jar CC.
  - `term`: экран 51×19 в памяти; `write`/`print`/`printError` ещё и печатают в консоль Luacuit.
  - `redstone`/`rs`: входы 0, выходы никуда не идут. Ошибок нет.
  - `http`, `turtle`, `commands`: нет, как у компьютера с выключенным HTTP.
- **Lua-API — файлы ROM из CC.** Как `bios.lua`, через `os.loadAPI`: `colors`, `colours`, `textutils`, `vector`, `keys`, `parallel`, `settings`, `paintutils`, `rednet`, `gps`, `window`, `io`, `help`, `disk`. `rednet.run` идёт параллельно с `main`, как в CC. Есть `dofile`, `loadfile`, `load` (только текст), `require` (модули `rom/modules/main` и папка Luacuit), `sleep`, `read` (отдаёт пустую строку: клавиатуры нет).
- **Загрузка идёт по одному API за шаг.** Luacuit ограничивает память, выделенную за шаг (4 МБ по умолчанию, `LuacuitBudget.maxAllocatedBytes`, считается по `ThreadMXBean` потока шага). Все API за один шаг в лимит не влезали (ошибка 2026-12-08). Компиляция одного файла в LuaJ занимает до 0,6 МБ (`textutils`), поэтому программа стартует через ~17 шагов, меньше секунды. В MertShpiel лимит снят 2026-12-09: `max_allocated_bytes = 2147483647` в `config/synaxis-server.toml`. Т-72Б3М падал на старте скрипта по 4 МБ. Это серверный конфиг Synaxis, а не код мода: на чужом сервере лимит прежний.
- **В режиме CC лимит памяти копится, а не считается за шаг** (байткод Synaxis 1.6.3, 2026-12-09). `LuacuitWatcherLib.startMonitor` берёт отсчёт `getThreadAllocatedBytes` потока, на котором идёт шаг: это поток пула `AsyncLuacuitExecutionService`. Проверка в `onInstruction` берёт счётчик `Thread.currentThread()`. Корутина LuaJ — отдельный поток Java (`LuaThread$State`, «Coroutine-N»). Внутри `main` сравнивается вся память, выделенная корутиной с её рождения, с отсчётом потока пула. Поэтому любая долгая программа в режиме CC рано или поздно падает на 4 МБ, как бы мало она ни выделяла за шаг. Т-72Б3М упал так через несколько секунд. Обход без правки Synaxis: скрипт техники пишется в пошаговом `loop()` без корутин. Т-72Б3М так и переписан, замер на LuaJ из jar Synaxis: компиляция и первый шаг 0,6 МБ, шаг 10–32 КБ. Починено 2026-12-09 миксином `synaxis/mixin/LuacuitWatcherLibMixin` (конфиг `mixins.modernarsenal.synaxis.json`). `@Redirect` на `getThreadAllocatedBytes` в `onInstruction` меряет каждый поток от его первой проверки в этом шаге, отсчёты сбрасываются в `startMonitor`. Лимит теперь честно за шаг, и в режиме CC тоже: программы CC с `parallel` и корутинами работают в Luacuit без правок. **[проверить в игре]**
- **Luacuit без проводов работает в физическом подшаге и не видит наших портов** (2026-12-09, Т-72Б3М). `CimulinkWorldRuntime.classifyNetwork` ставит его в `PHYSICS_SUBSTEP_CONTROL`, а `readPlantOutput` для порта, у которого `supportsDomain` даёт false, возвращает значение по умолчанию. `BlockPlantPort` поддерживает только `GAME_TICK`. Сейчас обходим так: Cimulink Input Port подключают к входу Luacuit, и сеть переходит в тик. Как сделать лучше: порт читается и в физическом домене, по снимку последнего тика.
- **Лимит памяти в режиме CC проверен в игре 2026-12-09**: миксин `LuacuitWatcherLibMixin` применяется (`Mixing LuacuitWatcherLibMixin ... into LuacuitWatcherLib` в `debug.log` MertShpiel).
- **LuaJ Synaxis считает локальные переменные вместе с объемлющими функциями** (2026-12-09). Предел 200 активных локальных переменных у LuaJ на всю вложенность, а не на функцию. Если его превысить, компилятор падает с `NullPointerException ... CompileState.pushfstring`, и строки ошибки нет. `1_aim_hull` (около 190 локальных) компилируется сам, но внутри функции с 10 внешними локальными уже нет. Большую программу CC оборачивают в `local function X(_ENV)`, подмены передают через окружение, а вспомогательный код держат в блоке `do ... end`.
- **Т-72Б3М в режиме CC** (2026-12-09, `cc-scripts/t-72b3m/luacuit/t72b3m_one_luacuit_ccmode.lua`, 134 КБ; копии в `Desktop/CC/T-72b3M/t72b3m_cc.lua` и `lualinks`). Собирается из последних программ танка в `cc-scripts/t-72b3m` (компьютеры 1989, 2011, 2022 и `luacuit/tank_stab.lua`). Насос взят из переписанного под кабели `Desktop/CC/3_pump_mk2.lua`. Программы идут рядом в одном Luacuit, каждая в своём `_ENV`, как на отдельных компьютерах. Периферия CC заменена начинкой машины:
  - взгляд — порт лафета `Cannon` (`look_from`/`look_dir`);
  - дальномер: пробел кресла (`b2`) даёт фронт `lase` лафету, точка лазера становится дальностью режима `fixed`. Реле камеры (`cam_`) и подбор точек стволом убраны. Крутилка дальности — ось кресла `rx` (T/Y);
  - Player Detector: игрока заменяет точка поворота ствола (`pivot` лафета), длина ствола — от неё до `muzzle`;
  - **баллистику считает мод** (2026-12-10). Таблицы пушек `GUNS`, снарядов и физика полёта из 1_aim_hull вырезаны (−22 КБ). Скрипт пишет в `target` лафета точку (лазер, канал прицела, крутилка или земля под взглядом) и берёт `t_aim`/`t_time`. Скорость машины учитывается выносом цели на её снос за прошлое время полёта. В SCOPE дальность — `fall`. Дуга в AR — средняя тяга решённого полёта, приложенная к нынешнему направлению ствола;
  - **с 2026-12-14 пушку ведёт мод во всех режимах.** Канал «Сосна-У»: «Ведёт» включено, режим «Стабилизация». Вне прицела скрипт отдаёт станции точку (`aim_at`, авто с решением баллистики) или мировое направление (`aim_dir`: ручная наводка с кресла, авто без решения). Ручной поворот интегрирует мировой курс (`motorLoop`), ручной наклон — скорость из SYNAIM (`AIMAT.manualElevRate`). Сам скрипт моторы не крутит. Стабилизирует мод на каждом физ. подшаге (`SubstepStabilizer`, OPTICS.md). Второй Luacuit «Tank stab» и кабель между Luacuit убраны (`CFG.luaStab = false`). Связь двух Luacuit кабелем (`LinkModem`, `modem_N`, `peripheral.events()` в `loop()`) в моде остаётся.
  - `sublevel`: из `phys`; моторы `synaxis_dynamic_motor`: шина `Yaw`/`Pitch` (каждый вызов ждёт шаг, как в CC);
  - режимы как раньше: кресло от третьего лица (`f5` кресла = `thirdPersonView`) — AUTO по взгляду; от первого лица — SCOPE, ручная наводка осями `lx`/`ry`. Прицел (пост из `HW.sightPosts`) — AUTO по его `gaze`, взгляд считается от дульного среза. Лафет в прицеле наводчика не видит: `ChairViews` берёт только камеру сидящего. Пробел и крутилка там читаются с прицела (`b2`, `rx`), дальность траектории — дальность канала, как он её показывает: каждый шаг берётся точка `s<n>_point`, пока `s<n>_range` ≥ 0 (кнопка лазера канала — пробел). Лазер лафета и крутилка в прицеле не работают;
  - `rednet` между программами — почтовый ящик в Lua;
  - `string.format` переписан на Lua.
  - **`sleep` программ — одно событие `luacuit_step` за шаг, не таймер CC.** Первая версия в игре упала: `Luacuit exceeded the wall-clock limit (250 ms)`. В CC каждый `sleep` создаёт таймер, и событие каждого таймера будит все ждущие корутины. Корутина LuaJ — поток Java, и за шаг набиралось ~460 переключений потоков. С одним событием за шаг их ~30. AR-интерфейс рисуется раз в 0,1 с (~400 вызовов за кадр).
  - **Подменённая периферия должна ждать тик, как в CC.** `motorLoop` 1_aim_hull не спит, если `stab.setRatio` прошёл: в CC этот вызов сам ждёт тик. Пока `setRatio` возвращался сразу, цикл крутился внутри одного шага, пока ratio менялся, и при движении мышью пробил лимит в 2,5 млн инструкций. На стенде с поворотом корпуса было до 17 оборотов цикла за шаг, после правки — 1. То же правило для всех заглушек: `busMotor`, `LOOK`, `sublevel` тоже ждут тик.
  - **`clockScale = 1` в обеих программах.** `os.clock` в режиме CC считает тики игры. Калибровка по `os.epoch` при лаге сервера дала 0,5 (лог `hull_jumps.txt` 2026-12-09 21:35), и все скорости наведения стали вдвое медленнее.
  - **Своя баллистика пробивала лимит инструкций.** Решатель 1_aim_hull прогонял снаряд по тикам, до ~200 тыс. тиков на решение, и скрипт упал через 1,5 с: `Luacuit exceeded the instruction limit (2500000)`. Сначала расчёт делили по шагам, теперь его делает мод.
  Стенд на LuaJ из jar Synaxis с заглушками (лафет решает выстрел в пустоте): шаг ~13 тыс. инструкций в среднем, максимум 36 тыс. (было 270 тыс.), до 6 мс; память 0,2 МБ в среднем и до 0,5 МБ за шаг (было 3,5 МБ). **[проверить в игре]**
- **`string.format` в LuaJ Synaxis не знает точность**: `("%.1f"):format(2.77)` даёт `2.77`, флаг `+` тоже не работает. Округлять самим (`math.floor(v * 10 + 0.5) / 10`).
- **Чего не хватает LuaJ Luacuit, доставляем:** `bit32` (`Bit32Lib` из LuaJ), `utf8` (свой на Lua), в `debug` — заглушки `getinfo`, `getlocal`, `getregistry`, `getmetatable` для `cc.expect` и `cc.internal.exception`.
- **Лимиты.** Шаг Luacuit ограничен по инструкциям и времени (Synaxis). Программа, которая долго считает без ожидания, упадёт так же, как в CC «Too long without yielding», только раньше. Сброс тёплой VM Synaxis (новый скрипт, перезапуск мира) — перезагрузка программы.
- **Периферия.** Своя `peripheral` (кабель), к ней `getName(wrapped)` и `find(type, filter)` с функцией-фильтром, как в CC. Объекты с методами в ответах (ручки файлов и т. п.) превращаются в таблицы функций.

## Компьютер CC как Luacuit

Решено 2026-12-08: Luacuit и компьютер CC общаются и заменяют друг друга.

- **Кабель держит и компьютер.** Кабель ловит клик раньше блока (`onItemUseFirst`), иначе компьютер открыл бы терминал. Конец «скрипта» у кабеля — Luacuit или компьютер CC (любой `AbstractComputerBlockEntity`: компьютер, продвинутый, черепаха). Кабель между двумя такими блоками (Luacuit ↔ компьютер, компьютер ↔ компьютер, Luacuit ↔ Luacuit) — проводная связь: на каждом конце он виден как модем `modem_N` (`LinkModem`, своя сеть пакетов CC на два конца, без предела дальности и через тела). По нему работают `rednet` и `modem.transmit`; встроенный беспроводной модем Luacuit называется просто `modem`. Периферии на кабелях компьютера подключаются, как через проводной модем: события (`monitor_touch` и т. п.) идут с именем кабеля, есть `peripheral` и `peripheral_detach`, диски монтируются.
  - **Кабель к прицелу тянет и его привязки** (2026-12-09). Подключили кабель от Luacuit или компьютера к нашему прицелу — в тот же клик проложены кабели ко всем блокам, привязанным к прицелу (`SightBlockEntity.links()`: каналы, подшипники, орудия, пулемёты, резисторы). Каждый со своим именем, грань — первая, на которой у блока есть периферия. Блоки без периферии CC и уже подключённые пропускаются. В строке над хотбаром: имя кабеля прицела и `+ N` проложенных привязок. Снимается, как всегда, Shift+ПКМ по блоку.
  - API `cable` (`getNames`, `isPresent`, `getType`, `hasType`, `getMethods`, `call`), а `rom/autorun/modernarsenal_cable.lua` из нашего jar добавляет кабели в `peripheral`. Поэтому `peripheral.wrap("monitor_0")` и `peripheral.find(...)` видят их рядом со сторонами.
- **Шина и тело, как у Luacuit.** На каждом компьютере есть API `bus` и `phys`:
  - `bus.read(устройство, порт [, по умолчанию])` и `bus.write(устройство, порт, значение)` — устройства Synaxis по Device Name на теле компьютера и телах, соединённых с ним шарнирами (как у Luacuit); `write` возвращает число устройств, которым записал; `bus.subscribe` ничего не делает;
  - `phys.position`, `positionCenter`, `positionCenterModel`, `velocity`, `angularVelocity`, `quaternionToWorld`, `mass`, `inertia`.
  - Работает в домене тика (`GAME_TICK`) на серверном потоке, как Luacuit, который считает по тикам. В физическом подшаге компьютер не работает.
  - Значения: число, булево, вектор `{x, y, z}`, кватернион `{x, y, z, w}`. Векторы — таблицы, а не `Vector3d` Luacuit: `v.x` работает, а `q:transform(v)` нет.
  - Входов и выходов Cimulink (`input`/`output`, провода) и `state` у компьютера нет.
- **Rednet.** У каждого Luacuit есть встроенный беспроводной модем CC под именем `modem` (дальность обычного модема, каналы, `modem_message`). Sable переносит позицию модемов на телах в мир (`WirelessNetworkMixin`), как для блоков-модемов CC. В режиме CC `rednet.open("modem")`, `rednet.send`, `rednet.receive`, `rednet.broadcast` работают как на компьютере (`rednet.run` идёт параллельно с `main`). В `loop()` модем доступен через `peripheral.call("modem", "transmit", ...)` и `peripheral.events()`.
- **Один скрипт на обоих.** Программа в `function main() ... end` идёт и в Luacuit (режим CC), и на компьютере, если в конце написать `if shell then main() end` (`shell` есть только на компьютере). Пример — насос топлива `Desktop/CC/3_pump_mk2.lua`.
- **Перекачка между перифериями на кабелях** (`pushFluid`, `pullFluid`, `pushItems`), проверено 2026-12-09 насосом. Цель ищется по имени через `IComputerAccess.getAvailablePeripheral` той периферии, у которой вызван метод (`FluidMethods.pushFluid` → `extractHandler` → `GenericPeripheral.getTarget()`, байткод CC 1.120.0). У кабелей это `Access` хоста, а он видит только кабели этого компьютера или Luacuit. Если имени нет среди кабелей, `CableAPI.Access` ищет его у самого компьютера: сторона (`ServerComputer.getPeripheral`) и периферии проводных модемов на сторонах (`WiredModemPeripheral.getNode().getElement()` → `WiredModemElement.getRemotePeripherals()`), только на серверном потоке. Так периферия на кабеле видит ванильные. Обратно ванильная периферия имён кабеля не знает (её `IComputerAccess` — обёртка CC), поэтому скрипт в этом случае зовёт `pullFluid` у цели на кабеле (так сделано в насосе).

## Потоки и лимиты

- `capture` берёт неизменяемый снимок кабелей этого Luacuit: имена, типы, методы, кэш, готовые тикеты, события. Пишет его серверный поток, читает поток Luacuit.
- `apply` в любом домене только кладёт вызовы в потокобезопасную очередь этого Luacuit. Очередь разбирается в `ServerTickEvent.Post` на серверном потоке, и там же вызываются методы CC. Физический поток CC никогда не трогает.
- Лимиты на один Luacuit, все в конфиге:
  - не больше 64 вызовов за тик;
  - не больше 256 записей в кэше;
  - не больше 64 тикетов в ожидании;
  - ответ не больше 64 КБ, иначе ошибка.
- Если `callback` после yield просит событие, которого нет (не `task_complete`), вызов ждёт его до 100 тиков в очереди событий Luacuit, потом истекает с ошибкой. Так работают методы, которые ждут ответа устройства.
- `attach`/`detach` периферии зовутся, когда кабель ставят или снимают и когда Luacuit загружается или выгружается, как это делает CC. `getID()` возвращает постоянный номер Luacuit, `getAttachmentName()` — имя периферии в скрипте.
- `mount` и `mountWritable` возвращают `null`: диска у Luacuit нет.

## Где в коде

- `synaxis/cable/` — сам кабель, без импортов CC (на него ссылаются миксин Sable и схематики):
  - `LuacuitCables` (SavedData уровня);
  - `CableItem`;
  - `CableSyncPacket` и `CableView` — копия кабелей у клиента;
  - `CableRenderer` — провод, пока кабель в руке;
  - `Cables` — регистрация. Включает кабель модуль CC и даёт ему тип периферии на грани.
- `mixin/sable/SubLevelAssemblyHelperMixin` — перенос концов при сборке тела.
- `compat/sableschematic/CableEvent` — кабели в схематиках.
- `compat/computercraft/luacuit/`:
  - `PeripheralExtension` — `LuacuitExtension`: capture, apply, таблица `peripheral`, запуск режима CC;
  - `CcMachine` — окружение компьютера для API CC (`os`, `fs`, `term`, `redstone`), таймеры, события, ожидающие вызовы через `globals.yield`;
  - `resources/data/modernarsenal/lua/ccmode.lua` — загрузка режима CC: ROM-API, `load`/`require`/`sleep`/`print`, встроенный `loop()` с корутиной `main`;
  - `PeripheralHosts` / `PeripheralHost` — периферия одного Luacuit: подключение (attach/detach), очередь вызовов, кэш опросов, тикеты, задачи главного потока (`task_complete`), события, наши `ILuaContext` и `IComputerAccess`;
  - `CcPeripherals` — поиск периферии и методов (внутренние классы CC);
  - `LuaValues` — перевод LuaJ ↔ Java;
  - `LuacuitModem` — встроенный беспроводной модем Luacuit (`WirelessModemPeripheral` CC).
- `compat/computercraft/computer/` — компьютер CC: `BusAPI`, `PhysAPI` (через `ComputerBody`: `CimulinkGameServices.queryOwnerClusterPlantPorts`, `readPlantOutput`, `writePlantInput`, `bodyPhysics`), `CableAPI`; регистрация — `ComputerCraftAPI.registerAPIFactory` в `ComputerCraftCompat`.
- `resources/data/computercraft/lua/rom/autorun/modernarsenal_cable.lua` — кабели компьютера в `peripheral`.
- Импорты LuaJ берутся из `com.verr1.synaxis.shadow.org.luaj.vm2`.

Внутренние классы CC (`ServerContext`, `PeripheralMethod`, `impl.Peripherals`) могут поменяться с версией CC. Они держатся в одном классе `CcPeripherals` и записаны в [MODS.md](MODS.md).

## Этапы

1. Кабель (предмет, хранение, синхронизация, рендер), перенос при сборке тела и в схематиках. Написано.
2. `peripheral.*`: опрос, `send`/`result`, `getNames`/`getType`/`getMethods`/`find`. Написано.
3. События, yield-методы, `os`. Написано.
4. Режим CC: программа-корутина, ожидающие вызовы, API CC на своём окружении, ROM-библиотеки, объекты с методами в ответах.

## Проверить при реализации

- В каком потоке зовётся `capture` для `PHYSICS_SUBSTEP_CONTROL` и успевает ли снимок обновиться между подшагами.
- Как Luacuit переживает перезагрузку скрипта: тикеты и кэш, видимо, привязываются к `LuacuitInstanceId`.
- Вывод ошибок CC в консоль Luacuit (`session.print`).
- Блок Luacuit: класс и тип блока, по которому кабель узнаёт Luacuit (эндпоинт Cimulink с видом `luacuit`, `LuacuitKinds`).
