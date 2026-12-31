# Discord-сервер мода

Название: **Aeronautics: Modern Arsenal**. Иконка: `src/main/resources/modernarsenal_logo.png`. Основной язык английский, для русских отдельный раздел. Каналов мало нарочно: пустые каналы отпугивают, новые легко добавить потом.

Сервер настраивает `scripts/setup-discord.py` (без `--apply` только показывает), тексты он берёт отсюда.

## Роли (сверху вниз)

| Роль | Права | Кому |
|---|---|---|
| `Developer` | администратор | автор |
| `Moderator` | удалять сообщения, тайм-аут, кик, бан, управлять ветками | 1–2 человека |
| `Tester` | доступ к `#testing` | кто проверяет сборки до релиза |
| `Builder` | выделенный цвет, особых прав нет | кто показал хорошую технику |
| `Dev Ping` | упоминает только бот и администратор; выдаётся себе при входе | кто хочет знать о каждой версии |
| `@everyone` | писать, прикладывать файлы, создавать посты; без `@everyone` и `@here` | все |

## Каналы

| Раздел | Канал | Тип | Зачем |
|---|---|---|---|
| **INFO** | `rules` | только чтение | правила |
| | `start-here` | только чтение | что за мод, ссылки, требования |
| | `dev-updates` | объявления | каждая версия мода (`scripts/publish-discord.py`), упоминание только `Dev Ping` |
| **COMMUNITY** | `general` | текст | общение |
| | `showcase` | текст, медленный режим 30 с | скриншоты и видео техники |
| | `schematics` | форум | готовая техника. Метки: Tank, IFV, Aircraft, Static, Script |
| **HELP** | `help` | форум | вопросы. Метки: Sights, Missiles, Machine guns, ERA, Mounts, Scripts, Install, Solved |
| | `bug-reports` | форум | ошибки. Метки: Crash, Visual, Balance, Compatibility, Need info, Confirmed, Fixed |
| | `suggestions` | форум | идеи. Метки: Planned, Done, Declined |
| | `scripting` | текст | Luacuit, Cimulink, CC: Tweaked |
| **RUSSIAN** | `ru-общий` | текст | общение |
| | `ru-помощь` | форум | вопросы и ошибки по-русски. Метки: Прицелы, Ракеты, Пулемёты, ДЗ, Крепления, Скрипты, Установка, Ошибка, Вылет, Решено, Подтверждено, Исправлено |
| **TEAM** (закрыт) | `testing` | текст | сборки до релиза, видят `Tester` и выше |
| | `mod-log` | текст | журнал AutoMod, видят `Moderator` и выше |

## Настройки сервера

- Режим сообщества: включить, иначе не будет форумов и объявлений.
- Проверка участников: средняя (аккаунт старше 5 минут).
- AutoMod: спам, массовые упоминания (больше 5), приглашения на чужие серверы; журнал в `mod-log`.
- Двухфакторная защита для модераторов: включить.
- Приглашение: бессрочное, в канал `start-here`. Его ставим на Modrinth, CurseForge и в README.

## Тексты

### `rules`

```markdown
# Rules
1. **Be decent.** No insults, harassment or hate.
2. **No real-world politics or war.** The mod has real vehicles and weapons; talk about the hardware, not about who is right.
3. **Stay on topic.** Each channel says what it is for.
4. **No spam, ads or invites** without a moderator's OK.
5. **No NSFW, no piracy, no malware.** Post only files you made or may share, and credit the authors.
6. **English in the main channels,** Russian in the RUSSIAN section.

Moderators may remove messages and members that break the rules.
```

### `start-here`

```markdown
# Aeronautics: Modern Arsenal
Modern combat hardware for vehicles built from blocks on Sable physics, driven by Synaxis: sights and fire control, anti-tank missiles, machine guns, reactive armour and weapon mounts.

**Download**
- GitHub: <https://github.com/dimamarttt2/modern-arsenal/releases>

**You need** Minecraft 1.21.1, NeoForge 21.1.228+, Create 6.0.10+, Sable 2.0.0+, Sable Photomancy 0.4.1+, LDLib2 2.2.23+.
Synaxis is inside the file.

**The game doesn't start?** Remove `synaxis_patchpack` and any Synaxis older than 1.7.0 from `mods`.

**How does it work?** Hold Shift on an item for a short description, hold W for a Ponder guide.

Questions go to #help, crashes to #bug-reports.
```

### Подсказка для поста в `bug-reports`

```markdown
**Mod version:**
**Modpack or mod list:**
**What happened, and what should have happened:**
**How to repeat it:**
**Log:** attach `logs/latest.log`, for a crash also the file from `crash-reports`
```

### `dev-updates`, запись о 1.0.0

```markdown
# Modern Arsenal 1.0.0 is out
Sights with up to 20 channels, eight anti-tank missiles, machine guns and remote stations, reactive armour of any size, weapon mounts, scripts for Synaxis and CC: Tweaked.

Full list of changes and download: <https://modrinth.com/mod/modernarsenal>
Found a bug? #bug-reports
```

### `ru-общий`, закреплённое

```markdown
Привет! Здесь говорим по-русски. Вопросы и ошибки пишите в #ru-помощь: версия мода, что случилось, как повторить, и файл `logs/latest.log`.
Правила те же, что в #rules: без оскорблений, политики и рекламы.
```
