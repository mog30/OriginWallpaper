# OriginWallpaper

Interactive live wallpaper engine and zone-based physics editor for Android, built with Kotlin, Jetpack Compose (Material 3 Expressive), and OpenGL ES 3.0 - inspired by OriginOS 7.

[English](#english) | [Русский](#russian)

---

<a name="english"></a>
## English

### Overview

OriginWallpaper turns static artwork or photos into interactive, touch- and motion-reactive live wallpapers. Physics simulation and rendering are isolated inside `WiggleEngine`, allowing the same pipeline to run in the in-app editor, live test mode, and the Android `WallpaperService`.

### Key Features

- **OpenGL ES 3.0 Mesh Engine:** Real-time deformable triangle mesh with pre-allocated native buffers (zero allocations in the render loop), directional specular highlights, and stretch-based chromatic aberration.
- **Fixed Timestep Physics & Power Management:** Deterministic `1/120s` physics substepping independent of display refresh rate, configurable FPS limiter (`Auto`, `120`, `90`, `60`, `45`, `30`), and `Sleep-on-Idle` (`0%` GPU/CPU usage when settled).
- **Zone-Based Weight Paint:** Unlimited independent zones per image with Z-index priority, Signed Distance Field (SDF) edge feathering, five falloff curves (Linear, Smoothstep, Ease-In-Out, Exponential, Cubic Bezier), and a real-time GPU heatmap view.
- **Masking Tools:** Chaikin-smoothed freehand lasso, brush/eraser with two-finger canvas zoom, pan, and rotation, plus one-tap subject segmentation via Google ML Kit.
- **Zone Behaviors & Secondary Motion:** Jelly/Squish, Pendulum with custom pivot anchor, Pin/Lock freeze masks, Water Ripple, and Parent-Child motion coupling with configurable delay.
- **2.5D Depth Mode:** Separates the foreground subject from the background, fills obscured areas via multi-scale pull-push pyramid inpainting, and applies gyroscope parallax.
- **Triggers & Presets:** Tactile feedback via `VibrationEffect`, unlock and charger connection triggers, and `.wiggle` ZIP archive export/import.
- **UI & Localization:** Material 3 Expressive interface with English and Russian localizations switchable at runtime.

### Requirements & Build

- JDK 17+ (tested with OpenJDK 27 and Gradle 9.9.0)
- Android SDK `platforms;android-37.1`, `build-tools;37.0.0`
- `minSdk`: 26 (Android 8.0) / `targetSdk`: 36

Build a debug APK:
```bash
gradle assembleDebug
```

Install onto a connected device via ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

<a name="russian"></a>
## Русский

### Описание

Интерактивный движок живых обоев и редактор зональной физики для Android на базе Kotlin, Jetpack Compose (Material 3 Expressive) и OpenGL ES 3.0 - вдохновлен изначальной задумкой из OriginOS 7.

### Основные возможности

- **Рендер на OpenGL ES 3.0:** Деформируемая сетка треугольников с предвыделенными буферами (без аллокаций памяти в цикле рендера), направленный глянцевый блик и хроматическая аберрация в местах натяжения.
- **Fixed Timestep и энергосбережение:** Физика работает с фиксированным шагом `1/120` сек независимо от герцовки экрана. Поддерживается лимит FPS (`Auto`, `120`, `90`, `60`, `45`, `30`) и режим `Sleep-on-Idle` (`0%` нагрузки в покое).
- **Зональный Weight Paint:** Неограниченное количество независимых зон на одно изображение, приоритет по Z-индексу, сглаживание границ через SDF, пять кривых спада (Linear, Smoothstep, Ease-In-Out, Exponential, Bezier) и тепловая карта весов.
- **Инструменты разметки:** Лассо со сглаживанием Чайкина, кисть и ластик с зумом, перемещением и вращением холста двумя пальцами, а также автовыделение объектов в один тап через Google ML Kit.
- **Типы поведения и иерархия:** Желе (Jelly/Squish), маятник с точкой опоры (Pendulum), маска заморозки (Pin/Lock), водные круги (Water Ripple) и вторичное движение Parent-Child с задержкой.
- **Режим глубины 2.5D:** Автоматическое отделение переднего слоя, локальная докраска фона пирамидальным инпейнтингом и параллакс от датчиков телефона.
- **Триггеры и обмен пресетами:** Тактильный отклик через `VibrationEffect`, реакция на разблокировку и зарядку, а также экспорт и импорт сцен в архивах `.wiggle`.
- **Интерфейс и языки:** Строгий Material 3 Expressive и переключение между русским и английским языком в настройках.

### Требования и сборка

- JDK 17+ (проверено на OpenJDK 27 и Gradle 9.9.0)
- Android SDK `platforms;android-37.1`, `build-tools;37.0.0`
- `minSdk`: 26 (Android 8.0) / `targetSdk`: 36

Сборка отладочного APK:
```bash
gradle assembleDebug
```

Установка на подключённое устройство через ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
