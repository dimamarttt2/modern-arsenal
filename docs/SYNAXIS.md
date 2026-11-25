# Synaxis: основа мода

Мод полностью зависит от Synaxis и везёт его внутри себя (jar-in-jar, `libs/maven/com/verr1/synaxis/1.6.3`). Главная задача — развить экосистему Synaxis: научить шину, Luacuit и Cimulink работать с остальными модами сборки. Автор Synaxis (Rew1nd) сам делает это только для Create, simulated и камер.

Прочитано из байткода `synaxis-1.6.3.jar` 2026-11-25. Синтаксис скриптов Luacuit описан в skill `synaxis-lua` (`reference.md`, по 1.5.0).

## Версия и встраивание

- 1.6.3 лежит в `libs/maven` и попадает в `META-INF/jarjar` нашего jar с диапазоном `[1.6.3,)`. Если рядом стоит более новый Synaxis, NeoForge возьмёт его, а наш вложенный пропустит.
- Сервер Vestalis сидит на 1.5.0. Когда в инстанс попадает наш мод, Synaxis в нём становится 1.6.3, поэтому с Vestalis наш мод несовместим вдвойне.
- Аддоны Synaxis из сборки (synaxis_patchpack, synaxisplus, neoperipheral) писались под 1.5.0. Их работу с 1.6.3 надо проверить.
- Лицензия противоречива: в `mods.toml` Synaxis стоит «All Rights Reserved», а в jar лежит `META-INF/LICENSE.txt` Apache 2.0. Для своей сборки это неважно. Перед публичным релизом надо сохранить LICENSE внутри (Apache это требует) и лучше спросить автора.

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
- Схема портов задаётся так: `ComponentSchema.of(List<PortDef.input(..)>, List<PortDef.output(..)>)`. Типы: `SignalType.REAL / BOOLEAN / VEC3 / QUATERNION / POSE / TWIST`.
- Адрес: `EndpointAddress.of(level, pos).withBody(SynaxisPhysics.bodyAt(level, pos))`.

У нас это `dev.modernarsenal.synaxis.BlockPlantPort` (база) и `PlantPorts.register(...)` (очередь до common setup).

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

## Что Synaxis уже связывает сам

| Мод | Устройство |
|---|---|
| Create | Rotation Speed Controller (`target_speed` / `current_speed`), Speedometer |
| simulated (Aeronautics) | Gimbal Sensor, Nav Table, Swivel Bearing, Velocity Sensor |
| камеры | ExternalCameraHook |
| Sable Blueprint | сварка, no-contact, провода кресла в схематиках |

Остальное в сборке Synaxis не видит. Это наш список работ (FEATURES → S1).

## Известные пробелы самого Synaxis

Найдены в работе над машинами пользователя, по 1.5.0. Для 1.6.3 надо перепроверить.

- Luacuit не может приложить силу к телу (`phys` только читает).
- На шине нет Joint Gain мотора, смещений точки шарнира и пределов. Шина не читает `target` мотора.
- Прямого моста CC ↔ Luacuit нет. Пользователь передаёт числа через «регистры» Jet без руля или Kinetic Resistor (упаковка двух 16-битных чисел в `ratio`).
- Время в Luacuit можно считать только шагами: нет часов и нет `os`.
- Шина пустая вне саблевела (на земле).
