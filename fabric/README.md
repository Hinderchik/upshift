# Upshift

Render less, see more. Upshift renders the world at a lower internal resolution, then
resolves it back with a real upscaler (FSR 1 EASU/RCAS, NVIDIA Image Scaling, or the
built-in temporal accumulate), and can present extra interpolated frames on Vulkan at
2x, 3x or 4x.

Client-side Fabric mod. The settings page lives inside Sodium's video settings
("FSR + DLSS") when Sodium is installed; without Sodium the renderer still works.

## Требования

| Компонент | Версия |
|-----------|--------|
| Minecraft | 26.4 |
| Java | 25 |
| Fabric Loader | 0.20.1+ |
| Fabric Loom | 1.19.7 |
| Gradle | 9.8.0 (wrapper в комплекте) |
| Sodium | 0.9.4+mc26.4 (опционально, для страницы настроек) |

## Сборка

```powershell
.\gradlew.bat build
```

Готовый мод: `build/libs/upshift-1.9.1.jar`.
Исходники: `build/libs/upshift-1.9.1-sources.jar`.

Запуск клиента для отладки:

```powershell
.\gradlew.bat runClient
```

## Структура

```
src/main/java/dev/upshift/
  Upshift.java              константы мода, логгер
  UpshiftClient.java        client entrypoint
  config/                   FsrConfig, Quality, QualityMode, Upscaler, FrameGen
  render/                   UpscaleManager, Fsr1Pass, FastUpscalePass,
                            NisPass, TaauPass, FrameGenPresenter
  gpu/                      Capabilities, CapabilityReport, GpuProfile,
                            Backend, NativeLibraries
  perf/                     CpuTuner, PerfProfile
  overlay/                  PerfStats, PerformanceOverlay, HardwareMonitor, OverlayMode
  mixin/                    GameRendererMixin, MinecraftMixin,
                            RenderPipelinesMixin,
                            HudMixin, SkyRendererMixin,
                            EntityCullMixin, ParticleCullMixin,
                            BlockEntityCullMixin, TextureAtlasMixin,
                            TextCacheMixin, FontWidthMixin,
                            MobAiThrottleMixin
  optim/                    ClientOptimizations, TextCache, AiThrottle
  sodium/                   SodiumConfigEntry (Sodium config API)

src/main/resources/
  fabric.mod.json
  upshift.mixins.json
  assets/upshift/
    icon.png
    lang/en_us.json
    shaders/core/*.fsh|*.vsh       EASU/RCAS/NIS/TAAU шейдеры
    nis/coef_scaler.bin            таблицы коэффициентов NIS
    nis/coef_usm.bin
    textures/gui/icon.png
```

## Генерация кадров

Встроенный генератор запрашивает от одного до трёх промежуточных кадров между двумя реальными. Фактическое число зависит от темпа вывода и доступности истории. Мод сохраняет изображение мира до отрисовки руки и HUD, а при выводе берёт изменившиеся пиксели из окончательного кадра. Поддержка внешних SDK DLSS, FSR FG и XeSS FG в сборку не входит.

## Оптимизации

Настройки живут на отдельной странице Sodium («Optimizations»).

### Этап 1 — culling и частицы (готово)

| Опция | По умолчанию | Что делает |
|---|---|---|
| Entity distance | 128 блоков | `EntityRenderDispatcher.shouldRender` отбрасывает сущность до извлечения render-state. 0 = ванильное поведение. |
| Hide invisible mobs | выкл. | Пропускает невидимых не-игровых мобов (броня и предметы невидимых игроков всё равно рисуются). |
| Limit particles | вкл. | Бюджет создания частиц на тик. |
| Particle distance | 32 блока | Совпадает с ванильным лимитом для обычных спавнов; можно снизить. |
| Particle budget | 1500 / тик | При исчерпании новые частицы не создаются до следующего тика. |

Миксины: `EntityCullMixin`, `ParticleCullMixin`. Оба используют `@Inject` с
`cancellable`, без `@Overwrite`, поэтому совместимы с другими модами.

### Этап 2 — block entities, анимации и аллокации (готово)

| Опция | По умолчанию | Что делает |
|---|---|---|
| Block entity distance | 64 блока | `BlockEntityRenderDispatcher.tryExtractRenderState` возвращает `null` до создания render-state. 0 = ванильные лимиты (у сундуков 64, у маяков и порталов 256). |
| Freeze animations when unfocused | вкл. | `TextureAtlas.tick` не выполняется, пока окно не в фокусе: анимации всё равно не видны. |
| Animation update rate | Every frame | «Every 2 frames» вдвое снижает стоимость анимаций текстур ценой чуть более медленной лавы/огня. |

Проверка дистанции для block entities использует позицию камеры, которую
ванильный `prepare` и так передаёт раз в кадр, и целочисленные координаты
`BlockPos`: `Vec3.atCenterOf` в горячем цикле больше не создаётся.

Миксины этапа 2: `BlockEntityCullMixin`, `TextureAtlasMixin` — тоже `@Inject`,
без `@Overwrite`.

### Этап 3 — текст и HUD (готово)

| Опция | По умолчанию | Что делает |
|---|---|---|
| Cache text layout | вкл. | Повторяющиеся строки HUD раскладываются один раз: `Language.getVisualOrder` не перебирает кодовые точки каждый кадр. Кэш ограничен 4096 записями и сбрасывается при смене языка. |

Дополнительно кэшируется `Font.width(String)` на экземпляре шрифта — центрирование
и тултипы больше не проходят по всем глифам каждый кадр. Перезагрузка ресурсов
создаёт новый `Font`, и кэш исчезает вместе с ним.

Миксины этапа 3: `TextCacheMixin` (через `@WrapOperation` из Mixin Extras,
поэтому другие моды могут обернуть тот же вызов), `FontWidthMixin`.

### Этап 4 — AI интегрированного сервера (готово)

| Опция | По умолчанию | Что делает |
|---|---|---|
| Throttle distant mob AI | вкл. | Мобы дальше заданной дистанции от всех игроков пропускают `Sensing.tick` и полный перебор целей; вместо него выполняется дешёвый проход по уже запущенным целям. |
| AI distance | 48 блоков | Порог: если хотя бы один игрок ближе, моб тикает полностью. 0 отключает троттлинг. |
| AI update rate | каждые 4 тика | Как часто дальний моб получает полный AI-тик. Навигация, движение, взгляд и прыжки тикают каждый тик, поэтому мобы не замирают. |

Не троттлятся: мобы с `isPersistenceRequired`, именованные мобы, пассажиры и
транспорт, Дракон Края и Иссушитель. Фаза полного тика совпадает с той, что
ваниль и так отводит под обновление целей, поэтому чётный интервал всегда
попадает в полный тик. Решение считается один раз за игровой тик и кэшируется
в самом мобе; проверка дистанции идёт по списку игроков уровня и примитивной
математике, без `Vec3`.

Миксин этапа 4: `MobAiThrottleMixin` — `@WrapOperation` на `Sensing.tick` и
`GoalSelector.tick` внутри `Mob.serverAiStep`, без `@Overwrite`.

Кэш рецептов для печей не добавлен: в 26.4 ваниль уже использует
`RecipeManager.createCheck(...)` / `CachedCheck` в
`AbstractFurnaceBlockEntity.quickCheck`, так что отдельный миксин ничего бы не
дал.

### Дальше по этапам

5. **Профилирование**: счётчики culled-сущностей/частиц в оверлее, замер выигрыша.

Серверные оптимизации (AI, рецепты) в клиентском моде влияют только на
встроенный сервер — на выделенном сервере мод не установлен.

## Публикация на CurseForge

Проект: [curseforge.com/minecraft/mc-mods/upshift](https://www.curseforge.com/minecraft/mc-mods/upshift) (ID `1759097`).

Токен не хранится в репозитории. Задайте его один раз в окружении:

```powershell
$env:CF_API_TOKEN = "<upload token из authors.curseforge.com>"
.\scripts\publish.ps1
```

Скрипт читает `mod_version` из `gradle.properties`, собирает мод, берёт
changelog из `CHANGELOG.md`, и загружает JAR через `/upload-file`.
Версию, тип релиза и ID проекта можно переопределить параметрами.

## Зависимости

Loom использует имена из клиента Minecraft 26.4 без Yarn. Для запуска нужны Fabric API и Fabric Loader. Sodium подключается из Maven Modrinth. Подробнее см. [описание порта](../PORT-26.4.md).

## Лицензия

MIT, см. `LICENSE`.
