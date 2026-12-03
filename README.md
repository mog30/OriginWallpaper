# OriginWallpaper

Live wallpaper engine and zone-based physics editor for Android. Kotlin, Jetpack Compose (Material 3 Expressive), OpenGL ES 3.0. Inspired by OriginOS 7.

[English](#english) | [Русский](#русский)

---

<a name="english"></a>
## English

### What it is

OriginWallpaper turns a static image into a live wallpaper that reacts to touches and movement. The physics and rendering sit inside `WiggleEngine`, so the same pipeline runs in the editor, in test mode, and in the Android `WallpaperService`.

### Features

- **OpenGL ES 3.0 mesh:** real-time deformable triangle mesh with pre-allocated native buffers (no allocations in the render loop), directional specular highlights, and stretch-based chromatic aberration.
- **Fixed-timestep physics and power:** deterministic `1/120s` substeps regardless of display refresh rate, an FPS cap (`Auto`, `120`, `90`, `60`, `45`, `30`), and Sleep-on-Idle that drops to 0% GPU/CPU once the scene settles.
- **Zone-based weight paint:** unlimited independent zones per image, Z-index priority, SDF edge feathering, five falloff curves (Linear, Smoothstep, Ease-In-Out, Exponential, Cubic Bezier), and a live GPU heatmap.
- **Masking tools:** Chaikin-smoothed freehand lasso, brush and eraser with two-finger zoom, pan, and rotation, plus one-tap subject segmentation via Google ML Kit.
- **Zone behaviors and secondary motion:** Jelly/Squish, Pendulum with a custom pivot, Pin/Lock freeze masks, Water Ripple, and Parent-Child coupling with a configurable delay.
- **2.5D depth:** separates the foreground subject from the background, fills hidden areas with multi-scale pull-push pyramid inpainting, and adds gyroscope parallax.
- **Triggers and presets:** haptics via `VibrationEffect`, unlock and charger-connect triggers, and `.wiggle` ZIP export/import.
- **UI and localization:** Material 3 Expressive UI with English and Russian switchable at runtime.

### Requirements and build

- JDK 17+ (tested on OpenJDK 27 and Gradle 9.9.0)
- Android SDK `platforms;android-37.1`, `build-tools;37.0.0`
- `minSdk` 26 (Android 8.0) / `targetSdk` 36

Build a debug APK:

```bash
gradle assembleDebug
```

Install it on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release builds are signed only if `WIGGLE_KEYSTORE_PATH`, `WIGGLE_KEYSTORE_PASS`, `WIGGLE_KEY_ALIAS`, and `WIGGLE_KEY_PASS` are set.

---

<a name="русский"></a>
## Русский

### Что это

OriginWallpaper превращает статичную картинку в живые обои, которые откликаются на касания и движение. Физика и рендер живут внутри `WiggleEngine`, поэтому один и тот же пайплайн работает и в редакторе, и в тестовом режиме, и в `WallpaperService`.

### Возможности

- **Сетка на OpenGL ES 3.0:** деформируемая сетка треугольников в реальном времени, заранее выделенные нативные буферы (никаких аллокаций в цикле рендера), направленный глянцевый блик и хроматическая аберрация на растяжении.
- **Фиксированный шаг физики и энергосбережение:** шаг `1/120` сек независимо от герцовки экрана, ограничение FPS (`Auto`, `120`, `90`, `60`, `45`, `30`) и режим Sleep-on-Idle, который сбрасывает нагрузку на GPU/CPU до 0%, когда сцена успокоилась.
- **Зональный weight paint:** сколько угодно независимых зон на изображение, приоритет по Z-индексу, сглаживание краёв через SDF, пять кривых спада (Linear, Smoothstep, Ease-In-Out, Exponential, Cubic Bezier) и тепловая карта весов в реальном времени.
- **Разметка:** лассо со сглаживанием Чайкина, кисть и ластик с зумом, панорамой и вращением холста двумя пальцами, автовыделение объекта в один тап через Google ML Kit.
- **Поведения зон и вторичное движение:** Jelly/Squish, маятник с заданной точкой опоры, маска заморозки Pin/Lock, водная рябь и связка Parent-Child с настраиваемой задержкой.
- **Глубина 2.5D:** отделяет передний план от фона, дорисовывает перекрытые области через multi-scale pull-push inpainting и добавляет параллакс от гироскопа.
- **Триггеры и пресеты:** тактильная отдача через `VibrationEffect`, реакция на разблокировку и подключение зарядки, экспорт и импорт сцен в `.wiggle` (ZIP).
- **Интерфейс и локализация:** Material 3 Expressive, переключение между английским и русским прямо в приложении.

### Требования и сборка

- JDK 17+ (проверено на OpenJDK 27 и Gradle 9.9.0)
- Android SDK `platforms;android-37.1`, `build-tools;37.0.0`
- `minSdk` 26 (Android 8.0) / `targetSdk` 36

Сборка debug-APK:

```bash
gradle assembleDebug
```

Установка на подключённое устройство:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Релизная сборка подписывается только при заданных `WIGGLE_KEYSTORE_PATH`, `WIGGLE_KEYSTORE_PASS`, `WIGGLE_KEY_ALIAS` и `WIGGLE_KEY_PASS`.
