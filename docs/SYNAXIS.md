# Synaxis: основа мода

Мод полностью зависит от Synaxis и везёт его внутри себя (jar-in-jar, `libs/maven/com/verr1/synaxis/1.7.0`). Главная задача — развить экосистему Synaxis: научить шину, Luacuit и Cimulink работать с остальными модами сборки. Автор Synaxis (Rew1nd) сам делает это только для Create, simulated и камер.

Прочитано из байткода `synaxis-1.6.3.jar` 2026-11-25; отличия 1.7.0 сверены 2026-12-29 (ниже). Синтаксис скриптов Luacuit описан в skill `synaxis-lua` (`reference.md`, по 1.5.0).

## Версия и встраивание

- 1.7.0 лежит в `libs/maven` и попадает в `META-INF/jarjar` нашего jar с диапазоном `[1.7.0,)`. Если в `mods` лежит отдельный Synaxis, NeoForge берёт его, а наш вложенный пропускает, даже если наш новее (в логе `Attempted to select a dependency jar for JarJar which was passed in as source: synaxis`). Поэтому отдельные `synaxis-1.5.0` и `1.6.3` надо убирать из `mods`: с ними мод не запустится. С 0.37.1 экран ошибки говорит это прямо: старый Synaxis и `synaxis_patchpack` до 1.0.0 включительно объявлены в `neoforge.mods.toml` как `incompatible` с причиной.
- С 0.75.0 тот же jar работает и с отдельным **Synaxis 1.9.0** (ему нужна LDLib2 2.2.42+): сменились только `LuacuitExtension.capture`/`apply` (принимают `LuacuitExtensionContext`), поэтому у наших расширений есть обе формы, а класс контекста для компиляции лежит в `src/stubs` и в jar не попадает. Внутри по-прежнему 1.7.0: аддоны сборки (`control_engineering`, `synaxis_dbw_labels`, а с ними `synaxis_limits`) на 1.9.0 роняют игру.
- С серверами, где стоит Synaxis 1.5.0, наш мод несовместим: клиенту и серверу нужна 1.7.0.
- Аддоны Synaxis из сборки, сверено с 1.7.0 по байткоду (2026-12-29): `synaxis_patchpack` 1.0.0 **несовместим** — его `ClientCameraManagerMixin` обязателен и ищет `renderPose` и `captureRenderedLook`, которых больше нет, игра вылетит. У `synaxisplus` 1.0.5 и `sable-autonomous-chunk-loader` 1.8.1 пропавшие методы помечены `require = 0`: игра запустится, но поправка камеры кресла на Q-сиденье и удержание камеры при подгрузке чанков отключатся. `neoperipheral`, `controllerpass`, `synaxpass` пропавших методов не используют.
- Лицензия противоречива: в `mods.toml` Synaxis стоит «All Rights Reserved», а в jar лежит `META-INF/LICENSE.txt` Apache 2.0. Для своей сборки это неважно. Перед публичным релизом надо сохранить LICENSE внутри (Apache это требует) и лучше спросить автора.

## Что нового в 1.7.0 против 1.6.3

Моторы, шина, Luacuit и Cimulink не менялись. Новое только на клиенте:

- **`api/camera`: источники вида.** `ViewSources.register(приоритет, context -> Optional<ViewSourceFrame>)` вместо `ExternalCameraHook` (тот помечен на удаление и сам зовёт новый). Кадр несёт позу и настройки: `withFirstPerson`, `withFov`, `withSensitivityScale`, `withHiddenHands`, `withCalmView` (без покачивания, тряски от урона и тошноты), `withoutWorldInteraction`. `MainView.current()` отдаёт готовый кадр с проекцией мира на экран. У нас: `OpticsCamera.view` и `GunnerSession.view` через `OpticsCamera.through`. Поворот кресла (`controlRotationMode`, `controlReferenceBody`) берём из контекста, иначе Synaxis перенастроит взгляд игрока.
- **Бинды кресла с Ctrl, Shift, Alt и колесом.** Кнопки теперь сопоставляет `ControlChairChordMatcher.resolveInputs`, а не `ControlChairClientInput.sample`.
- `ConstraintHookDiagnostics`: журнал связей тел, включается `-Dsynaxis.debug.constraintHooks=true`.

## Что нового в 1.6.3 против 1.5.0

1466 классов против 1078. Самое важное для нас:

| Пакет | Что это |
|---|---|
| `foundation/cimulink/game/device/*` | **новая система устройств**: типизированные запросы и команды, снимок на каждый подшаг. В Lua — глобал `device`. Сам Synaxis её пока не использует: это API для аддонов |
| `foundation/cimulink/game/lua/extension/*` | **расширения Luacuit**: свои Lua-таблицы и функции в скриптах |
| `api/camera/*`, `foundation/camera/client/Aim*` | API прицеливания от третьего лица: кольцо прицела, следование камеры |
| `lua/profile/*` | профайлер скриптов Luacuit |
| `LuacuitLuaJcLoader`, `LuacuitVmBackend` | компиляция Lua в байткод (LuaJC) |

Блоки те же, что в 1.5.0: моторы, актуатор, кресло, камера, джет, пропеллер, закрылок, резистор и компоненты Cimulink.

## Три точки расширения

### 1. Устройство шины (PlantPort) — с 1.5.0, стабильно

Чужой block entity становится устройством шины: его видят `bus.read/write` и Plant Proxy.

```java
PlantPortProviders.register(BlockEntityType<?>, (be, endpointId, name) -> Optional<PlantPort>);
```

- Регистрировать нужно в `FMLCommonSetupEvent.enqueueWork`, как Synaxis регистрирует свои адаптеры Create.
- Порт реализует `GameThreadPlantPort` (раз в тик: `applyInput` и `readOutput`) или `PhysicsSafePlantPort` (на подшаге физики: `writePhysicsInput` и `readPhysicsOutput`).
- Luacuit без проводов Cimulink шагает в физическом подшаге и видит только порты, у которых `supportsDomain(PHYSICS_SUBSTEP_*)` (`LuacuitBusSnapshots.supportsRead`). Порт только для `GAME_TICK` для него пустой. Моторы и кресло Synaxis реализуют оба интерфейса. Наш `BlockPlantPort` тоже: в подшаге отдаёт выходы на последний `sync()` (раз в серверный тик) и копит записи до следующего. Сверено по 1.6.3, 2026-12-09.
- Plant Proxy (`PlantProxyKinds.proxyServerTick`) каждый тик заново зовёт `PlantPortProviders.tryCreate`, то есть порт адаптера новый каждый тик. Состояние, которое должно жить дольше тика, хранится в `BlockPlantPort.memory`.
- Схема портов задаётся так: `ComponentSchema.of(List<PortDef.input(..)>, List<PortDef.output(..)>)`. Типы: `SignalType.REAL / BOOLEAN / VEC3 / QUATERNION / POSE / TWIST`.
- Адрес: `EndpointAddress.of(level, pos).withBody(SynaxisPhysics.bodyAt(level, pos))`.

У нас это `dev.modernarsenal.synaxis.BlockPlantPort` (база) и `PlantPorts.register(...)` (очередь до common setup).

Свой блок может держать порт и без провайдера, как кресло Synaxis: `CimulinkWorldRuntimes.forLevel(serverLevel)` → `registerPlantPort(port)` на первом серверном тике, `refreshPlantPort(port)` каждый тик (тело под блоком может смениться), `unregisterPlantPort(endpointId)` в `invalidate`/`remove`. Имена управления кресла: оси `lx` (YAW), `ry` (PITCH), `rx` (ROLL), `ly` (THRUST), кнопки `b0..b31` (`ControlChairButton.serializedName()`, бит = ordinal). Бинды — `ControlChairBindingsProfile` (`toJson`/`fromJson`, `axisBindings(axis).positive/negative().buttonBinding()`, `buttonBindings(btn).primary/secondary()`); глобальный профиль клиента — `ControlChairBindingsStore`, к нему же жёстко привязан `ControlChairBindingsScreen`. У нас: `optics/bus/PortRegistration`, `GazeInputPort`.

Ввод кресла собирает клиент: `ControlChairClientInput.sample` (поток-отправитель, ~частые сэмплы) берёт `ControlChairBindingsStore.current()`, кнопки через `ControlChairChordMatcher.resolveInputs` (`ButtonBindings.primary()/secondary()`), оси через `directionValue(DirectionBinding)` → `analogBinding()` / `buttonBinding()`. Клавиатура при сидении в кресле захватывается `MixinKeyboardHandler` (до ванили доходят только `ClientControlChairManager.isReservedKey` и смена вида). Наши миксины: `ControlChairChordMatcherMixin` (кнопки) и `ControlChairClientInputMixin` (оси) (глушение биндов, которые забрал канал оптики), `ClientControlChairManagerMixin` (клавиши прицела — зарезервированные). Сервер (`ControlChairPlantPort.readPhysicsOutput`, провода `publishControllerWireSignals`) берёт уже готовый кадр сессии.

### 2. Device (1.6.3) — методы вместо портов

`Device<S>`: снимок состояния `S` на подшаг, запросы (query) и команды (command с политикой `LATEST` или `STRICT_SAME_STEP`).

- Тип строится через `DeviceType.builder(id, S.class).query(...).command(...).domains(...).build()`.
- Регистрация идёт в рантайме мира: `CimulinkWorldRuntimes.forLevel(serverLevel)` → `registerDevice(device)`, а возвращённый `DeviceRegistration.retire()` снимает устройство.
- Это подходит для сложных устройств, где порта-числа мало: орудие (`fire()`, `ammo()`, `reloadLeft()`), вычислитель (`solve(range, ...)`), дальномер (`lase()`).
- **Сверить:** как скрипт находит устройство (`device.require(name)`?), видимость по кластеру тел и жизненный цикл при сборке и разборке sub-level'а.

### 3. Lua-расширение Luacuit (1.6.3)

```java
LuacuitExtensions.register(ResourceLocation, LuacuitExtension);
```

У расширения есть `installDefinition` (для `define()`), `installRuntime` (для `loop()`), а также `capture` и `apply`: команды из скрипта применяются в нужном домене исполнения.

Так в Luacuit появляются свои библиотеки без блоков: `ballistics.solve(...)`, `armor.*`, `vec.*`.

Lua внутри Synaxis — затенённый LuaJ (`com.verr1.synaxis.shadow.org.luaj.vm2`), поэтому импорты должны идти оттуда.

Как идёт шаг (сверено 2026-12-08):

1. `capture(EvalContext, CimulinkExecutionOwner)` — снимок в потоке домена.
2. Скрипт идёт асинхронно (`AsyncLuacuitExecutionService`) и читает снимок через `session.extensionData(ext)`.
3. Команды уходят через `session.writeExtension(ext, target, value)`. На одну цель хранится одна запись: повторная запись в ту же цель заменяет прежнюю. Лимит записей за шаг — `max_bus_writes`.
4. `apply(cmd, ctx)` применяет их в домене (`GAME_TICK` или `PHYSICS_SUBSTEP_CONTROL`).

Исходник Luacuit (`cimulink/luacuit/source`) хранится `SynaxisCodecs.chunkedUtf8String(2 МБ)`: до 30720 байт UTF-8 — строка, длиннее — `{format: "synaxis:chunked_utf8_string", byte_length, chunks: [строки ≤ 30720 байт]}`. Сверено по 1.6.3, 2026-12-09.

Позиция Luacuit — `owner.address().pos()`. Профиль `CIRCUIT_EMBEDDED` (Lua внутри схемы) не даёт шину и беспроводку.

## Что Synaxis уже связывает сам

| Мод | Устройство |
|---|---|
| Create | Rotation Speed Controller (`target_speed` / `current_speed`), Speedometer |
| simulated (Aeronautics) | Gimbal Sensor, Nav Table, Swivel Bearing, Velocity Sensor |
| камеры | `ViewSources` |
| Sable Blueprint | сварка, no-contact, провода кресла в схематиках |

Остальное в сборке Synaxis не видит. Это наш список работ (FEATURES → S1).

## Известные пробелы самого Synaxis

Найдены в работе над машинами, по 1.5.0. Для 1.6.3 надо перепроверить.

- Luacuit не может приложить силу к телу (`phys` только читает).
- На шине нет Joint Gain мотора, смещений точки шарнира и пределов. Шина не читает `target` мотора.
- Шину не из Luacuit (у нас — компьютер CC) читают и пишут через `CimulinkWorldRuntimes.forLevel(level).runtime().gameServices()`: `queryOwnerClusterPlantPorts(owner, имя)` с `CimulinkExecutionOwner(EndpointId.random(), EndpointAddress.of(level, pos).withBody(body), body, якорь, физика)`, затем `readPlantOutput`/`writePlantInput(GAME_TICK, endpointId, порт, значение, runtime.tick())`; порты — `PlantCapabilities.readableOutputs/writableInputs`. Тело — `SynaxisPhysics.bodyAt(level, pos)`, физика — `bodyPhysics(body)` → `new LuacuitPhysSnapshot(якорь, физика)`. Сверено по 1.6.3, 2026-12-08.
- Прямого моста CC ↔ Luacuit в самом Synaxis нет. Пользователь передаёт числа через «регистры» Jet без руля или Kinetic Resistor (упаковка двух 16-битных чисел в `ratio`). Наш проект — [LUACUIT_CC.md](LUACUIT_CC.md).
- Время в Luacuit можно считать только шагами: нет часов и нет `os`.
- Шина пустая вне саблевела (на земле).
