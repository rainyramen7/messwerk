# Messwerk (M1)

A Dieter Rams / Braun-inspired precision pocket instrument for Android — combining a **2-axis spirit level**, a **calibrated millimeter scale**, and an **A-weighted ink seismograph dB meter** inside an anodized aluminum hardware interface.

---

## Instruments

### 01 · Spirit Level (`LEVEL`)
- **Sensor Fusion**: Uses `TYPE_GAME_ROTATION_VECTOR` (gyro + accelerometer without magnetometer drift) with automatic fallback to `ROTATION_VECTOR`, `GRAVITY`, and `ACCELEROMETER`, running on a dedicated background `HandlerThread` with timestamp-based adaptive smoothing.
- **Auto Geometry (`AUTO` / `2D` / `1D`)**: Transitions cleanly between a 2-axis flat bullseye dial and a 1-axis upright edge clinometer with grade percentage.
- **Haptic Alignment Locks**: Crisp single mechanical click at **`0.0°`**, **`45.0°`**, and **`90.0°`** with hysteresis and monotonic-clock cooldown.
- **ET 66 Controls**: `ZERO` relative tare (amber LED), `HOLD` freeze (orange LED, powers down sensor), and `AUTO / 2D / 1D` mode lock (olive LED).

### 02 · Calibrated Millimeter Scale (`RULER`)
- **True Physical Scale**: Left-edge 1 mm / 5 mm / 10 mm graduations derived from display `ydpi`, with optional right-edge `1/16"` imperial scale (`MM / IN`).
- **Vernier Caliper Jaws**: Two draggable Braun Signal Orange hairlines with knurled charcoal thumb-grips, 1 cm haptic detents, and a recessed live span readout.
- **ISO/IEC 7810 ID-1 Calibration (`CAL 85.6`)**: Align any standard credit/ID card (`85.60 mm × 53.98 mm`) directly on the glass to fine-tune DPI accuracy and persist it locally.

### 03 · Acoustic Seismograph (`SOUND`)
- **IEC 61672-1 A-Weighting**: Real-time 44.1 kHz PCM capture through a prewarped 3-section IIR biquad filter cascade on a dedicated `THREAD_PRIORITY_AUDIO` thread.
- **Braun T 3 Acoustic Grille & Ink Recorder**: Live 6×3 perforated dot-matrix VU indicator paired with a recessed scrolling ink seismograph, dashed acoustic reference lines (`30 / 50 / 70 / 85 dB`), peak markers (`≥ 75 dB`), and recessed `MIN / AVG / PEAK` LCD wells.
- **Privacy & Battery First**: Audio is processed locally in memory (never recorded or stored), and `PAUSE` immediately stops and releases `AudioRecord`.

---

## Industrial Design

- **Surfaces**: **Braun Aluminum** (`#E6E5E0`, default), **Braun Slate** (`#1C1D20`), and **System** (`ALU / SLT / SYS` finish switch in the top chassis bar).
- **Functional Color Grammar**: Signal Orange (`#E85D04`) for alignment locks & peaks, Ochre Amber (`#C69214`) for tare & calibration, Sage Olive (`#4A6B53`) for nominal state.
- **Zero-Allocation Rendering**: Static scales, vernier ticks, Skia `Path`s, `Paint`s, and `Brush`es are cached via `Modifier.drawWithCache`; high-frequency telemetry is read in the draw phase.

---

## Building & Testing

```bash
# Run unit tests (LevelMath, RulerMath, IEC 61672-1 A-weighting response)
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build R8-minified release APK (~732 KB)
./gradlew assembleRelease
```

- **Minimum SDK**: Android 8.0 (API 26)
- **Target / Compile SDK**: Android 16 (API 36)
- **Stack**: Kotlin 2.0, Jetpack Compose, Material 3
