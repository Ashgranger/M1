# Zone Zero — Realistic 3D Android Battle Royale

**Zone Zero** is a native Android 3D tactical Battle Royale game built with **Kotlin**, **Jetpack Compose (Material 3)**, and a custom **OpenGL ES 3.0** PBR-inspired rendering engine.

## Features
- **Realistic 3D Open World**: 2 km² island featuring a multi-story downtown city with reflective glass skyscrapers, weathered brick apartments, paved highways with lane markings, concrete river bridges with piers, military bases, and natural outskirts biomes.
- **Photorealistic OpenGL ES 3.0 Rendering**:
  - ACES Filmic tone mapping and screen-space procedural normal bump mapping across terrain, asphalt, brick, concrete, wood, rock, bark, and foliage.
  - Volumetric-style drifting cumulus cloud skybox with Rayleigh/Mie solar scattering and dynamic Clear Daylight, Golden Hour, and Tactical Dusk cycles.
  - Reflective Fresnel ocean and lakes with multi-wave normals and sunlit wave glitter.
  - Sculpted multi-tier conifer trees, flared root trunks, craggy granite boulders, multi-clump concealment bushes, ribbed steel fuel drums, and soft grounded contact shadows.
- **High-Detail 3D Tactical Operative & 360° Lobby Mirror**:
  - Sculpted skeletal character with 2-bone analytical IK arm/leg joints, painted face/shirt/MOLLE/metal textures, Level 1–3 tactical armor & curved Altyn visor helmet, hip frying pan, and slung rifles.
  - Full-screen 360° rotatable 3D Lobby Studio with zoom, armor preview, and weapon stance selector.
- **Complete Battle Royale Gameplay**: C-130 turboprop drop plane, skydiving & parachuting, vehicles, A1–H8 tactical grid minimap with waypoint pins, 10 weapon classes, scopes, grenades, closing blue zone, and local DataStore progression save.

## Download & Build from GitHub

### Prerequisites
- **Android Studio** (Ladybug or newer) with Android SDK 36 installed
- **JDK 17+** (Gradle compiles with Java 11 source/target compatibility)

### Clone & Build
```bash
git clone <your-github-repo-url>
cd zone-zero
./gradlew :app:assembleDebug
```

The debug APK is generated at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Run in Android Studio
1. Open the cloned project folder in **Android Studio**.
2. Wait for Gradle Sync to finish.
3. Connect an Android device (API 24+) or launch an emulator and click **Run**.

> **Note:** Local progression, rank, and cosmetics are saved directly on the device using Jetpack DataStore with zero external server setup required.
