# Архитектура

Мод делится на **модули**. Модуль — это пакет со своими блоками, данными, конфигом, клиентской частью и лицом в Synaxis. Модули стоят на общей основе: ядро, слой Synaxis и загрузчик интеграций.

Всё о чужих модах ниже прочитано из байткода jar сборки 2026-11-25: Synaxis 1.6.3, CBC 5.11.7, Vestalihy 2.5.6, CBC Modern Warfare 0.0.6v, Mianbao 2.7.0. Непроверенное помечено **[сверить]**.

## Порядок модулей

| # | Модуль | Пакет | Зачем | Зависит от |
|---|---|---|---|---|
| 0 | Основа | `core`, `synaxis`, `registry` | загрузка модулей, слой Synaxis, данные, сеть | — |
| 1 | **Optics** | `optics` | прицелы, режимы (день, ночь, тепло), кратность, сетки, дальномер, вид из прицела | основа |
| 2 | **Ecosystem** | `ecosystem` | моды сборки становятся устройствами Synaxis; Lua-библиотеки; мост CC; готовые схемы Circuit | основа |
| 3 | **Armor / ERA** | `armor`, `armor.era` | профили брони, отображение, динамическая защита, которая различает боеприпасы | основа; Ecosystem для CBC |
| — | дальше | `fcs`, `vehicle`, `logistics` | СУО, модули машины, снабжение (FEATURES B, C, F) | 1–3 |

Optics идёт первым: он опирается только на Synaxis и сразу даёт игроку видимый результат. Ecosystem растёт вместе с ним (дальномер и прицел — первые устройства шины). Armor/ERA работает на сервере и почти не пересекается с первыми двумя.

## Раскладка пакетов

```
dev.modernarsenal
├─ ModernArsenal.java          @Mod: конфиги, регистры, запуск модулей
├─ MAConfig.java               STARTUP-конфиг (вкл/выкл модулей и интеграций)
├─ core/                       без импортов чужих модов
│   ├─ module/                 MAModule, Modules (порядок, включение)
│   ├─ data/                   общий reload-listener JSON-данных с условиями
│   └─ math/                   векторы, углы, кватернионы, фильтры (тестируется JUnit)
├─ registry/                   общие DeferredRegister'ы; модули добавляют свои записи
├─ network/                    регистрация пакетов (PayloadRegistrar), общие кодеки
├─ synaxis/                    слой над Synaxis
│   ├─ BlockPlantPort, PhysicsPlantPort, PlantPorts
│   ├─ device/                 помощники Device API
│   └─ lua/                    регистрация Lua-библиотек (LuacuitExtensions)
├─ mount/                      маунты без саблевела; их блок — в compat/qmodeling
├─ optics/                     модуль 1
│   ├─ block/  client/  data/  device/
├─ ecosystem/                  модуль 2 (сейчас это пакет compat/)
│   ├─ Integrations, CompatModule
│   ├─ cbc/ aeronautics/ tracks/ diesel/ vestalihy/ computercraft/ ...
│   ├─ bridge/                 мост CC ↔ Synaxis
│   └─ blueprints/             готовые схемы Circuit
├─ armor/                      модуль 3
│   ├─ profile/  inspect/  era/
└─ mixin/                      миксины, сгруппированные по целевому моду
```

Сейчас в коде пакет называется `compat/`, а модулей ещё нет. Переложить пакеты — первая задача (ROADMAP, этап 0).

## Основа

### Модули

```java
public interface MAModule {
    String id();                        // "optics", "ecosystem", "armor"
    void init(IEventBus modBus);        // регистры, данные, сеть, адаптеры
    default void initClient(IEventBus modBus) {}  // вызывается только на клиенте
}
```

- `Modules` хранит список модулей в порядке таблицы выше. Модуль можно выключить в STARTUP-конфиге (`modules.optics = true`). Выключенный модуль ничего не регистрирует.
- Клиентская часть модуля живёт в `<модуль>/client/`. Её загружает `initClient`, который вызывается из `ModernArsenal` только при `FMLEnvironment.dist.isClient()`.
- Конфиги разделены по модулям: в каждом из `server.toml`, `client.toml` и `startup.toml` есть секция `[optics]`, `[armor]` и так далее.

### Обязательные и необязательные моды

- Synaxis (встроен), Create и Sable обязательны. Их можно импортировать везде, кроме `core/`.
- Остальные моды необязательны: их классы импортируются только в `ecosystem/<мод>/` и в `mixin/<мод>/`. Модуль интеграции загружается рефлексией через `Integrations` после `ModList.isLoaded`.
- Миксины в необязательный мод лежат в своём конфиге `mixins.modernarsenal.<мод>.json`, у которого в `neoforge.mods.toml` указано `requiredMods`. Без этого мода конфиг не применяется.

### Данные

Общий reload-listener читает `data/<ns>/modernarsenal/<тип>/*.json` с условием `neoforge:mod_loaded`. Типы данных:

| Тип | Модуль | Синхронизация клиенту |
|---|---|---|
| `reticle` | Optics | да (рисуется на клиенте) |
| `sight` | Optics | да |
| `armor` | Armor | да (для Jade и инспектора) |
| `munition` | Armor | нет |
| `era` | Armor | нет |
| `device` | Ecosystem | нет; имена портов задаются в коде |

### Слой Synaxis

Synaxis 1.7.0 даёт три точки расширения (подробно в [SYNAXIS.md](SYNAXIS.md)):

1. **Порт шины.** `PlantPortProviders.register(тип BE, фабрика)` регистрируется в common setup. У нас это `BlockPlantPort` (порт на игровом тике) и `PhysicsPlantPort` (порт на подшаге физики, реализует `PhysicsSafePlantPort`, появится вместе с первым портом руля).
2. **Device.** У устройства есть запросы и команды. Регистрируется через `CimulinkWorldRuntimes.forLevel(level).registerDevice(...)`, когда BE загружается, и снимается `retire()`, когда выгружается. В Lua устройство доступно через глобал `device`.
3. **Lua-библиотека.** `LuacuitExtensions.register(id, extension)`. Lua внутри Synaxis — затенённый LuaJ: `com.verr1.synaxis.shadow.org.luaj.vm2`.

Правило: у любого управляемого блока мода сначала появляется лицо в Synaxis (порт или Device), а уже потом, через мост, периферия CC.

Имена:

- тип компонента — `modernarsenal:plant/<модуль>_<блок>`;
- Device Name по умолчанию — короткое имя блока: `sight`, `rangefinder`, `era_panel`;
- порты — `snake_case`, углы в радианах, дальности в блоках.

### Сеть

Пакеты регистрируются через `RegisterPayloadHandlersEvent`: в каждом модуле есть свой класс `<Модуль>Packets`. Состояние, которое видит клиент (режим прицела, кратность, результат лазера), синхронизирует сервер. Клиент присылает только ввод.

---

## Модуль 1. Optics

Подробный проект: [OPTICS.md](OPTICS.md). Кратко:

- По составу прицел похож на Vestalihy: прицел `sight`, каналы оптики `optics_module`, коннектор, переключение каналов.
- Прицел — блок Synaxis (`OnPhysicsBodyBlockEntity`: имя устройства, экран настроек на Shift+ПКМ). У него до 4 постов: канал оптики со своими подшипниками, чувствительностью и состоянием привода; наводит пост того канала, через который смотрят.
- **Принцип другой:** мышь двигает взгляд L, а прицел сам доводит ствол до точки взгляда: считает доворот каждого подшипника и плавно крутит приводы. Режим взгляда бывает мировой или относительный.
- Вид MTC: камера по стволу, картинка советского прицела (текстуры из Vestalihy), кружок взгляда с полоской от центра. WT — позже, опцией.
- Геометрию даёт интерфейс `GunKinematics`: к прицелу подвязаны подшипники башни и пушки, он считает точку цели (взгляд × дальность) и угол доворота каждого подшипника `e_x`, `e_y`. Реализации:
  - `BearingKinematics` — моторы Synaxis и подшипник Aeronautics, позы тел из Sable Companion;
  - `CannonMountKinematics` — обычный лафет CBC, живёт в `ecosystem/cbc/`.
- Калибровки нет: всё берётся из подвязанных объектов (ось ствола из орудия CBC, оси и углы из подшипников). Мод сам крутит только подвязанные Kinetic Resistor: регулятор (постоянная скорость наводки до цели, остановка по прогнозу с выученными задержкой и выбегом, дробный последний тик, защита от раскачки, контур по скорости подшипника, автоопределение знака) пишет в них `ratio`. Всё остальное — ручная схема игрока по углам с шины и сигналам провода.
- Для ручных схем прицел виден в Synaxis двумя путями:
  - как **источник провода контроллера** (`ControllerSignalSource`, каналы `occupied`, `x±`, `y±`, `zoom_in`, `zoom_out` с силой 0–15, как у кресла);
  - как **порт шины** `optics_sight` (`angle_x/y`, `target_x/y`, `err_x/y`, векторы взгляда и ствола, кратность, режим).
- Взгляд L считает клиент, геометрию, регулятор и все выходы — сервер, по позам тел из Sable и углам подшипников. Если ввод старше 1 с, все выходы сбрасываются в 0.

Что уже есть в сборке и на что опираемся:

| Мод | Что есть | Как используем |
|---|---|---|
| Synaxis 1.7.0 | `ViewSources`, `RenderAimRingEvent` / `DirectionProjection` (кольцо прицела кресла), `ClientAimApi`, провод контроллера (`ControllerSignalSource`, `ControllerWireNetworkManager.setSignal`, каналы `ControllerWireChannels`) | основа |
| Vestalihy 2.5.6 | AimingBlock, OpticsModule, OpticsConnector, сетки ScopeType, тепловизор, перископ; управление скоростью от мыши | образец состава; его прицельный блок подключается адаптером шины (только чтение) |
| CBC Modern Warfare | свои прицелы через «вселение» камеры | проверить, что не конфликтуют |
| Mianbao | дальномеры и прицелы как декор | позже можно сделать функциональными |

---

## Модуль 2. Ecosystem

Задача — сделать Synaxis центром сборки (подробно в FEATURES, раздел S).

### Части

| Часть | Где | Что делает |
|---|---|---|
| адаптеры шины | `ecosystem/<мод>/` | `XxxPlantPort extends BlockPlantPort<BE>`, регистрация `PlantPorts.register(...)` в `init()` интеграции |
| устройства | `ecosystem/<мод>/` | Device для сложного: `gun.fire()`, `gun.ammo()` |
| Lua-библиотеки | `synaxis/lua/` | `geom` (мир ↔ корпус, курс и возвышение), `filter`, позже `ballistics` |
| мост CC | `ecosystem/bridge/` | периферия `synaxis_bus` (`read`, `write`, `list`) и регистры, общие для CC и Luacuit. Заменяет передачу через Jet без руля |
| готовые схемы Circuit | `ecosystem/blueprints/` | наши `.circuit.snbt` (стабилизатор, руление, наводка) кладутся в библиотеку Synaxis `synaxis/cimulink/blueprints/modernarsenal/`. Её читает `CircuitBlueprintFiles.local()`, это клиентская папка игры. Копируются при запуске, если файла ещё нет, и пользовательские не перезаписываются |

### Первые адаптеры

| Блок | Порт | write | read | Домен |
|---|---|---|---|---|
| лафет CBC (Cannon Mount) | `ecosystem_cbc_mount` | `yaw`, `pitch`, `fire` | `yaw`, `pitch`, `assembled`, `loaded` | тик |
| Vestalihy `AimingBlock` | `ecosystem_vestalihy_aiming` | — | `yaw`, `pitch`, `operator`, `optics_index` | тик |
| Wheel Mount (offroad) | `ecosystem_wheel` | `steer`, `brake` | `extension`, `grounded` | подшаг физики |

Каждая строка требует сверки полей BE в jar перед кодом.

### Правила

- Один адаптер — один класс, одна регистрация, одна строка в MODS.md.
- В адаптере только перевод «порт ↔ поле BE». Логику (огонь очередью, стабилизация) пишут в Luacuit или в своём модуле.
- Если поле нельзя записать без миксина, миксин кладётся в `mixin/<мод>/` и в этой таблице помечается «миксин».

---

## Модуль 3. Armor / ERA

### Как броня устроена в CBC

- **Свойства блока:** `BlockArmorPropertiesProvider` с методами `hardness(level, state, pos, recurse)`, `toughness(...)` и `containedBlockStates(...)` — для копикатов и составных блоков. Свойства берутся по блоку через `BlockArmorPropertiesHandler.getProperties(state)` и задаются датапаком. Для своих блоков есть `registerCustomSerializer(block, serializer)`. Копикаты и FramedBlocks CBC обрабатывает сам (`compat/copycats/*`, `compat/framedblocks/*`).
- **Пробитие:** `AbstractCannonProjectile.calculateBlockPenetration(ctx, state, hit)` возвращает `ImpactResult(KinematicOutcome, shouldRemove)`, где исход — `PENETRATE`, `STOP` или `BOUNCE`. Реализации лежат в `AbstractBigCannonProjectile` (там же `impactPower(ctx)`) и `AbstractAutocannonProjectile`. Попадания по Sable-телам идут через `compat/sable/ShellSubLevelImpactCallback`.
- **Динамическая защита в сборке:** `cbcmodernwarfare:era_block` (плиты, ступеньки, цвета). `ERABlock.onProjectileHit` на **любой** снаряд делает одно и то же: удаляет его, вызывает `FlakExplosion` без разрушения блоков и ломает себя. Копикат с материалом ERA повторяет это через миксин. Тип боеприпаса не учитывается, частичного снижения пробития нет. ERA у mianbao (`heavy_era_*`, `light_era_*`) — только модели, логики нет **[сверить]**.

### Наш подход

Два этапа. Первый не меняет игру, второй меняет.

**3a. Профили и отображение (без изменений игры).**

- `armor/profile`: профиль блока = данные CBC (hardness и toughness с учётом формы копиката) плюс наша разметка (материал и класс: RHA, керамика, композит, ERA, Q-workspace).
- `armor/inspect`:
  - подсказка Jade с эффективной прочностью блока под прицелом;
  - бронеинспектор: подсветка машины по прочности и толщине вдоль взгляда (клиент, по синхронизированным данным).

Это закрывает «прочность копиката видна только в игре».

**3b. ERA, которая различает боеприпасы.**

> 2026-12-08: блоки ниже заменены проектом [ERA.md](ERA.md) — элементы не по сетке на узле тела, пресеты вместо блоков под каждую систему. Текст ниже — прежний вариант.

- Свои блоки ДЗ: `era_kontakt1`, `era_kontakt5`, `era_relikt` — плита и «кирпич». Работают и как материал копиката.
- Точка вмешательства — миксин в начало `calculateBlockPenetration` у `AbstractBigCannonProjectile` и `AbstractAutocannonProjectile`, только если блок — наша ДЗ:
  1. класс боеприпаса берётся из данных `munition` по типу сущности или предмета: КЭ, КС, ОФ, ББ;
  2. срабатывание по таблице `era`: снижение пробития (в CBC это скорость и масса снаряда, `massLost`, `damage`), шанс подрыва, увод;
  3. ДЗ взрывается без разрушения ландшафта и переходит в состояние `spent` (пустой контейнер). Перезаряжается на ремонтной станции (FEATURES C3) или вручную;
  4. результат — `PENETRATE` с ослабленным снарядом или `STOP`, по данным.
- ERA от Modern Warfare: в режиме `armor.era.override_mw = true` его блоки обрабатываются нашей логикой (миксин в `ERABlock.onProjectileHit` отменяет удаление снаряда), иначе остаются как есть.
- Лицо в Synaxis: порт `armor_era_panel`, read `spent` — чтобы схема или скрипт знали состояние ДЗ. Позже сводка идёт через ядро машины.

```json
// data/modernarsenal/modernarsenal/era/kontakt5.json
{
  "blocks": ["modernarsenal:era_kontakt5"],
  "vs": {
    "heat":  { "trigger": 1.0, "penetration_mult": 0.4 },
    "kinetic": { "trigger": 0.8, "penetration_mult": 0.75 },
    "he":    { "trigger": 0.3, "penetration_mult": 1.0 }
  },
  "explosion": { "power": 2.0, "break_blocks": false }
}
```

**3c. Броня деталями** (2026-12-15) — проект [ARMOR.md](ARMOR.md): `core/armor` (формы, хорды, пакеты, расчёт остатка) без Minecraft, детали `kind = armor` в узле ДЗ, миксин в `calculateBlockPenetration` по порядку вдоль пути.

### Риски

- **Миксины в снаряды CBC уже ставят:** cbc-realistic-ballistics, cbc_aero_velocity_fix, cbcatfix, cbcmsmwcompat, MW. Перед 3b надо выписать их цели и точки инъекции и взять точку, которая не пересекается (скорее всего `@Inject` в HEAD с отменой только для наших блоков).
- Попадания по Sable-телам идут другим путём (`ShellSubLevelImpactCallback`): ДЗ на машине должна срабатывать и там. **[сверить]**
- Правила ивентов (прочность по полосам) — к нашей ДЗ они не относятся, мод на Vestalis не ставится.

---

## Проверка

- `core/math`, решатели и таблицы ERA — JUnit (`src/test/java`).
- Регистрации — GameTest в dev-окружении, когда там появятся моды сборки.
- Всё, что связано с Synaxis, CBC и Sable, проверяется в MertShpiel (`gradlew deploy` → `mods2`). Признаки в логе: `Integrations on: [...]`, `Synaxis bus adapters registered: N`, `Modules on: [...]`.

## Коллизия деталей со смещением

Каналы, тубусы, пулемёты и приёмник лазера твёрдые там, где нарисованы (`solid/`):

- `OffsetBlockEntity.solids()` — формы детали с поворотом и сдвигом; `Solid.voxels` раскладывает их по клеткам в сетке 1/16;
- своя клетка твёрдая сама (`getCollisionShape`), в каждую соседнюю **пустую** ставится невидимый `part_collider`; клетка с другим блоком и так твёрдая. Блок игрока встаёт на место коллайдера, после сноса коллайдер возвращается (проход раз в 10 тиков);
- физике Sable воксели отдаёт `RapierPhysicsPipelineMixin` через интерфейс `SolidCell`; им же пользуется `era_collider`;
- то, что крутится на маунте (деталь с `Carrier`, папки «Поворот» и «Наклон» модели), для физики Sable — `SolidBody`: `KinematicContraption`, как у контрапшенов Create, коллайдер корпуса со своей позой и без массы. Воксели у него в системе покоя, поэтому поворот не плодит коллайдеров (Sable их не освобождает, номер 16-битный);
- игроки встречают такую деталь в сетке: её клетки перекладываются на проходе, если она ушла дальше 0,1 блока или 4°. Для Sable эти воксели не видны (`Share.carried`);
- общая часть — `Solids` (что твёрдо у блока, по кускам `Piece` с позой или без), владелец — `SolidOwner`: `OffsetBlockEntity`, `MountBlockEntity`;
- снаряды коллайдеры не видят, деталь они встречают через её блок. Выключатель — `physics.solidParts` в серверном конфиге.
