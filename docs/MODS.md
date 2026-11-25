# Моды сборки и связи с ними

Источник: `Vestalis/minecraft/mods` (Create Yans 6.9.4, 127 jar), прочитано 2026-11-25. Версии указаны по `neoforge.mods.toml`.

Обозначения:

- **Связь** — как мы с модом соединяемся: API (вызываем его классы), Данные (JSON, теги, рецепты), Миксин (правим его код), Нет (не трогаем).
- **Сверить** — что ещё не проверено по jar; это первое, что делать перед кодом.
- **В build** — мод уже стоит в `compatJars` в `build.gradle`.

## Ядро

| mod id | Мод | Версия | Роль в экосистеме | Связь | В build |
|---|---|---|---|---|---|
| `create` | Create | 6.0.10 | кинетика, производство, приводы башен | API, Данные | да |
| `sable` | Sable | 2.0.5 | физика sub-level'ов: корпус машины, масса, импульсы, столкновения | API | да |
| `aeronautics_bundled` → `aeronautics`, `offroad`, `simulated` | Create Aeronautics | 1.3.2 | пропеллеры, колёса (Wheel Mount), пружины и подшипники | API | да |
| `createbigcannons` | Create Big Cannons | 5.11.7 | орудия, снаряды, toughness и hardness блоков, пробитие; лафет как устройство шины (S1) | API, Миксин, Данные | да |
| `synaxis` | Synaxis | **1.6.3, встроен в наш jar** (на сервере 1.5.0) | **основа мода**: шина, Luacuit, Cimulink, моторы, кресла, IMU, джеты. Расширения: PlantPort, Device, LuacuitExtension (см. [SYNAXIS.md](SYNAXIS.md)) | API, обязателен | libs/maven |
| `computercraft` | CC:Tweaked | 1.120.0 | компьютеры, периферия | API (периферии) | да |

## Вооружение и боеприпасы

| mod id | Мод | Роль | Связь | Сверить |
|---|---|---|---|---|
| `cbc_realistic_ballistics` | CBC Realistic Ballistics 2.0.5 | физическая траектория: сопротивление, ветер, Кориолис | API: брать predictForces для вычислителя | публичные ли методы, как читать ветер в точке |
| `cbcmodernwarfare` | CBC Modern Warfare 0.0.6v | современные орудия и снаряды | Данные: профили боеприпасов | id снарядов, их параметры пробития |
| `cbcmoreshells` | CBC Military Supplement 3.0.7 | доп. снаряды и калибры | Данные | калибры normal_/extended_ |
| `cbc_at` + `cbcatfix` | CBC: Advanced Technologies 0.1.4c + фикс 1.1.4 | ракеты, пусковые, помощь заряжания; в фиксе есть интеграции с Sable, Radars, Jade, JEI | Данные, API | есть ли наведение ракет; что в его Sable-интеграции |
| `cbc_compact_mount` | Compact Mount 1.2.2 | компактный лафет | Данные | |
| `cbc_aero_velocity_fix` | 1.0.7 | снаряд получает скорость машины | Нет (учитываем в вычислителе) | |
| `cbcmsmwcompat` | 2.1.3 | совместимость Military Supplement и Modern Warfare; лог «direct hit sweep AABB» | Нет | |
| `ritchiesprojectilelib` | 2.1.2 | загрузка чанков под снарядами CBC | Нет | |
| `shaolib`, `shaolib_munitions` | 0.1.1 / 0.1.0 | библиотека боеприпасов | Данные | что добавляет |
| `vestalihy` | Vestalihy 2.5.6 | прицелы и камеры, ПЗРК «Верба» | API: тепловизор и прицел для СУО | API камеры |
| `mianbaos_modernwarfare` | Mianbao's ModernWarfare 2.7.0 | броня и декор MW, лазерный дальномер, оружейная станция, люки | Данные; «оживить» дальномер и станцию | есть ли у дальномера логика или это только декор |
| `mianbao_sable_explosion_compat` | 1.2.9 | взрывы mianbao через Sable | Нет | |

## Броня

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `rha`, `rha_plus` | RHA 1.0.3 + RHA+ 1.0.4 | катаная броня, бронестёкла-копикаты | Данные: профиль брони (у RHA нет данных CBC) |
| `s_a_b` | s_a_b 1.4.3 | композит и двойная сталь (их данные CBC ссылаются на несуществующий тег) | Данные: свой профиль поверх |
| `arcon` | Create: Armored Constructs 1.05-pre 2.19 | hull_nickel, rolled, titanium, aluminum, ceramic, boron | Данные |
| `blast_resistance_control` | 1.0.0 | взрывостойкость грунта | Нет |

Copycats+ и FramedBlocks меняют эффективную прочность множителем формы: блок 1, ступенька 0.75, плита и склон 0.5, слои по количеству. Это свойство профиля брони, его надо учитывать в расчёте (см. FEATURES → A1).

## Ходовая и физика

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `tracks` + `tracks_plus_fix` | Tracks+ 1.0.6b7 | гусеницы и подвеска, Suspension Key | Данные: модуль «ходовая»; повреждение |
| `bits_n_tracks` | Bits'n'Tracks CE 3.0.0-dev | физические катки и траки | Данные |
| `big_tires_scaler` | Create Scalable Wheels 1.2.3 | масштаб колёс | Нет |
| `aeronautics_utility_objects` | Transmission & Linkage 0.2.8 | шарниры и гидроцилиндры между телами | Нет |
| `suspack`, `struts` | 1.0.6 / 1.3.1 | детали подвески | Нет |
| `let_it_walk` | 0.1.4 | шагающие механизмы | Нет |
| `cavwb` | Variable Weight Block 1.0.0 | балласт | Нет |
| `aeronautics_gforce` | Sable G-limit 1.0.0 | ограничение перегрузок 3/2/6 G | Нет (иметь в виду при отдаче) |
| `sable_beyond`, `sable_nc`, `sable_honey_welder_fix`, `sable_beyond_fluid_safety`, `sable_autonomous_chunk_loader` | аддоны Sable | QoL, сварка тел, жидкости, чанки | Нет |
| `sablemassview` | 1.0.0 | масса и центр тяжести | Нет (в бронеинспекторе показать своё) |
| `sable_schematic_api` | Sable Photomancy 1.0.1 | схематики Sable | API: техосмотр по схематике |

## Двигатели и энергия

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `createdieselgenerators` | Diesel Generators 1.3.15 | дизель, топливо | Данные: модуль «двигатель», расход топлива |
| `tfmg` | TFMG 1.3.3a | сталь, нефть, двигатели, взрывчатка | Данные: общие теги |
| `createaddition` | Create Crafts & Additions 1.7.0 | электричество | Данные |
| `createpropulsion` | Create Propulsion 1.1.5 | двигатели для Sable | Данные: модуль «двигатель» |
| `aeroengineering` | AeroEngine 1.3.0 | авиадвигатели | Данные |
| `aeroworks` | Aeroworks 1.5.0 | авиа-детали, есть связь с drivebywire | Нет |
| `compactflap`, `copycat_aeronautics_sails` | | закрылки, паруса-копикаты | Нет |

## Управление и электроника

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `advancedperipherals` | 0.7.61b | периферия CC | Нет |
| `neoperipheral` | 1.4ve | методы CC для Synaxis (setPID и др.), под 1.5.0 | Проверить на 1.6.3; заменяется мостом S4 |
| `cc_sable` | 1.3.4 | CC внутри Sable | Нет |
| `cc_ar` | 0.2.1 | AR-очки для CC | API: выводить HUD СУО |
| `sable_cc_tick_sync` | 1.6.4 | компьютеры на шаге физики | Нет (учитывать тайминг) |
| `synaxis_patchpack`, `synaxisplus` | 1.0.0 / 1.0.5 | камера, хелперы CC, фикс прицела кресел; писались под Synaxis 1.5.0 | Проверить на 1.6.3 (S8) |
| `drivebywire` | 0.3.0 | хабы управления Create + Sable | Сверить |
| `create_tweaked_controllers` | 1.2.7 | геймпад-контроллеры | Нет |
| `createendertransmission` | 2.1.1 | беспроводная передача вращения и сигналов | API: канал для дата-линка |

## Обшивка и декор

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `copycats` | Copycats+ 3.0.9 | формы-копикаты | Данные: множители формы для брони |
| `framedblocks` | FramedBlocks 10.6.1 | формы; Sable сталкивает их как полные кубы | Данные |
| `qmodeling` | qModeling 2.0.6rp | Q-обшивка (workspace: CbcToughness ≤ 2) | Нет (в бронеинспекторе считать «дырой») |
| `dndecor`, `createdeco`, `interiors`, `create_connected`, `bits_n_bobs`, `railways` | | декор и функциональные мелочи | Нет |

## Не влияют на геймплей

Производительность и интерфейс: Sodium и Extra, Iris, ImmediatelyFast, ModernFix, Lithium, FerriteCore, EntityCulling, MoreCulling, Distant Horizons, Dynamic FPS, Create Better FPS, gbf, Flerovium, Saturn, Jade, JEI, Controlling, Searchables, Mouse Tweaks, Xaero's, chat_heads, voicechat, skin-моды, justzoom, nowheel, crawlondemand.

Библиотеки: architectury, cloth-config, YACL, curios, geckolib, kotlinforforge, kubejs + rhino, ldlib2, moonlight, creativecore, veil, azimuth, konkrete, lmft, packetfixer, alltheleaks, server_crash_guard, touys, rollingtones, snassets.

Jade нужен как API: подсказка с бронёй блока (FEATURES → A2).

## Как добавить мод в работу

1. Сверить его API по jar (skill `mod-check`, `javap`).
2. Добавить шаблон имени jar в `compatJars` в `build.gradle`.
3. Если нужен код: создать `compat/<мод>/<Мод>Compat.java` и запись в `Integrations.ENTRIES`; если хватает данных, положить JSON с условием `neoforge:mod_loaded`.
4. Обновить строку в этой таблице.
