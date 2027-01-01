# Моды сборки и связи с ними

Источник: jar сборки, прочитано 2026-11-25. Версии указаны по `neoforge.mods.toml`.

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
| `offroad` (внутри `aeronautics_bundled`) | 1.3.2 | крепление колеса и шины | Своё крепление `modernarsenal:wheel_mount` — наследник `WheelMountBlock`/`WheelMountBlockEntity` (2026-12-25, по байткоду). NBT и состояния те же, поэтому конвертация — замена `offroad:wheel_mount` на `modernarsenal:wheel_mount` в палитре и в `id` блок-энтити; ключ Tracks+ и его рендер работают (смотрят на класс). Аэровское колесо проваливается, потому что ищет землю 3 лучами из центра (попадание ближе 0.05 и выше центра отбрасывает) и не имеет упора в конце хода. Наше: 10 лучей по дуге и ширине шины + 3 на стены, свои тела (`getConnectedChain`) не видит; в пределах хода силы offroad в точке offroad, дальше — жёсткий контакт с учётом импульсов других колёс за подшаг (`Pending`; без него 8+ колёс подбрасывают машину). Контакт считается там, где колесо нарисовано: при `Longitudinal` ≠ 0 точка сил offroad лежит дальше наружу. Импульсы идут через очередь offroad, их режет `sable-g-limit` (торможение ≤ `max_linear_g`/1.5 от массы тела с креплением) | `compat/offroad`, миксин-accessor | да |
| `drivebywire` | 0.3.0 | провода вместо редстоуна | Тормоз нашего колеса: `WireRedstoneCompat.getSignalIncludingReverseWire` | `compat/drivebywire` | да |
| `createbigcannons` | Create Big Cannons | 5.11.7 | орудия, снаряды, toughness и hardness блоков, пробитие; лафет как устройство шины (S1) | API, Миксин, Данные | да |
| `synaxis` | Synaxis | **1.7.0, встроен в наш jar** (на сервере 1.5.0) | **основа мода**: шина, Luacuit, Cimulink, моторы, кресла, IMU, джеты. Расширения: PlantPort, Device, LuacuitExtension (см. [SYNAXIS.md](SYNAXIS.md)) | API, обязателен | libs/maven |
| `computercraft` | CC:Tweaked | 1.120.0 | компьютеры, периферия | API (периферии): `PeripheralCapability.get()` (BlockCapability, NeoForge), `IPeripheral`, `@LuaFunction(mainThread)` — сверено по jar; прицел = `modernarsenal_sight`; **внутреннее** (может сломаться с версией): `ServerContext.get(server).peripheralMethods().getSelfMethods(p)` → `PeripheralMethod.apply(target, ILuaContext, IComputerAccess, IArguments)`, `impl.Peripherals.getGenericPeripheral`, `shared.computer.blocks.AbstractComputerBlockEntity` (кабель к компьютеру), `shared.peripheral.modem.wireless.WirelessModemPeripheral(ModemState, advanced)` (модем Luacuit); публичное: `ComputerCraftAPI.registerAPIFactory(IComputerSystem → ILuaAPI)` (`bus`, `phys`, `cable` на компьютере), ROM из jar дополняется файлами `data/computercraft/lua/rom/...` — см. [LUACUIT_CC.md](LUACUIT_CC.md) | да |

## Вооружение и боеприпасы

| mod id | Мод | Роль | Связь | Сверить |
|---|---|---|---|---|
| `cbc_realistic_ballistics` | CBC Realistic Ballistics 2.0.5 | физическая траектория: сопротивление, ветер, Кориолис | API: брать predictForces для вычислителя | публичные ли методы, как читать ветер в точке |
| `cbcmodernwarfare` | CBC Modern Warfare 0.0.6v | современные орудия и снаряды | Данные: профили боеприпасов | id снарядов, их параметры пробития |
| `cbcmoreshells` | CBC Military Supplement 3.0.7 | доп. снаряды и калибры | Данные | калибры normal_/extended_ |
| `cbc_at` + `cbcatfix` | CBC: Advanced Technologies 0.1.4c + фикс 1.1.4 | ракеты, пусковые, помощь заряжания; в фиксе есть интеграции с Sable, Radars, Jade, JEI | Данные, API | есть ли наведение ракет; что в его Sable-интеграции |
| `cbc_compact_mount` | Compact Mount 1.2.2 | компактный лафет: `CompactCannonMountBlockEntity` реализует CBC `ControlPitchContraption.Block`, орудие — `PitchOrientedContraptionEntity`, ищется рядом по `isAttachedTo` (классы мода не импортируются); подъём от кинетики, `FACING` | Данные, через API CBC | |
| `cbc_aero_velocity_fix` | 1.0.7 | снаряд получает скорость машины | Нет (учитываем в вычислителе) | |
| `cbcmsmwcompat` | 2.1.3 | совместимость Military Supplement и Modern Warfare; лог «direct hit sweep AABB» | Нет | |
| `ritchiesprojectilelib` | 2.1.2 | загрузка чанков под снарядами CBC | Нет | |
| `shaolib`, `shaolib_munitions` | 0.1.1 / 0.1.0 | библиотека боеприпасов | Данные | что добавляет |
| `vestalihy` | Vestalihy 2.5.6 | прицелы и камеры, ПЗРК «Верба» | API: тепловизор и прицел для СУО | API камеры |
| `mianbaos_modernwarfare` | Mianbao's ModernWarfare 2.7.0 | броня и декор MW, лазерный дальномер, оружейная станция, люки | Данные; «оживить» дальномер и станцию | есть ли у дальномера логика или это только декор |
| `mianbao_sable_explosion_compat` | 1.2.9 | взрывы mianbao через Sable | Нет | |
| `create` (контрапшены) | Create 6.0.10 | детали на собранном контрапшене: `AbstractContraptionEntity.getContraption().getBlocks()`, `toGlobalVector`/`applyRotation`/`reverseRotation`, `ContraptionHandlerClient.getRayInputs`/`rayTraceContraption` (Sable правит их миксином `ContraptionHandlerClientMixin`), `Contraption.resetClientContraption`, `getBlockEntityClientSide`. `ContraptionBlockChangedPacket` меняет только уже имеющиеся блоки и без NBT | API | |
| `create` (коннект-текстуры) | Create 6.0.10, приём из copyfoxies 2.2.1 (только прочитан) | материал на моделях пулемётов: `CTModel.getModelData` → `createCTData(level, pos, state)` спрашивает соседей у `BlockAndTintGetter`, `getQuads(state, side, rand, ModelData, null)` отдаёт квад с UV нужного тайла. Мы не трогаем классы Create (`CTModel$CTData` пакетный), а даём модели поддельный мир из одного материала (`Painted.Joined`) — работает с любой моделью, считающей соседей в `getModelData`. copyfoxies (All Rights Reserved) делает так же для фигурных копикатов: `ExternalCTModel` + карта соседей; код не копируется | клиент | |
| `create` (Flywheel) | Flywheel 1.0.6 внутри Create 6.0.10; Sable 2.0.5 (`compatibility/flywheel`) | станции с моделью рисует `MachineGunVisual`: `AbstractBlockEntityVisual` + `SimpleDynamicVisual`, три `TransformedInstance` (`InstanceTypes.TRANSFORMED`) на основание, люльку и пулемёт и одна на кольцо; меш — `SimpleQuadMesh` над `NoOverlayVertexView` в `MemoryBlock.mallocTracked`, материал `Materials.SOLID_BLOCK` (подсветка сторон как у блоков). Регистрация `SimpleBlockEntityVisualizer.builder(type).factory(...).skipVanillaRender(...)`. Sable поддерживает визуалы Flywheel на машинах. Проверено javap |
| `createbigcannons` (лафет кинетикой) | CBC 5.11.7 | `CannonMountBlock.VERTICAL_DIRECTION`; скорость поворота и подъёма — от входов `yawInterface` / `pitchInterface`, `getAngularSpeed(rpm)` = `convertToAngular(rpm) × 0.125` °/тик (1 об/мин = 0.75 °/с); ствол собранного орудия — `AbstractMountedCannonContraption.initialOrientation()`, повёрнутый `entity.toGlobalVector` | API (`CbcLoaded.axis`) | |
| `synaxis` (Kinetic Resistor) | Synaxis 1.6.3 | `KineticResistorBlockEntity.setPlantRatio(d)` → `setRatio` (обрезка ±2, не число → 1); выход `(int) clamp(вход × ratio, ±maxRotationSpeed)`, вход — `getTheoreticalSpeed()`; сеть пересчитывается, только когда меняются целые об/мин | API (`ResistorDrive`) | |
| `createbigcannons` (выстрел автопушки) | CBC 5.11.7 | `MountedAutocannonContraption.fireShot`: патрон — `AbstractAutocannonBreechBlockEntity.extractNextInput` (голова `getInputBuffer()`, иначе `AutocannonAmmoContainerItem.pollItemFromContainer(getMagazine())`); материал — `AutocannonBlock.getAutocannonMaterial().properties()` блока в `getStartPos()`; скорость = `baseSpeed` + `speedIncreasePerBarrel` за каждый `IAutocannonBlockEntity` после казённика, пока их ≤ `maxSpeedIncreases`; снаряд — `AutocannonAmmoItem.getAutocannonProjectile(stack, level)`, `setChargePower(стволов)`; вылет из центра клетки за концом ствола минус 1,5 блока по оси. Тяжёлые автопушки cbc_at, средние/роторные MW — тоже `AbstractMountedCannonContraption`, снаряды — `AbstractCannonProjectile` (javap 2026-12-10) | `CbcLoaded.autocannon`, остальные учатся по выстрелу | |
| `createbigcannons` (урон пули) | CBC 5.11.7 | урон снаряда по сущностям — поле `AbstractCannonProjectile.damage`, берётся из `entity_damage` в конструкторе (`machine_gun_bullet`: 8) | Миксин (аксессор) | |
| `createbigcannons` (блоки от пули) | CBC 5.11.7 | `AbstractAutocannonProjectile.calculateBlockPenetration(ProjectileContext, BlockState, BlockHitResult)` решает, что пуля делает с блоком; свойства брони — `BlockArmorPropertiesHandler.getProperties(state)` → `hardness/toughness/containedBlockStates(level, state, pos, true)` (копикаты — `AbstractMimickingBlockArmorProperties`, по скопированному блоку); частичный урон — `CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos, amount, state, level)`, ломает при `floor(урон) ≥ floor(toughness)`; без записи в `block_armor` — запасные свойства, `hardness` = 1, `toughness` = взрывоустойчивость; обсидианы (`c:obsidians`) — 2/4; запрет гриферства — `ProjectileContext.griefState()` и `ProjectileDamageHooks.canDamageTerrain(level, pos)` | Миксин (`AutocannonBreakingMixin`) | |
| `createbigcannons` (угол попадания) | CBC 5.11.7 | нормаль попадания — `CBCUtils.getSurfaceNormalVector(Level, BlockHitResult)`: грань клетки → `CBCCompatTransformers.transformHitNormal` (цепочка `NormalTransformer`, по порядку регистрации; сам CBC регистрирует `compat.sable.SableCannonProjectileCompat$NormalTransformer`: `SubLevel.logicalPose().transformNormal` — наклон тела Sable уже учтён); снаряды берут cos угла от неё | Миксин (`SurfaceNormalMixin`) | |
| `createbigcannons` (ДЗ) | CBC 5.11.7 | `AbstractCannonProjectile.clipAndDamage()` (protected, только в этом классе, зовётся из `tick` на сервере) — отрезок `position` → `position + deltaMovement`; пробитие живёт в массе: `getProjectileMass` / `setProjectileMass`; `durability_mass` в `munition_properties/projectiles`: AP-болванка 8, AP-снаряд 6, AP автопушки 2, пуля 0.5; имена классов снарядов CBC и аддонов (`APFSDSShotProjectile`, `HEATShellProjectile`, `HESHShellProjectile`...) — по ним `CbcThreats` определяет тип | Миксин (`EraShotMixin`) | |
| `createbigcannons` (ДЗ, коллайдеры) | CBC 5.11.7 | `clipAndDamage` бьёт по блокам через `level.clip(new ClipContext(.., Block.COLLIDER, Fluid.NONE, this))` — с сущностью снаряда, так что `EntityCollisionContext.getEntity()` — снаряд; невидимый коллайдер ДЗ отдаёт ему пустую форму | Блок (`EraColliderBlock`) | |
| `minecraft` (камера редактора ДЗ) | 1.21.1 | `Camera.setup(BlockGetter, Entity, boolean, boolean, float)`; поля и методы: `private boolean detached`, `protected setRotation(float, float)`, `protected setPosition(Vec3)`; `CubeVoxelShape(DiscreteVoxelShape)` protected — форма коллайдера через `Shapes.or` | Миксин (`EraCameraMixin`) | |
| `neoforge` (редактор ДЗ) | 21.1.235 | `ViewportEvent.ComputeFov.setFOV(double)`, `RenderHandEvent` (отменяемое), `RenderGuiLayerEvent.Pre.getName()` == `VanillaGuiLayers.CROSSHAIR`, `PlayerInteractEvent.RightClickBlock/RightClickItem.setCancellationResult(InteractionResult)` | События | |
| `sable` (коллизия по позиции) | Sable 2.0.5 | `RapierVoxelColliderBakery` печёт коллайдер один на `BlockState`, без block entity, и обрезает по клетке; `VoxelNeighborhoodState.isSolid` тоже помнит ответ на состояние. `RapierPhysicsPipeline.handleChunkSectionAddition` / `handleBlockChange` грузят клетки, `Rapier3D.changeBlock(scene, x, y, z, state \| (collider+1) << 16)` меняет одну; коллайдеры не освобождаются, поэтому одинаковые воксели делят один | Миксин (`RapierPhysicsPipelineMixin`) | |
| `sable` (крутящиеся детали) | Sable 2.0.5 | `KinematicContraption` можно дать не только контрапшену: `RapierPhysicsPipeline.add` спрашивает блоки, границы и позу (на каждом подшаге, `partialTick` от −1 до 1). По исходнику `contraptions.rs`: коллайдер крепится к телу своего корпуса с плотностью 0, вне саблевела — к своему кинематическому телу; номер коллайдера 16-битный. `remove` падает, если сцена уже закрыта, поэтому тела снимаются на `ServerStoppingEvent` |
| `sable` (масса блоков) | Sable 2.0.5 | масса из данных `data/<ns>/physics_block_properties/*.json`: `selector` (блок или тег), `properties."sable:mass"` (обычный блок 1.0, лёгкий 0.5, сверхлёгкий 0.25) | JSON (`era_collider.json`) | |
| `smokelauncher` | WarBlock 2.0.450 (MIT, автор aboba; не в сборке) | источник моделей Корда (`scope1_kord_body`, `scope1_kord_elevating`, `scope1_kord_coax_elevating`) и звука `kord_fire`; ствол качается вокруг (8, 11.32, 10) px | Нет: ассеты скопированы к нам | |

## Броня

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `rha`, `rha_plus` | RHA 1.0.3 + RHA+ 1.0.4 | катаная броня, бронестёкла-копикаты | Данные: профиль брони (у RHA нет данных CBC) |
| `s_a_b` | s_a_b 1.4.3 | композит и двойная сталь (их данные CBC ссылаются на несуществующий тег) | Данные: свой профиль поверх |
| `arcon` | Create: Armored Constructs 1.05-pre 2.19 | hull_nickel, rolled, titanium, aluminum, ceramic, boron | Данные |
| `blast_resistance_control` | 1.0.0 | взрывостойкость грунта: по умолчанию земля, трава, песок, гравий, глина = 100 (душевая почва 200). CBC берёт её как прочность брони блоков без своих данных, поэтому грунт не ломают ни фугасы, ни наши пули (`tough=100` против предела 12.7 = 20). Решение 2026-12-08: так и оставляем, как на сервере | Нет |

Copycats+ и FramedBlocks меняют эффективную прочность множителем формы: блок 1, ступенька 0.75, плита и склон 0.5, слои по количеству. Это свойство профиля брони, его надо учитывать в расчёте (см. FEATURES → A1).

### Пробитие больших снарядов CBC 5.11.7 (байткод `AbstractBigCannonProjectile.calculateBlockPenetration`, 2026-12-02)

- `cos = max(0, v̂·(−n))`, n — нормаль из `CBCUtils.getSurfaceNormalVector` (у нас — настоящий скос, `SurfaceNormalMixin`); `v` — скорость в блоках/тик (с силами текущего тика).
- `bonus = 1 + max(0, (v − minimumVelocityForPenetrationBonus 1.0) × penetrationBonusScale 0.1)`; `F = mass × v × cos × bonus`, mass = `durability_mass` снаряда.
- Пробил, если `toughness − F < 0.01` и блок можно ломать: блок удаляется, `mass −= (max(0, hardness − penetration) + 1) × toughness / (v × cos)`. Скорость не меняется, снаряд худеет.
- Рикошет проверяется раньше пробития: при `cos ≤ deflection` шанс `max(baseProjectileBounceChance 0.33, 1 − cos/deflection) × max(0, 1 − (hardness − penetration))` (чем выше `penetration` над твёрдостью, тем шанс БОЛЬШЕ — так в коде). При рикошете `mass −= стоимость/2`, отражение `v − n·1.7(n·v)`.
- Иначе STOP, масса 0. Снаряд раскалывается, если `hardness − penetration > toughness снаряда`.
- Значит, `F > T` ⇔ `m·v·bonus > T/cos`: приведённая броня = `T / cos θ`, и каждый пробитый блок отнимает у «пробития» `m·v·bonus` ещё `k·bonus·T/cos`, k = `max(0, H − P) + 1`.
- Копикаты: `hardness` = твёрдость материала × `material_hardness_multiplier` (у слоёв скоса 1), `toughness` = × множитель формы.
- cbc-realistic-ballistics 2.0.5 формулу не трогает, только скорость при ударе (`getForces`, обёртка `begin/endImpactVelocity`).
- **Конфликт arcon × realistic (проверено, arcon 1.05-pre 2.19):** realistic открывает «режим удара» в HEAD `AbstractCannonProjectile.onHitEntity` (`impactDepth++`) и закрывает в RETURN. arcon `EraContraptionProjectileMixin` отменяет `onHitEntity` в HEAD для любой контрапции, RETURN не вызывается, `impactDepth` навсегда 1, и снаряд до конца летит на базовых силах CBC (гравитация 0.05, сопротивление 1 %/тик). Бьёт по пушкам, стоящим в мире: снаряд на первом тике задевает свой лафет. Обход: `compat/cbcrealistic/mixin/CancelledImpactMixin` (конфиг `mixins.modernarsenal.cbc_realistic.json`, requiredMods CBC + realistic) оборачивает вызов `onHitEntity` в `clipAndDamage` и зовёт `endImpactVelocity`, если RETURN не дошёл. Баг-репорт автору arcon подготовлен (5.12.2026).
- Снаряды: `shot` масса 3, P 1.1, defl 0.86, T 2; `ap_shot` 8 / 2 / 0.7 / 1; `he_shell` 2 / 1 / 0.7; `ap_shell` 6 / 2 / 0.7 / 0.5.

## Ходовая и физика

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `tracks` + `tracks_plus_fix` | Tracks+ 1.0.6b7 | гусеницы и подвеска, Suspension Key | Данные: модуль «ходовая»; повреждение. Порт `compat/tracks/TracksPort` (2026-12-15, по jar): `SableTrackBlockEntity.getTuning/adjustTuning(key, steps)` (strength, spring, damping, drive, grip, bump_clearance, bump_force, max_impulse), `adjustHeightOffset(steps, connected)` ±0.75 шаг 0.125; колесо offroad — миксин `WheelMountOffsetAccess.tracks$getTuning/adjustTuning` (spring, damping, drive, grip: 0.1–4, шаг 0.05, drive 0.1) и `tracks$adjustHeightOffset` |
| `bits_n_tracks` | Bits'n'Tracks CE 3.0.0-dev | физические катки и траки | Данные |
| `big_tires_scaler` | Create Scalable Wheels 1.2.3 | масштаб колёс | Нет |
| `aeronautics_utility_objects` | Transmission & Linkage 0.2.8 | шарниры и гидроцилиндры между телами | Нет |
| `suspack`, `struts` | 1.0.6 / 1.3.1 | детали подвески | Нет |
| `let_it_walk` | 0.1.4 | шагающие механизмы | Нет |
| `cavwb` | Variable Weight Block 1.0.0 | балласт | Нет |
| `aeronautics_gforce` | Sable G-limit 1.0.0 | ограничение перегрузок 3/2/6 G | Нет (иметь в виду при отдаче) |
| `sable_beyond`, `sable_nc`, `sable_honey_welder_fix`, `sable_beyond_fluid_safety`, `sable_autonomous_chunk_loader` | аддоны Sable | QoL, сварка тел, жидкости, чанки | Нет |
| `sablemassview` | 1.0.0 | масса и центр тяжести | Нет (в бронеинспекторе показать своё) |
| `sable_schematic_api` | Sable Photomancy 1.0.1 | схематики Sable | Да: `compat/sableschematic` — связи прицела и каналов переносятся в схематику (`SableBlueprintMapperRegistry.register(BlockEntityType, SableBlueprintBlockMapper)`, `save` / `beforeLoadBlockEntity`, `BlueprintBlockSaveContext.blockRef`, `BlueprintBlockPlaceContext.mapBlock` — сверено javap 2026-12-04). Дальше: техосмотр по схематике |

## Двигатели и энергия

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `createdieselgenerators` | Diesel Generators 1.3.15 | дизель, топливо | Данные: модуль «двигатель», расход топлива |
| `tfmg` | TFMG 1.3.3a | сталь, нефть, двигатели, взрывчатка | Данные: общие теги |
| `createaddition` | Create Crafts & Additions 1.7.0 | электричество: генератор и провода питают РЛС и гидролокатор (docs/NAVY.md) | FE через NeoForge; миксины `IWireNode`, чтобы провод шёл прямо к станции |
| `createpropulsion` | Create Propulsion 1.1.5 | двигатели для Sable | Данные: модуль «двигатель» |
| `aeroengineering` | AeroEngine 1.3.0 | авиадвигатели | Данные |
| `aeroworks` | Aeroworks 1.5.0 | авиа-детали, есть связь с drivebywire | Нет |
| `compactflap`, `copycat_aeronautics_sails` | | закрылки, паруса-копикаты | Нет |

## Управление и электроника

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `advancedperipherals` | 0.7.61b | периферия CC | Нет |
| `neoperipheral` | 1.4ve | методы CC для Synaxis (setPID и др.), под 1.5.0 | С 1.7.0 сверен по байткоду; заменяется мостом S4 |
| `cc_sable` | 1.3.4 | CC внутри Sable | Нет |
| `bits_n_tracks` | 3.0.0-dev.e375a6a | Гусеницы BnT CE со своей физикой (Sable) | Гидропневматика: у каждого катка (`KineticBlockEntity` с миксином `KineticBlockEntityPhysicsAccess`) четыре настройки `BntTuning` — STIFFNESS 0,03–8, DAMPING 0,08–8, TRAVEL 0,35–2,5, SUPPORT 0,1–5, уровни 1–15 (`bnt$getTuning/setTuning`), ставятся ключом. Физика читает их только через `BntTuning.scale(Object)`; высота катка в покое = `CogwheelSize.suspensionRest() × TRAVEL` (`CogwheelSizeHelper.getSuspensionRest`). «Вся гусеница» у ключа = `BntBeltTension.chainPositions` + `BntCogwheelPairing.partnerPos` + `BntSuspension.bogieCogs`. Катки — BE `AllBlockEntityTypes.BRACKETED_KINETIC` (Create) и `BitsNTracksBlockEntityTypes.SIMPLE_KINETIC` (сверено 2026-12-15). `BntSuspension.along(axis)` — это направление оси катка, не хода гусеницы. Физика берёт высоту катка в `BntPhysicsEvents.resolveContact` → `BntSuspension.travel` → `getSuspensionRest` → `BntTuning.scale(Object)`. BnT 3.0.4 (сборка Create Yans 6.9.5) с нашим кодом совместим: только добавлены методы (pivot offset, track fit) |
| `cc_ar` | 0.2.1 | AR-очки для CC | API: выводить HUD СУО. Блок AR Controller — обычный `IPeripheral` (тип `ar_controller`, через `PeripheralCapability`), 14 `@LuaFunction` без mainThread: `drawText2D/3D`, `drawLine2D/3D`, `drawRect2D`, `drawItemIcon2D/3D`, `setAnchor`, `delete`, `clear`, `setLabel`, `getAllElements`, `update`. Очки привязаны к позиции блока, не к компьютеру — значит, работает через кабель Luacuit. Вариант-апгрейд черепахи привязан к id компьютера — не наш случай (сверено 2026-12-08) |
| `sable_cc_tick_sync` | 1.6.4 | компьютеры на шаге физики | Нет (учитывать тайминг) |
| `synaxis_patchpack`, `synaxisplus` | 1.0.0 / 1.0.5 | камера, хелперы CC, фикс прицела кресел; писались под Synaxis 1.5.0 | `synaxis_patchpack` с 1.7.0 вылетает, `synaxisplus` запускается ([SYNAXIS.md](SYNAXIS.md)) |
| `drivebywire` | 0.3.0 | хабы управления Create + Sable; провода между гранями блоков через тела Sable | Образец для кабеля Luacuit ([LUACUIT_CC.md](LUACUIT_CC.md)): провода в `SavedData`, перенос при сборке тела — миксин `SubLevelAssemblyHelper.moveBlocks` на `RETURN` (сверено 2026-12-08). Кода против DBV нет |
| `create_tweaked_controllers` | 1.2.7 | геймпад-контроллеры | Нет |
| `createendertransmission` | 2.1.1 | беспроводная передача вращения и сигналов | API: канал для дата-линка |

## Обшивка и декор

| mod id | Мод | Роль | Связь |
|---|---|---|---|
| `copycats` | Copycats+ 3.0.9 | формы-копикаты | Данные: множители формы для брони |
| `framedblocks` | FramedBlocks 10.6.1 | формы; Sable сталкивает их как полные кубы | Данные |
| `qmodeling` | qModeling 2.0.6rp | Q-обшивка (workspace: CbcToughness ≤ 2) | Нет (в бронеинспекторе считать «дырой»); облик пулемётов и каналов — [QMODELING.md](QMODELING.md) (сверенный API там же) |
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

- CBC 5.11.7: `AbstractMountedCannonContraption.presentBlockEntities` (`Map<BlockPos, BlockEntity>`, public final) заполняется в `readNBT` из данных блоков; `writeNBT` пишет `saveWithFullMetadata` каждой из них (без x/y/z) обратно в `blocks`. Create `Contraption.anchor` — public, локальная позиция блока = мировая при сборке − anchor.
- CBC 5.11.7, выстрел большой пушки (`MountedBigCannonContraption.fireShot`): от `getStartPos()` по `initialOrientation()` пока `presentBlockEntities` — `IBigCannonBlockEntity`; содержимое `cannonBehavior().block()`; заряд `BigCannonPropellantBlock.getChargePower(StructureBlockInfo)`, зазор до снаряда −1; снаряд `ProjectileBlock.isComplete/getProjectile(level, blocks)` + `addedChargePower()`; `IntegratedPropellantProjectile.getChargePower()`; `shoot(vec, chargesUsed, spread)` — скорость = заряд; точка вылета `toGlobalVector(center(end+1)) − 2·ось`. Полёт: `getForces(pos, vel)` (protected), шаг `pos += v + a/2; v += a`.
- CBC Realistic Ballistics 2.0.5: подменяет `getForces` (`RealisticFlightModel.replaceForces`: ветер, плотность, Кориолис, деривация) и начальную скорость «военных» снарядов в своём `EntityJoinLevelEvent` (`setConfiguredLaunchSpeed`, м/с из конфига / 20).

### Меню лафета CBC и Synaxis (по jar, 2026-12-17)

- CBC 5.11.7, неподвижный лафет: ручки углов — `FixedCannonMountBlockEntity$FixedCannonMountScrollValueBehaviour`, типы `PITCH_TYPE` / `YAW_TYPE` (public static), берутся `getBehaviour(тип)`; диапазон −45…45, значение — `getValue()` / `setValue(int)`; в NBT — `PitchAdjustment` / `YawAdjustment`. Наше меню правит их через эти же ручки (`MountNetwork.MAX_ADJUST = 45`).
- CBC 5.11.7: `assemble()` у `CannonMountBlockEntity` и `FixedCannonMountBlockEntity` — `protected`, без редстоуна на грани сборки не вызвать. Зовём через `@Invoker("assemble")` (`CannonMountAssembler`, `FixedCannonMountAssembler`); `disassemble()` — public.
- Synaxis 1.6.3: чужому BE лицо Synaxis даёт `foundation.blockentity.NetworkBlockEntityAccess` (миксином, как `CbcMountNetworkMixin`): `networkSupport()`, `uiSchema()`, `canPlayerUse`, тик и `write`/`read` через `NetworkBlockEntitySupport` (`afterServerTick`, `writeAfterSuper`, `readAfterSuper`). Экран открывает `openSettings(ServerPlayer)` → LDLib `BlockUIMenuType.openUI`, а тот требует, чтобы **блок** был `BlockUIMenuType$BlockUI`. Готовая реализация — `foundation.ui.ldlib.NetworkBlockEntityBlockUi` (default `createUI`, `stillValid`, `getUIDisplayName`); вешается миксином на класс блока (`CbcMountBlockUiMixin`).
- BnT CE: высоту катка в покое физика берёт из `BntSuspension.arm(BlockEntity)` → `Arm.ride` (сжатие пружины = m·g/k + rise − ride), с пределами `upCap` / `downCap`. `BntArmMixin` сдвигает `ride` на значение с шины (`TuningOverride.modernarsenal$ride`) — это гидропневматика по высоте.

### Сборка 6.9.6 и BnT 3.2.0 (по jar и исходникам, 2026-12-30)

- 6.9.6 (zip, 124 мода): BnT 3.0.4, aeronautics 1.3.3, sable 2.0.6, vestalihy 2.6.0, shaolib 0.1.3, let_it_walk 1.0.0; Synaxis остался 1.5.0, `synaxis_patchpack` 1.0.0 на месте. Убраны tfmg, cbc-realistic-ballistics, cbcmsmwcompat. Наш код компилируется с этими jar, цели миксинов на месте; миксины к убранным модам необязательные. В игре не запускали.
- Vestalis обновлён до 6.9.6 31.12.2026 (прежний набор — `mods_before_6.9.6` рядом). Jar модов, которых в сборке больше нет, а поддержка осталась (Realistic Ballistics, TFMG), лежат для компиляции в `libs/local`, не в git.
- **AirCombanautics 0.0.1** (`acecombat_aero`, All Rights Reserved): есть `radar` (авиационный) и `aa_radar` (ПВО, на ходу не работает). Отдельного API и порта Synaxis в jar не видно; публичны `RadarRegistry.radars(ServerLevel)`, `RadarBlockEntity.contacts()`, `RadarLocks.locks()`.
- Аддоны сборки (control_engineering 1.4.8a, synaxisplus 1.0.10, synaxis_limits 1.0.1, synaxis-dbw-labels) не ссылаются на классы и методы, которых нет в Synaxis 1.7.0.
- BnT 3.0.4: `BntTuning`, `Arm` и `KineticBlockEntityPhysicsAccess`, на которых стоит `TrackPort`, для нас не изменились.
- BnT 3.2.0 (28.12.2026, в 6.9.6 его нет): у record `BntSuspension.Arm` девятое поле `Vec3 up`. Поэтому `ArmRide` копирует его по компонентам и годится для любой версии (проверено запуском на 3.0.0 и 3.2.0); до 0.38.0 мод на 3.2.0 падал бы с `NoSuchMethodError` при записи `travel` или `pitch`.
- BnT 3.2.0, блок Suspension Controller (`BntSuspensionControllerBlockEntity`): каналы `HEIGHT`, `PITCH`, `ROLL`, каждый −1…1; источник — ползунок (16 шагов), редстоун (сзади высота, справа от водителя тангаж, слева крен; 8 — нейтраль) или `program(owner, channel, value)` / `releaseProgram(owner)`, через которые работает CC-периферия `suspension_controller`. Скорость хода — `|об/мин| / 256 × 0,08` за тик, без вращения стоит. Действует на все катки с подвеской своего тела через `BntRideControl.adjust` внутри `arm(BlockEntity)`. Своего порта Synaxis у блока нет, его даёт наш `SuspensionControllerPort` (`bnt_suspension`), только при BnT ≥ 3.2.0. Если на той же машине есть и `bnt_track`, сдвиги складываются.
- Компилируем с BnT 3.2.0 с Modrinth (`bits_n_tracks_version`), а не с версией из сборки: классы контроллера можно трогать только из `BntCompat.Controller` и `SuspensionControllerPort`.
- Synaxis: имена входов и выходов порта не должны совпадать (`Duplicate component port`). Неподключённый вход Plant Proxy каждый тик пишет значение по умолчанию; NaN по умолчанию значит «не управляется».

### Тепловизор Vestalihy 2.5.6 (по jar, 2026-12-01)

- Вкл/выкл: `com.vestalihy.client.AimingHandler.isThermalVisionActive()`.
- Мир тёмный: миксин `LightTexture.updateLightTexture` (перед `DynamicTexture.upload`) умножает весь лайтмап на 0.15, кроме ячейки block 15 / sky 15.
- Сущности «горячие»: `EntityRenderer.getBlockLightLevel/getSkyLightLevel` → 15 (попадают в яркую ячейку), `LivingEntityRenderer.getOverlayCoords` — белый оверлей, `RenderSystem.setShader` подменяет `rendertype_entity_*` на свой `thermal_entity_white` (яркость текстуры ×0.5 + 0.55), частицы — плоский белый.
- Тела Sable: миксины в `FancySubLevelRenderDispatcher` / `VanillaSubLevelRenderDispatcher.renderSectionLayer` рисуют блоки своим шейдером `sable_thermal_white`: серый по текстуре × тепло до 96 точек-двигателей (uniform-ы `VestalihyHeatEngine0..95`, радиус 8 блоков, плавный спад; холодный ×0.28, горячий ×1.35).
- Двигатели ищет клиент (`SableHeatSystem`): BE тела по пространству имён (`tfmg`, `propulsion`, `simulated`, `createaddition`, `createdieselgenerators`) или имени (`engine`, `motor`, `thruster`, `bearing`, `diesel`), «работает» — рефлексией `getSpeed`/`getPower`; нагрев +0.015/тик, остывание −0.0075/тик; дальше 100 блоков не учитываются.
- Пост-эффект через Veil (`pinwheel/post/thermal.json`, `veil:blit`): пикселизация ×1.1, размытие 3×3, фон — серый по яркости, «горячее» (яркость 0.55–0.75) — цветом кадра, зерно, строки развёртки, виньетка. Veil 4.5.2 есть в сборке.

- **Distant Horizons 3.3.3** (проверено по jar): `DhApi.Delayed.configs.graphics()` → `genericRendering().cloudRenderingEnabled()`, `brightnessMultiplier()`, `saturationMultiplier()` — `IDhApiConfigValue.setValue` / `clearValue` (переопределение API поверх настроек игрока). У яркости и насыщенности слушатель `ReloadLodsConfigEventHandler`: через 2 с после смены он зовёт `clearRenderDataCache()`, и весь рельеф строится заново. `DhApiBeforeApplyShaderRenderEvent` идёт перед копией кадра DH в кадр игры, текстура — `DhApi.Delayed.renderProxy.getDhColorTextureGlId()`. DH сам выключает ванильные облака («Disabling vanilla clouds…» в логе) и рисует свои.
- **Distant Horizons 3.3.3, луч дальномера** (проверено по jar): `DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()` → `IDhApiLevelWrapper.getWrappedMcObject()` (сравниваем с `ServerLevel`); `DhApi.Delayed.terrainRepo.raycast(wrapper, x, y, z, dx, dy, dz, maxLength, cache)` → `DhApiResult<DhApiRaycastResult>` (`success`, `payload.pos` — `DhApiVec3i`).


## Снаряды для ДЗ (сверено по jar 2026-12-09)

- **CBC Military Supplement 3.0.7, боеукладка.** `ammo_rack` и `steel_ammo_rack` — один block entity `cbcmoreshells:ammo_rack` (`CBCMSBlockEntities.AMMO_RACK`, validBlocks оба). `Capabilities.ItemHandler.BLOCK` на нём с любой стороны (`CbcmoreshellsNeoForge.onRegisterCapabilities` → `getItemHandler`), поэтому для CC это generic-инвентарь типа `cbcmoreshells:ammo_rack`, кабель Luacuit — `cbcmoreshells:ammo_rack_N`. Сверено 2026-12-09.
- **CBC 5.11.7 и аддоны.** `tick` подклассов `AbstractCannonProjectile` всегда зовёт `AbstractCannonProjectile.tick` (invokespecial), а тот — `clipAndDamage`. Проверены cbc_at 0.1.4c (`AbstractHeavyAutocannonProjectile`, `AbstractRocket`, `AbstractMediumRocket`), cbcmodernwarfare 0.0.6v (`AbstractMediumcannonProjectile`), CBC Military Supplement 3.0.7 (`AbstractCannonTorpedoProjectile`, `AbstractDualCannonProjectile`, `AbstractRackedProjectile`) и cbcatfix 1.1.4. Свой `clipAndDamage` есть только у MS `package_slider.AbstractPackageShellProjectile`.
- **cbcmodernwarfare 0.0.6v.** Ракеты — `MunitionsPhysicsContraptionEntity extends OrientedContraptionEntity`, тип `cbcmodernwarfare:munitions_contraption`. Боевая часть — блоки снарядов CBC в контрапшене (`firstWarhead`: `AbstractBigCannonProjectile`).
- **mianbaos_modernwarfare 2.7.0** (MCreator). 113 снарядов наследуют `LegacyProjectileArrow` (→ `AbstractArrow`), ещё 3 — `AutocannonProjectileArrow`. Дроны — `PathfinderMob`. Имена склеенные: `Antitankmissile1tanshe`, `Agm1tanshe`, `Autocannontanshe`… Орудия-блоки (гранатомётная пушка `Grenade_cannon_fireProcedure`, крупнокалиберный пулемёт, роторная пушка `Rotary_cannon_fireProcedure`...) стреляют по редстоуну вдоль свойства `facing` блока (`DirectionProperty` по имени): точка вылета `x+0.5 + step·1.6`, `y+0.4 + stepY·1.6` (у роторной своё смещение из NBT блока), `shoot(step + (0, 0.01, 0), сила, разброс)`; сила 5 у гранатомётной, 10 у роторной (`AutocannontansheEntity` и др.). Снаряды пушек летят по ванильной физике `AbstractArrow` (байткод 1.21.1): `pos += v`, затем `v ·= 0.99` (в воде `getWaterInertia`), `v.y −= getGravity()` (0.05). Бомбы (тег `mianbaos_modernwarfare:ballistic_bombs`) — своя физика `BombFlightPhysics`. **Но физику снаряда меняет его trail-процедура после шага стрелы, каждый тик:** VT автопушки (`Autocannontrail2Procedure`, `autocannontanshe_3`) — `setNoGravity(true)`, только `v·0.99`, `discard` при скорости < 1 (≈230 тиков, ≈900 блоков; подтверждено логом); ОФ (`AutocannontrailProcedure`) — гравитация + `push(0, −0.002, 0)`, а при «пулемётной траектории» (`RemoteWeaponStationFireService.isDirectDamageRound` или NBT `MianbaoHeavyCannonShell`) — без гравитации, `push(0, −0.026, 0)`. Таких процедур десятки, поэтому `compat/mianbao/MianbaoFlights` измеряет полёт каждого типа на первых выстрелах (`v' = k·v − (0, g, 0)`). Свою подгрузку чанков мианбао тоже делает (`NativeProjectileChunkLoading.update`, в 79 процедурах). На входе в мир снаряд может получить скорость носителя (`ProjectileFlightSupport.inheritMotion`, тег `inherits_carrier_motion`). Сверено 2026-12-17.
- **CBC Military Supplement 3.0.7, двухствольная пушка** (`cannon_control.contraption.MountedDualCannonContraption extends AbstractMountedCannonContraption`). `fireShot` стреляет не сущностями CBC, а снарядами shaolib (`ShaolibProjectiles.spawn`, тип `entry.projectileType()`, например `cbcmoreshells:normal_ap_shot`), поэтому `EntityJoinLevelEvent` их не видит. Порох не участвует: скорость — `CBCMSDualCannonMunitionRegistry.properties(entry).dualCannon().initialVelocity()` (блоков за тик) с разбросом. Снаряд — первый `DualCannonProjectileBlock` в стволе (`CBCMSDualCannonMunitionRegistry.of(block)`). Точка вылета считается как у большой пушки: центр блока за концом ствола минус 2 по оси от шарнира; стволы — на `barrel_gap / 2` вбок (`vec.yRot(π/2)`), по очереди (`barrelInverter`). `barrel_gap` 0.5 у обычных, 1.0 у wide/large, 0 у single. Полёт — `MunitionMotionModels.configured` (shaolib_munitions): `a = (0, gravity, 0) − drag·v` (или `·|v|·v` при `quadraticDrag`), шаг `pos += v + a/2; v += a`. Сверено 2026-12-17.
- **Ritchie's Projectile Lib 2.1.2, прогрузка чанков для снарядов.** CBC (`AbstractCannonProjectile.tick`, при `munitions.chunkloading.projectilesCanChunkload`) каждый тик ставит в очередь только чанк, где снаряд стоит сейчас: `RitchiesProjectileLib.queueForceLoad(level, x, z)`. `ChunkManager.tick` в конце тика мира грузит из очереди не больше `maxChunksLoadedEachTick` (32), всего не больше `maxChunksForceLoaded` (64), только существующие чанки (`loadChunkNoGenerate`), держит их `projectileChunkAge` (3) тика после того, как чанк стал entity-ticking (ждёт до `entityLoadTimeout`, 10). Поэтому на границе незагруженного чанка снаряд замирает на несколько тиков. Shaolib рассылает движение своих снарядов всем игрокам измерения (`sendToPlayersInDimension`), без предела дальности; снаряды MS грузят чанки сами (`ProjectileChunkLoadPolicy.SYNC_LOAD` при том же конфиге CBC). Сверено 2026-12-17.
- **shaolib 0.1.1 / shaolib_munitions 0.1.0.** Снаряды — не сущности:
  - `ShaolibProjectiles.activeProjectiles()` → `ProjectileInstance`, у него `position`, `velocity`, `type().id()`, `dimensionId()` (= `level.dimension().location().toString()`), `isAlive`, `isEmbedded`, `discard(String)`, `setVelocity`, `requestMotionSync`;
  - `ServerProjectileRuntime` шагает их в `ServerTickEvent.Post`, через `ProjectileMotionModel.integrate(p, 1.0)`. Значит, скорость в блоках за тик.

### cbcmsmwcompat 2.1.3 (в сборке): подрыв снарядов мианбао в полёте

`ammorack.CookOffHandler.onExplosionStart`: любой взрыв радиусом до 24 подрывает в своём кубе (±радиус) все снаряды мианбао в полёте (`MianbaosCompatUtil.isMissile` = любой боевой снаряд мианбао, в том числе снаряды автопушки), если в `config/cbcmsmwcompat-server.toml` включено `mianbaosEnabled` (по умолчанию true). Подрыв (`cookOffMissile`) удаляет снаряд и делает свой взрыв (`missilePowerScale` 0.5), который подрывает следующие. Поэтому очередь ротари гаснет цепочкой у дула или на случайной дальности. Проверено стеком `discard` в логе. Отдельного ключа «только ракеты» нет: `mianbaosEnabled = false` выключает и подрыв пусковых мианбао.

### Xaero's Minimap 26.5.0 / World Map 1.46.0: свои метки на картах

Свои элементы на миникарте — `xaero.common.minimap.element.render.MinimapElementRenderer<E, C>` (+ `MinimapElementReader`, `MinimapElementRenderProvider`), добавляются в `HudMod.INSTANCE.getMinimap().getOverMapRendererHandler().add(...)`; перед `renderElement` обработчик уже сдвинул позу в точку элемента (`translatePosition`), `outOfBounds` — за краем карты. На карту мира тот же рендерер попадает обёрткой, как радар (`RadarRendererWrapperHelper`): `WorldMap.mapElementRenderHandler.add(MinimapElementRendererWrapper.Builder.begin(r).setModMain(hud).setShouldRenderSupplier(...).setOrder(n).build())`. Оба обработчика появляются не сразу после загрузки — регистрируем на первом клиентском тике, когда они есть (`compat/xaero/client/ShellMarkers`). Метки — все снаряды, о которых знает клиент (`FarShellsClient.positions`).


### Distant Horizons 3.3.3 — свой рендер в проходе DH

`DhApi.events.bind(DhApiBeforeGenericRenderSetupEvent.class, …)` вызывается в `GlGenericObjectRenderer.render` до привязки его шейдера, в цели DH, где уже нарисован рельеф LOD; туман DH (`LodRenderer`) идёт после. `DhApiRenderParam` даёт `dhProjectionMatrix`/`dhModelViewMatrix` (`DhApiMat4f`, проверяем порядок по -1 в нижней строке). Generic-проход идёт дважды за кадр (с SSAO и без). `IDhApiRenderableBoxGroup` — только осевые коробки.

- **Контроллеры и бинокль** (сверено 2026-12-18 по create-1.21.1-6.0.10 и create_tweaked_controllers-1.21.1-1.2.7). Create `LinkedControllerClientHandler`: `MODE` (IDLE/ACTIVE/BIND) публичное статическое поле; в ACTIVE читает свои 6 клавиш (`ControlsUtil.getControls`: движение, прыжок, присед) через `ControlsUtil.isActuallyPressed` и гасит их; мышь не трогает. ПКМ по контроллеру в руке (`LinkedControllerItem.use`) его выключает. Tweaked Controllers `TweakedLinkedControllerClientHandler.MODE` такое же; ввод — `GamepadInputs` и сырые клавиши/мышь по профилю; `useLock` ждёт отпускания ПКМ после включения; выход — `ModKeyMappings.KEY_CONTROLLER_EXIT`. Предмет — `ModItems.TWEAKED_LINKED_CONTROLLER` (`ItemEntry.isIn`). Наш обход — `optics/client/BinocularsControllers`, `compat/tweakedcontrollers`.
- **controllerpass** (отдельный клиентский мод; замена synaxpass 1.1.0). Один конфиг `controllerpass-client.toml` (клавиши, кнопки, колесо, режимы MINECRAFT_ONLY/BOTH) для трёх захватов: кресло Synaxis (как synaxpass: `ClientControlChairManager.isReservedKey`/`isInputCaptured`, `ControlChairClientInput.onCaptured*`, API одинаково в 1.5.0 и 1.6.3), Create `LinkedControllerClientHandler.tick` (redirect `ControlsUtil.isActuallyPressed`, возврат `setDown(true)`), Tweaked `KeyboardInput`/`MouseButtonInput.GetButtonValue` (`AllKeys.isKeyDown`/`isMouseButtonDown`), `ModClientEvents.onMouseScroll`, `ModInputEvents.onClickInput` (любой клик снимает с кафедры). Create гасит и Shift, поэтому бинокль читает Shift через `ControlsUtil.isActuallyPressed`.

### Ракеты для СУО (2026-12-18)

- **cbcatfix 1.1.4** (поверх CBC AT 0.1.4c) `AbstractRocketFlightMixin`: пока `getPoweredFlightTicks() > 0` — `getForces` = `RocketSteering.poweredForces`: разгон по `RocketFlightEffects.forward` (CBC `getOrientation`, при запуске — по скорости) к `maxPoweredSpeed` за `responseTicks`, поперечная скорость гасится, **гравитации нет**. Потом обычный CBC `getForces`. `poweredFlightTicks` убывает на TAIL `tick`, `fuel` выставляется в HEAD. Наведение (`RocketSteering.tick`) — только с головкой, не моделируем. Для копии: `RocketPayloadAccess.cbcatfix$setPoweredFlightTicks(burn - tick)` и `setOrientation(направление вылета)` перед каждым шагом (`compat/cbcatfix`).
- **CBC Military Supplement 3.0.7** (`cbcmoreshells`) `AbstractRackedRocketProjectile`: тяга — отрицательная часть `getDragForce` (`+0.12·(v − steadyStateVel)`) пока `getAge() < thrustTime`; `age` растёт в `AbstractRackedProjectile.tick` → копии выставляем `age` через accessor-миксин (`mixins.modernarsenal.cbcms.json`). Сброс по `maxAge` не моделируем.
- **shaolib_munitions 0.1.0** `APHERocketProjectile`: `AerodynamicMotionModels` — тяга по `ageTicks < thrustTicks` вдоль корпуса, ориентация и угловая скорость — состояние снаряда; копию на тике 0 сбрасываем (`clearOrientation`, угловая 0 → ориентация по скорости).

### neoperipheral 1.4ve — лафет CBC как периферия CC

`io.p2vman.neoperipheral.integration.cbc.peripheral.CannonMountPeripheral` (тип `neo_cannon_mount`, есть и `FixedCannonMountPeripheral`, `CompactCannonMountPeripheral`): `assemble`, `disassemble`, `fire`, `isRunning`, `getYaw`/`getPitch`, `setYaw`/`setPitch`, `getX/Y/Z`, `getDirection`. Из Luacuit доступна кабелем `luacuit_cable` к грани лафета: `peripheral.send("neo_cannon_mount_0", "disassemble")`.

### Mianbao 2.7.0 — неуправляемые ракеты

`FarRocketTtrail`, `HeavyRocketTtrail`, `Rocket_trail`, `RocketTurret_tanshe_trail`, `Farcluster/Farwp...`: на тике 1 запоминают скорость в `getPersistentData` (`Vx/Vy/Vz`), дальше каждый тик `Vy -= 0.03` (0.025 у `Rocket_trail`, `RocketTurret`) и ставят скорость заново — горизонталь не теряется, без тяги. Живут 300 (тяжёлые, `Rocket_trail`), 600 (дальние), 1200 (турель) тиков; `RocketTtrail`/`Rocketer` — 40±10. Все — `LegacyProjectileArrow`, `MianbaoFlights` меряет их как `keep ≈ 1, fall ≈ 0.03`; отсечка по скорости < 1 действует только для видов с `keep < 1`. Срок жизни СУО не учитывает. Управляемые (ATGM, ПВО, крылатые) не моделируем.

### Расчёт до первого выстрела (по jar, 2026-12-19)

- **Mianbao 2.7.0**: снаряд и скорость зашиты в процедуре каждого орудия, по предмету в слоте 0 (`LegacyInventoryAccess`); `shoot(dx, dy + lift, dz, speed, spread)` — скорость = `speed`. Сверено: `Rotary_cannon_fire` (автопушечные HE/HEAT/VT → `autocannontanshe`/`_2`/`_3` 10, патрон пулемёта → `gun_turrettanshe` 8), `Autocannonbreechwork` (те же три, 10), `Heavy_machine_gun_fire` (`heavymachinegun_2/_3`, `autocannontanshe` 8), `HeavyMachineGunRedstoneFire` (`heavymachinegun`, 10, дуло +0.95 вперёд, +0.42 вверх), `Grenade_cannon_fire` (`explodegrenade_2` 5, дуло 1.6), `AntiInfantryGrenadeLauncherFire` (2, подъём +0.4), `AntimangrenadeFire` (`antimangrenade_1..6`, `lvse_1..6`: 1.2, подъём +1), `Flame_launcher_fire` (`fireballtanshe` 4). Всё это — таблица `data/modernarsenal/modernarsenal_guns/mianbao.json` (`GunTables`, условие `neoforge:mod_loaded`); там же полёт `autocannontanshe` (keep 0.99, fall 0.052 — замер), потому что замеры `MianbaoFlights` не переживают перезапуск. Дуло автопушки и роторной пушки зависит от стволов — в таблице приблизительно, первый выстрел уточняет.
- **CBC MS 3.0.7, `MountedProjectileRackContraption.fireShot`**: первая собранная `RackedProjectileBlock` от казённика, скорость = `projectile.initialVelocity()` (порох её не меняет), вылет — центр блока за концом минус 2 вдоль линии от оси. Читает `RackLoaded`. Торпедные аппараты не читаем (торпеды не моделируются).
- **CBC AT 0.1.4c** (modid `cbc_at`): `MountedRocketPodContraption` / `MountedMediumRocketRailContraption` — следующий снаряд из `getInputBuffer()` казённика, скорость `baseSpeed·0.5 + 0.25·speedIncreasePerBarrel·min(стволы, maxSpeedIncreases)`, стволы считаются, пока `canLoadItem`, вылет — центр блока за концом. `MountedHeavyAutocannonContraption`: `baseSpeed + speedIncreasePerBarrel·min(...)`, ×1.5 у `isStrong`, вылет на 1.5 назад. Материал — `getAutocannonMaterial()` базового блока. Картридж QF-казённика и магазин не читаем. Читает `CbcatLoaded`.
- **shaolib_munitions 0.1.0**: своих пусковых нет, миксинов в CBC нет; его снаряды стреляют только двойные пушки CBC MS — их уже читает `DualLoaded`.
- Память: `GunMemory` хранит последний выстрел и по виду орудия (id блока и id блока + снаряд); новое орудие того же вида берёт его сразу. `GunLayer.source()` → `LOADED` / `TABLE` / `LEARNED` / `NONE`.

## Взрывы под водой: CBC Military Supplement 3.0.7, Sable 2.0.5 (проверено декомпиляцией, 2026-12-31)

Торпеды MS взрываются обычным взрывом: вода гасит лучи, а `ExplosionMixin` из Sable ищет блоки тел только там, где клетка мира — воздух. Корпус под водой не страдает. Подробно и наш взрыв — [NAVY.md](NAVY.md).

## shaolib_munitions 0.1.0 — наведение (проверено javap, 2026-12-19)
- `GuidedMissileState` (Tau, Hellfire): `setTargetPosition/clearTargetPosition`, `setTargetDirection/clearTargetDirection`, `setGuidanceRay/clearGuidanceRay`, `setTargetVelocity`, `setGuidanceStrength`.
- `GuidedMissileBehavior.guidanceDirection`: приоритет направление → луч → точка. `onSpawn` ставит направление «вперёд», если ни направления, ни луча нет; `tickServer` копирует состояние в данные (`mirrorGuidance`). Сам мод цель задаёт только в отладке (`GuidedDebugServerSession`, `MunitionsTestGunItem`).
- Доступ: `ShaolibProjectiles.activeProjectiles()`, `getHandle(id).state()` (shaolib 0.1.1).

## mianbaos_modernwarfare 2.7.0 — наведение ракет (проверено javap, 2026-12-19)
- Лазер: `Antitankmissile1trail`, `Antitankemissile2trail`, `Farrocketlaserguidedtrail`, `Jdam1/2trail`, `Missile3trail` ищут ближайшую `Laserpoint4Entity` (`laserpoint_4`) в кубе 800. Метка удаляет себя в первом `baseTick` (`Laserpoint4disappearProcedure`), целеуказатель ставит новую каждый тик.
- Координаты: `Agm1/2trail` и др. — persistentData ракеты: `锁定模式` (по сущности с тем же `频道`), `坐标模式` (точка `target_x/y/z`, мировые; `RadarGuidanceSupport.relativeVectorToWorldPosition` вычитает позицию ракеты). Пусковая копирует настройки в ракету: `MissileGuidanceData.copyFromLauncher`.
- Захват: ПТУР 3–6, ЗУР — `target` (строка) по `LivingEntity`, ловушки `CountermeasureEntity`, флаг `jamed`.

## Заливка копикатов: Copycats+ 3.0.9, FramedBlocks 10.6.1, Create 6.0.10 (проверено декомпиляцией, 2026-12-28)
- Copycats+: форма собирается из кусков, отрезанных от противоположных краёв текстуры. Тот же блок ещё раз — `cycleMaterial` (поворот), другой блок поверх заливки не принимается, ключ снимает и возвращает блок, Shift с пустой рукой переключает соединённые текстуры, в выживании тратится 1 блок.
- FramedBlocks: `ConTexMode` и предикаты `FULL_EDGE` — текстура соединяется через кромку, только если обе детали занимают её целиком.
- Create: `ConnectedTextureBehaviour` смотрит на соседей по модели; допуск блока — теги `COPYCAT_ALLOW` / `COPYCAT_DENY`, без `EntityBlock` и `StairBlock`, полные границы.

## Маунты: CBC 5.11.7, qModeling 2.0.6rp (по байткоду, 2026-12-28)
- `CannonMountBlockEntity`: `getContraption`, `getContraptionDirection`, `setYaw`, `setPitch` открыты; тик лафета сам передаёт углы сущности и ограничивает наклон `maximumDepression/Elevation`. Место сущности он не трогает. Покой — `atBottomCenterOf(pos.relative(VERTICAL_DIRECTION, -2))`.
- Знак наклона сущности: + при (направление положительное) == (ось X), иначе −.
- Собранную пушку держит любой block entity с `ControlPitchContraption.Block`: сущность сама находит его по `controllerPos` и зовёт `attach`; без контроллера она разбирается. `getContraption...assemble(level, pos)` только читает блоки, мир меняет `removeBlocksFromWorld`.
- `SimAssemblyHelperMixin` (CBC) при сборке саблевела зовёт `disassemble` у сущности, потом `disassemble` и `markForReassembly` у контроллера.
- `maximumDepression/Elevation` для чужого контроллера без файла `cannon_mounts` — 0.
- qModeling везде ищет блок через `instanceof WorkspaceBlockEntity` / `WorkspaceBlock`, поэтому наследник работает с редактором и пакетами. Исключение — `WorkspaceMenu.stillValid`: список из четырёх своих блоков (миксин).
- `WorkspaceBlockEntityRenderer.render` рисует всё сам в редакторе и внутри `WorkspaceBlueprintPreviewScope.enterDiagram/exitDiagram`, иначе геометрию рисует `WorkspaceFlywheelVisual`, привязанный к типу `qmodeling:workspace`. `getFlywheelRenderRevision` меняется с правкой.
- В редакторе `WorkspaceBlockEntityRenderer` рисует только текст, картинки, предметы, рамки и стрелки; сами блоки — `WorkspaceFlywheelVisual.applyEditorFrame`. Точка стрелок — `WorkspaceClientSelection.getGizmoPivot`, от центра блока.
- `CannonMountBlockEntity.getContraptionDirection` без собранной пушки всегда возвращает север.
- Блоки с `NONE` в `collision_mode` в выживании, а в творческом любые, ломаются только ключом qModeling.
- Порты Synaxis: `ComponentSchema.requireUnique` запрещает одинаковое имя у входа и выхода.
- Create 6.0.10, `Contraption.removeBlocksFromWorld(Level, BlockPos)`: блок стоит в `pos + anchor + offset`; блок-сущность убирается до `setBlock`, поэтому `onRemove` её содержимое не роняет. Его зовут лафеты CBC 5.11.7, cbc_compact_mount 1.2.2 и cbcmodernwarfare 0.0.6v (сверено 2026-12-31). `ContraptionHandlerClient.getRayInputs` укорачивает луч до блока под прицелом, Sable 2.0.5 считает это расстояние и на телах.
