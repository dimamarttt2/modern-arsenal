# Aeronautics: Modern Arsenal

Мод для NeoForge 1.21.1, построенный вокруг **Synaxis**. Synaxis встроен в наш jar и обязателен. Мод даёт шине, Luacuit и Cimulink доступ к остальным модам сборки: Create Big Cannons и его аддонам, Aeronautics, Tracks+, двигателям, CC:Tweaked. Поверх этого идёт военная техника, которой нет нигде: модули, СУО, динамическая и активная защита, проверка машины по правилам.

- mod id: `modernarsenal`, пакет `dev.modernarsenal`
- Minecraft 1.21.1, NeoForge 21.1.235 (на сервере Vestalis стоит 21.1.264), Java 21
- обязательно: Synaxis 1.7.0+ (встроен, лежит в `libs/maven`), Create и Sable (их требует Synaxis)
- остальные интеграции необязательные: каждая часть включается, только если её мод стоит

## Документы

| Файл | О чём |
|---|---|
| [docs/VISION.md](docs/VISION.md) | замысел, принципы, чем мод отличается от набора аддонов |
| [docs/SYNAXIS.md](docs/SYNAXIS.md) | Synaxis 1.7.0: точки расширения, что нового, пробелы, встраивание |
| [docs/OPTICS.md](docs/OPTICS.md) | модуль Optics: прицел по взгляду, виды MTC и WT, каналы провода контроллера, порт шины |
| [docs/MODS.md](docs/MODS.md) | все моды сборки: какую роль играет каждый и как мы с ним связываемся |
| [docs/FEATURES.md](docs/FEATURES.md) | новые механики с приоритетами |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | устройство кода, интеграции, данные, сеть |
| [docs/ROADMAP.md](docs/ROADMAP.md) | этапы и порядок работ |
| [CLAUDE.md](CLAUDE.md) | правила для работы с кодом (и для Claude) |

## Сборка

Моды сборки не копируются в проект: Gradle берёт их прямо из папки `mods` инстанса Vestalis (`pack_mods_dir` в `gradle.properties`) и распаковывает вложенные jar (Flywheel, Ponder, Registrate, offroad, simulated, Veil) в `build/packlibs`.

```powershell
.\gradlew.bat build
```

Готовый jar: `build/libs/modernarsenal-<версия>.jar`, Synaxis лежит в нём в `META-INF/jarjar`. Рядом `-slim.jar` без Synaxis: он нужен только для отладки.

```powershell
.\gradlew.bat deploy
```

Собирает и кладёт jar в `mods2` MertShpiel (`deploy_dir`). При запуске Prism скопирует его в `mods`. В `mods3` класть нельзя: эта папка общая с Vestalis, и встроенный Synaxis 1.7.0 заменил бы там серверный 1.5.0.

`runClient` без модов сборки не запустится: Synaxis требует Create, Sable, ldlib2 и sable_schematic_api. Всё проверяется в MertShpiel.

## Структура

```
src/main/java/dev/modernarsenal/
  ModernArsenal.java      главный класс @Mod
  MAConfig.java           стартовый конфиг (отключение интеграций)
  registry/               DeferredRegister'ы: блоки, предметы, BE, вкладки
  synaxis/                слой над Synaxis: BlockPlantPort, PlantPorts (адаптеры шины)
  compat/                 Integrations + по пакету на необязательный мод
src/main/resources/
  META-INF/neoforge.mods.toml
  assets/modernarsenal/   модели, текстуры, lang
  data/modernarsenal/     рецепты, теги, данные брони и боеприпасов
libs/maven/               Synaxis 1.7.0 для jar-in-jar (локальный maven)
docs/                     дизайн-документы
_old/                     остатки qcollapse, из которого скопирован MDK; можно удалить
```
