# KudryashkaCam

Полноценная Android-камера в тёмном стиле **Liquid Glass** (в духе iOS Camera) с профессиональными инструментами: LIVE Photo, 3D LUT, HDR/ночной стек, зум 0.5×…150×, AI-улучшение после съёмки и галерея.

- Пакет: `com.asiman.kudryashkacam`
- minSdk: 28 (Android 9), target/compileSdk: 35 (Android 15)
- Стек: Kotlin 2.0, Jetpack Compose Material 3, CameraX 1.5.3, OpenGL ES 3.0 + GLSL, Media3 (ExoPlayer), MediaExtractor/MediaMuxer, ML Kit Selfie Segmentation, TensorFlow Lite 2.16, ONNX Runtime Android 1.18, OkHttp 4.12
- Автор: Asiman · Telegram [@asiman_dev](https://t.me/asiman_dev) · канал [@asiman_developer](https://t.me/asiman_developer) · TikTok [@asiman.dev](https://www.tiktok.com/@asiman.dev) · Instagram [@asiman.dev](https://www.instagram.com/asiman.dev/)

---

## Возможности

### Камера и интерфейс
- Чёрный фон, стеклянные панели (3 стиля стекла: Soft / Frost / Crystal), тонкие светлые обводки, золотой акцент активных элементов.
- Верхняя панель: **Edit** (последний кадр), **Flash**, **Live**, **HDR**, **Aspect** (`3:4`, `1:1`, `16:9`), **Filter**, **LUT**.
- Быстрое меню 3×4: `FLASH`, `LIVE`, `ASPECT`, `HDR`, `EXPOSURE`, `GUIDES`, `TIMER`, `FILTER`, `GLASS`, `TOOLS`, `WATERMARK`, `ABOUT`.
- Низ: превью последнего кадра, кнопка спуска (для видео — красная запись/стоп с таймером), переключение камеры, быстрое меню, режимы **VIDEO / PHOTO / PORTRAIT**.
- Спуск с таймером 0/3/10 с, оверлей обработки, блокировка повторного нажатия.

### Зум 0.5×…150×
- Кнопки `0.5x`, `1x`, `2x`, `5x`, `10x`, `50x`, `150x` и плавный слайдер + pinch-жест.
- **0.5×** доступен на задней камере, если есть ультраширокий объектив или физический зум камеры ниже 1× (0.5× переключает объектив).
- **0.5×…10×** — физический/логический зум камеры и максимальная детализация доступными средствами (CameraX ZoomState + цифровой зум GL).
- **10×…150×** — сверхзум: цифровой кроп + локальная AI-модель (если загружена и включена опция) либо интерполяция с резкостью. В интерфейсе и на кадре честно показывается пометка «AI-реконструкция: детали не создаются».

### Настоящий LIVE Photo
- Кольцевой буфер коротких MP4-сегментов по ~1.5 с (720p; звук пишется при разрешении `RECORD_AUDIO`).
- В момент спуска: полноразмерный кадр + склейка предыдущего/текущего/следующего сегментов через `MediaExtractor` + `MediaMuxer` **без перекодирования**.
- Сохранение:
  - основной JPEG с встроенным MP4 и XMP-разметкой Google Motion Photo / MicroVideo (`GCamera:MicroVideo`, `GCamera:MotionPhoto`, `Container:Directory`);
  - скрытый motion-фрагмент и JSON-метаданные в `Pictures/KudryashkaCam/.live`;
  - связка в приложении: в просмотрщике переключатель «LIVE · фото / LIVE · играет».
- Ограничение: LIVE всегда сохраняется в JPEG. Совместимость с Apple «Живыми фото» не гарантируется; внутри приложения связка работает как LIVE.

### LUT-движок
- Импорт 3D `.cube` и PNG Hald CLUT, 5 встроенных пресетов (Кино, Чистый контраст, Ночь, Портрет, Плёнка).
- Сила LUT 0–100 %, удержание кнопки «До/После» (временно отключает LUT в превью), выбор в один тап, избранное ★, переименование, удаление, валидация битых файлов с понятной ошибкой.
- Один и тот же GLSL-шейдер и 3D-текстура используются в превью и при сохранении фото/LIVE.

### Качество фото и видео
- Фото: профили Standard / High / Max / RAW (DNG + JPEG, если камера поддерживает; проверяется через `supportedOutputFormats`), форматы JPEG / PNG / HEIC (Android 12+, через HeifWriter), качество сжатия 70–100 %.
- Видео: 720p / 1080p / 4K, 30/60 fps (60 fps с автоматическим откатом на 30, если камера не поддерживает), битрейт, стабилизация.
- Ограничение: в режиме VIDEO видео пишется через CameraX Recorder **без вшивания LUT/фильтра** — цветокоррекция применяется к превью и фото. Это явно указано в экране качества видео и в «О приложении».

### AI-улучшение (только по кнопке)
- Кнопка «AI Enhance · Улучшить» в просмотрщике фото. Исходник не изменяется, результат сохраняется копией рядом с оригиналом (`…_AI_XXXXXX.jpg`).
- Режимы: **Апскейл, Денойз, Релайт, Ретушь**.
- Два способа:
  1. **API по ключу** — OpenAI-совместимый, Stability AI, Replicate или свой REST endpoint; ключ, Base URL и модель задаёт пользователь.
  2. **Локальный файл модели** — `.tflite` (TensorFlow Lite) или `.onnx` (ONNX Runtime), тайловый инференс с настройками scale/tile/overlap.
- Сравнение «До/После» перетаскиванием разделителя, подписи ДО/ПОСЛЕ, информация о движке и размерах.
- Ключи и модели хранятся только в приватной памяти приложения; без явного нажатия «Улучшить» запросы никуда не уходят.

### Дополнительно
- Горизонтальный уровень по акселерометру (золотая линия при крене < 1.5°).
- Фокус-пикинг (GLSL-подсветка контрастных границ в превью, в файл не попадает).
- Замер экспозиции и фокус по касанию (AF+AE в точке, с учётом кропа и цифрового зума).
- HDR-брекетинг и ночной стек: серия кадров с разной экспозицией (AE-компенсация через Camera2 interop) и объединение `MultiFrameEnhancer`.
- Профили съёмки: `LUT + Aspect + Качество + Glass + Tools` (встроенные и пользовательские пресеты).
- Портрет: ML Kit Selfie Segmentation + боке в GL и при сохранении.
- Водяной знак с брендингом (по умолчанию выключен), раздел `ABOUT` с контактами и честными ограничениями.
- Галерея: сетка 3 колонки, бейджи LIVE/AI/длительность видео, удаление долгим нажатием с подтверждением, просмотрщик с зумом и ExoPlayer для видео/LIVE.
- Файлы: `Pictures/KudryashkaCam`, `Movies/KudryashkaCam`, `Pictures/KudryashkaCam/RAW`.

---

## Сборка APK через GitHub Actions (без сборки на телефоне)

Workflow: `.github/workflows/build-apk.yml`. Запускается на push в `main`/`master`, на теги `v*` и вручную (`workflow_dispatch`).

1. Загрузите папку `KudryashkaCam` в репозиторий GitHub (ветка `main`).
2. Откройте вкладку **Actions → Build KudryashkaCam APK → Run workflow** (или просто сделайте push).
3. После завершения скачайте артефакт **KudryashkaCam-debug-<номер>** → внутри `app-debug.apk`.
4. Установите APK на телефон (разрешите установку из неизвестных источников).

Release-сборка по тегу `v*`: workflow соберёт `app-release.apk`, если в Secrets репозитория заданы ключи подписи. Если секретов нет, release-шаг пропускается.

### Секреты репозитория для подписи Release
| Секрет | Что это |
|---|---|
| `KUD_KEYSTORE_BASE64` | ваш keystore `.jks`, закодированный в base64 (`base64 -w0 keystore.jks`) |
| `KUD_KEYSTORE_PASSWORD` | пароль хранилища |
| `KUD_KEY_ALIAS` | имя ключа (alias) |
| `KUD_KEY_PASSWORD` | пароль ключа |

Debug APK собирается и без секретов.

---

## Короткая команда для Termux

Отправьте проект в GitHub из Termux одной командой (замените `USER/REPO` на свой репозиторий):

```bash
pkg update -y && pkg install -y git unzip && cd ~/storage/downloads && unzip -o KudryashkaCam.zip && cd KudryashkaCam && git init && git add . && git commit -m "KudryashkaCam: initial project" && git branch -M main && git remote add origin https://github.com/USER/REPO.git && git push -u origin main
```

После push откройте **GitHub → Actions** и дождитесь `app-debug.apk`. Для release создайте тег:

```bash
git tag v1.0.0 && git push origin v1.0.0
```

---

## Структура проекта

```
KudryashkaCam/
├── .github/workflows/build-apk.yml      # CI: Java 17, кэш Gradle, assembleDebug, артефакт APK, Release по тегу
├── .gitignore
├── README.md
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── gradlew / gradlew.bat / gradle/wrapper/
└── app/
    ├── build.gradle.kts                 # Зависимости, signingConfig из env, buildConfig
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── assets/luts/*.cube           # 5 встроенных 3D LUT
        ├── res/                         # строки, темы, иконки запуска
        └── java/com/asiman/kudryashkacam/
            ├── MainActivity.kt          # Разрешения, навигация Camera/Gallery/Viewer, engine
            ├── AppViewModel.kt          # Состояние настроек, LUT, галереи, съёмка, AI
            ├── KudryashkaApp.kt
            ├── camera/CameraEngine.kt   # CameraX: Preview/ImageCapture/VideoCapture, зум, фокус, брекетинг, LIVE ring
            ├── data/                    # Models, Filters, SettingsStore (SharedPreferences + DataStore)
            ├── gl/                      # GlShaders, GlUtils, GlCameraPreview, GlImageProcessor (offscreen EGL)
            ├── lut/                     # CubeLutParser, HaldClutParser, LutRepository, LutModels
            ├── media/                   # PhotoPipeline, MediaRepository, LivePhotoStore, LivePhotoRingBuffer, LivePhotoExporter
            ├── enhance/                 # AiEnhanceManager, LocalModelEnhancer, MultiFrameEnhancer, PortraitProcessor
            ├── util/BitmapUtils.kt      # Декодирование с учётом EXIF, кодирование JPEG/PNG/HEIC, водяной знак
            └── ui/
                ├── CameraScreen.kt      # Превью, зум, таймер, уровень, гид-линии, спуск, листы
                ├── GalleryScreen.kt     # Сетка 3 колонки, удаление, бейджи LIVE/AI
                ├── ViewerScreen.kt      # Просмотр, LIVE, AI Enhance, «До/После», сохранение копии
                ├── components/Glass.kt  # Стеклянные панели, кнопки, чипы, слайдеры, bottom sheet
                ├── sheets/              # Все листы настроек: Live, Aspect, HDR, Exposure, Filter, Glass, Tools, Quality, Presets, AI, LUT, About
                └── theme/Theme.kt       # Тёмная палитра с золотым акцентом
```

---

## Честные ограничения
- **LUT/фильтр не вшиваются в видеофайл** режима VIDEO (CameraX Recorder пишет без GL-постобработки).
- **Сверхзум 10×…150×** — цифровой кроп + реконструкция; детали, которых не увидел сенсор, не создаются.
- **LIVE Photo** — Motion Photo JPEG с XMP; совместимость со сторонними галереями зависит от их поддержки Motion Photo.
- **RAW (DNG)** доступен только на устройствах, где CameraX сообщает поддержку `OUTPUT_FORMAT_RAW_JPEG`; иначе снимается обычный кадр с пометкой.
- **60 fps**, **4K**, **0.5×** и **HEIC** зависят от возможностей устройства; приложение делает откат и сообщает об этом.
- **AI-улучшение** требует введённого API-ключа или загруженного файла модели; качество локальной модели зависит от её архитектуры (ожидается образ-в-образ с входом/выходом по RGB-тензору).
- Приложение не проверялось на реальном устройстве в этой среде: код компилируется в APK, но поведение камеры, LIVE и AI зависит от конкретного телефона.
