# Upshift для Minecraft 26.4

Исходный коммит `4a82b7e`. Основные проекты в `fabric` и `neoforge` собираются отдельно. В корне общего проекта Gradle нет.

## Сборка

Понадобится JDK 25. Из корня репозитория в PowerShell выполните

```powershell
& .\fabric\gradlew.bat -p fabric build
& .\neoforge\gradlew.bat -p neoforge build
```

Для установки выберите один JAR в `build/libs` соответствующего загрузчика. Вариант с суффиксом `-sources` содержит исходники. На Fabric установите также Fabric API. Sodium 0.9.4 для 26.4 добавляет страницу настроек. Сборка получает Sodium из Maven Modrinth. Ветка NeoForge извлекает вложенный мод для компиляции.

В настройках игры выберите Prefer Vulkan и перезапустите клиент. Default подходит, если в журнале есть `Using graphics backend Vulkan`. При другом активном API мод пропускает масштабирование и генерацию кадров.

## Аудит и карта зависимостей

Пути Java указаны относительно `src/main/java/dev/upshift` каждой платформы.

| Код | Исходное состояние | Изменение в 26.4 |
|---|---|---|
| Gradle, метаданные загрузчиков | Обе сборки под 26.2. Fabric указывал Java 21, Yarn 1.21.4 и локальный Fabric API | Java 25, имена классов из клиента, Loom без ремаппинга и ModDevGradle |
| gpu/Backend, Capabilities, CapabilityReport, GpuProfile, NativeLibraries | Неизвестный API определялся как OpenGL. Прямых вызовов GL11–GL46 в Java не было | Проверка активного устройства RenderPearl. Неподключённые SDK не объявляются рабочими |
| mixin/GameRendererMixin, render/UpscaleManager | Подмена основного RenderTarget до возврата из renderLevel | Цвет RGBA8 и глубина D32 берутся после проходов мира, включая OIT, перед render3dHud. Метод renderLevel теперь без аргументов |
| mixin/LevelRendererMixin, SkyRendererMixin | Первый отсутствовал в активном списке. Второй перенаправлял чтение поля renderTarget | Оба удалены. Небо получает RenderPass игры. Глубина читается до очистки, отдельная копия не нужна |
| mixin/RenderPipelinesMixin | Список RenderPipeline | Поток PipelineCache.Key с нужным subpass. RenderSystem получает скомпилированный конвейер для активного прохода |
| render/Fsr1Pass, FastUpscalePass, NisPass | EASU, RCAS, быстрый фильтр и NIS с таблицами коэффициентов | RenderPearl BindGroupLayout, COMBINED_IMAGE_SAMPLER, UNIFORM_BUFFER, COLOR_ONLY |
| render/TaauPass, FrameGenMath | Запись 84 байт в 80-байтный буфер. Сравнение двух точек одной карты глубины | Матрица из фактической проекции мира, дельта камеры, смещение выборок, две истории RGBA16F с глубиной в альфе |
| mixin/MinecraftMixin, render/FrameGenPresenter | Захват двух кадров и перепроекция поворота камеры | Поле движения доступно при любом апскейлере. Для промежуточного кадра читаются обе временные точки. Области интерфейса берутся из финального цвета |
| input/ToggleKey, mixin/OptionsMixin, HudMixin, EntityCullMixin, BlockEntityCullMixin, ParticleCullMixin | Сигнатуры 26.2 | Изменены тип клавиши, аргументы HUD и отсечения сущностей. Регистрация клавиш NeoForge идёт через событие |
| mixin/TextureAtlasMixin, AnimationStateMixin, optim/UpshiftAnimationState | Анимации текстур | Дескриптор GpuBufferSlice из RenderPearl |
| mixin/TextCacheMixin, FontWidthMixin, MobAiThrottleMixin | Хуки текста и ИИ мобов | Изменён вызов FormattedText.getString. Точки вызова проверяются при загрузке классов |
| sodium/SodiumConfigEntry, perf/CpuTuner, overlay/PerfStats | Меню, выбор профиля и счётчики | Недоступные генераторы поясняются в подсказке. Генерируемые кадры учитываются после present |

## Вычислительные проходы

Обе сборки используют общую папку `vulkan`. Задача `compileVulkanShaders` собирает 22 модуля SPIR-V через shaderc. Для каждого модуля ShaderCompiler читает имена и номера привязок из бинарного результата. Отдельные тесты сверяют эти таблицы с модулями и проверяют размеры текстур SMAA и FSR. Для сборки нужны LWJGL и shaderc. Gradle загружает их в окружение сборки. В JAR мода нет копии этих библиотек.

| Алгоритм | Проходы и особенности |
|---|---|
| FSR 2.2.1 | Пирамида яркости, восстановление предыдущей глубины, Depth Clip, Lock, Accumulate и RCAS |
| FSR 3.1.4 | Prepare Inputs, две пирамиды, Shading Change, Prepare Reactivity, Luma Instability, Accumulate и RCAS. Это версия апскейлера. Дополнительные кадры генерирует сам Upshift |
| SMAA 1x / T2x | Обнаружение границ по яркости, вычисление весов с Area и Search, смешивание соседей. T2x добавляет временное согласование. Используется с пространственными режимами либо при нативном разрешении |
| SGSR 1 / 2 | Первая версия использует компоненту зелёного для оценки границ. Вторая использует два прохода, векторы движения и историю выходного разрешения |
| AMD CAS | Отдельный проход без масштабирования. Сила 0 отключает его. Временная история сохраняется до дополнительной резкости |

`StorageImageMixin` добавляет флаг VK_IMAGE_USAGE_STORAGE_BIT только текстурам с префиксом `upshift/storage/`. `VulkanFilters` владеет текстурами истории и таблицами. `ComputeGraph` создаёт вычислительные конвейеры, пулы и наборы дескрипторов. Для команд используется transient command buffer из VulkanCommandEncoder. Между проходами применяется барьер памяти движка, изображения остаются в GENERAL. Возврат пулов в повторное использование и удаление конвейеров отложены через очередь освобождения RenderPearl.

Для интеграции с SDR-рендером используется единичная экспозиция. Внешние маски реактивности и прозрачности не поставляются движком и заполнены нулями. Внутренние проходы FSR работают с цветом, глубиной и движением. Часть одноканальных и двухканальных промежуточных изображений расширена до RGBA для совместимости с базовыми форматами записи Vulkan. Это увеличивает расход памяти. Первый запуск выбранного режима включает создание конвейеров на драйвере.

### Происхождение исходников

| Компонент | Версия исходников |
|---|---|
| [FidelityFX FSR 2](https://github.com/GPUOpen-Effects/FidelityFX-FSR2/tree/1680d1edd5c034f88ebbbb793d8b88f8842cf804) | v2.2.1, MIT |
| [FidelityFX SDK](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/tree/c6efa6bf7f2027b3ec94f28578bb5965eabb9e55) | v1.1.4, FSR 3 Upscaler 3.1.4, MIT |
| [SMAA](https://github.com/iryoku/smaa/tree/71c806a838bdd7d517df19192a20f0c61b3ca29d) | Вариант GLSL 4 с пресетом High, AreaTex и SearchTex |
| [Snapdragon Game Super Resolution](https://github.com/SnapdragonGameStudios/snapdragon-gsr/tree/d926f074bcb9d714e179f1ce0fcb9ee2eeb5074e) | SGSR 1 Mobile и SGSR 2 Two-pass FS, BSD-3-Clause |

Уведомления об авторских правах и условия лицензий находятся в `vulkan/resources/META-INF/licenses`. Компоненты перенесены на GLSL для вычислительных проходов. Мод не загружает вендорские SDK.

## Графические шейдеры и синхронизация

В `assets/upshift/shaders/core` все стадии используют GLSL 450. Вершины полноэкранного треугольника вычисляются по gl_VertexIndex. Привязка к формату вершин чанков не нужна. Фрагментные стадии включают fsr_easu, fsr_rcas, fsr_fast, nis_scale, velocity, taau_resolve и fgr_reproject. Клиент компилирует их через GlslCompiler и LWJGL shaderc. ShaderCompilationTest отдельно проверяет сборку SPIR-V для Vulkan 1.2.

Каналы RG поля движения хранят смещение UV из текущего кадра в предыдущий. B хранит текущую глубину, A хранит ожидаемую предыдущую глубину либо отрицательное значение для отклонённой истории. Reversed-Z использует 1 у ближней плоскости и 0 у дальней. Локальный поиск уточняет движение по цвету, включая движущиеся объекты. Для быстро движущихся и перекрывающихся объектов возможны ошибки.

Мод использует устройство, командный кодировщик и поверхность игры. RenderPearl управляет семафорами и завершением отправленных команд. Мод не создаёт вторую очередь или swapchain и не запрашивает dynamic rendering или push descriptors. Первый синтетический кадр использует уже полученное изображение. Для следующих вызываются acquireNextTexture, blitFromTexture, submit и present. Окончательный кадр представляет Minecraft.

Проверять отдельно следует окна с изменением размера, включение и отключение VSync, смену измерений, прозрачность, движение мобов и полупрозрачный HUD. Маска HUD вычисляется по отличиям финального цвета от мира до отрисовки руки. Полноэкранные эффекты могут оставить большую часть кадра без интерполяции.

Проекты `upshift-vr-edition` относятся к отдельному дополнению Vivecraft версии 26.2. Их нельзя использовать с этими сборками. В исходном репозитории нет реализации ASTRA.
