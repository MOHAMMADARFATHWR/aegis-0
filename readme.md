<div align="center">

<!-- Animated Tactical OLED Hero Banner -->
<img src="docs/assets/aegis_hero_banner.svg" alt="AEGIS-0 Tactical Offline Survival Command" width="100%" />

<br/><br/>

<!-- Status & Tech Stack Badges -->
<p>
  <img src="https://img.shields.io/badge/Platform-Android%2012%2B%20(API%2031–36)-10B981?style=for-the-badge&logo=android&logoColor=white&labelColor=0D141D" alt="Android API 31-36"/>
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20M3%20Expressive-F59E0B?style=for-the-badge&logo=jetpackcompose&logoColor=white&labelColor=0D141D" alt="Jetpack Compose Material 3 Expressive"/>
  <img src="https://img.shields.io/badge/AI-Gemma%204%20LiteRT--LM-38BDF8?style=for-the-badge&logo=google&logoColor=white&labelColor=0D141D" alt="Gemma 4 LiteRT-LM"/>
  <img src="https://img.shields.io/badge/Maps-MapLibre%20PMTiles%20%2B%20OSM%20A*-06B6D4?style=for-the-badge&logo=openstreetmap&logoColor=white&labelColor=0D141D" alt="MapLibre PMTiles + OSM A*"/>
  <img src="https://img.shields.io/badge/Crypto-SQLCipher%20AES--256%20%2B%20Ed25519-EF4444?style=for-the-badge&logo=letsencrypt&logoColor=white&labelColor=0D141D" alt="SQLCipher AES-256 + Ed25519"/>
</p>

<!-- Quick-Jump Navigation Bar -->
<p>
  <a href="#-live-app-showcase--screenshots"><strong>📸 App Showcase</strong></a> •
  <a href="#-interactive-module-explorer"><strong>🧭 Modules</strong></a> •
  <a href="#-system-architecture"><strong>⚡ Architecture</strong></a> •
  <a href="#-safety-gates--security-hardening"><strong>🛡️ Safety &amp; Security</strong></a> •
  <a href="#-storage-layout--ram-tiers"><strong>💾 RAM Tiers</strong></a> •
  <a href="#-offline-provisioning-guide"><strong>📦 Provisioning</strong></a> •
  <a href="#-power-profiles--battery-targets"><strong>🔋 Power Profiles</strong></a> •
  <a href="#-pre-deployment-operator-checklist"><strong>✅ Field Checklist</strong></a>
</p>

</div>

<img src="docs/assets/aegis_divider.svg" alt="divider" width="100%" />

> **AEGIS-0** is an **offline-first, zero-cloud Android tactical survival & field-operations platform** built in Kotlin & Jetpack Compose (Material 3 Expressive). Internet access is requested *only* if you approve an optional one-time on-device Gemma 4 download or pre-cache map tiles before heading off-grid. Once provisioned, **AI reasoning, vector maps, A\* walking routes, encrypted BLE/Nearby DTN mesh messaging, RF OSINT, survival manuals, and emergency SOS operate 100% locally**—with hardware-enforced **RF-Silent** and **Night-Red OLED** preservation modes.

---

## 📸 Live App Showcase & Screenshots

### Animated Interface Previews (4 Tactical Hubs)

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/screen_command_live.svg" alt="Command Hub Animated Preview" width="230"/><br/>
      <strong>01 • COMMAND HUB</strong><br/>
      <sub>Gemma 4 On-Device • Bento HUD • Glass-Box Tool Cards</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/screen_nav_live.svg" alt="Offline Vector Nav Animated Preview" width="230"/><br/>
      <strong>02 • TACTICAL NAV</strong><br/>
      <sub>PMTiles v3 • OSM A* Walking • Collapsible Tool Rail</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/screen_mesh_live.svg" alt="Encrypted Mesh and SOS Animated Preview" width="230"/><br/>
      <strong>03 • OFF-GRID MESH</strong><br/>
      <sub>Live Peer Radar • Ed25519 DTN • Slide-to-Arm SOS</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/screen_intel_live.svg" alt="Intel Vault and Field Tools Animated Preview" width="230"/><br/>
      <strong>04 • INTEL &amp; TOOLS</strong><br/>
      <sub>FTS5 Vault • RF OSINT • Optical ITU Morse • Duress</sub>
    </td>
  </tr>
</table>

<details open>
<summary><strong>📱 Real Android Device Capture — Tactical Compass-Only Fallback Mode (Click to collapse)</strong></summary>
<br/>
<table>
  <tr>
    <td align="center" width="38%">
      <img src="docs/screenshots/app_live_nav_compass.png" alt="AEGIS-0 Real Android Capture — Nav Compass Mode" width="280"/>
    </td>
    <td valign="top" width="62%">
      <h3>Zero-Map Graceful Degradation on Real Hardware</h3>
      <p>
        Even before pushing a <code>region.pmtiles</code> archive—or on hardware where OpenGL ES 3.0 vector rendering is unavailable—AEGIS-0 automatically renders a high-contrast <strong>OLED Compass Grid Fallback</strong> with:
      </p>
      <ul>
        <li><strong>True vs. Magnetic Azimuth Ring</strong> with live WMM declination readout (<code>Decl +13.2°</code>)</li>
        <li><strong>Top Global Status Strip</strong> showing live GNSS satellites, AI engine state, Mesh peers, and the <code>0.8s Hold RF-ON / RF-SILENT</code> kill-switch</li>
        <li><strong>One-Tap Coordinates Capsule</strong> cycling between <code>DD</code>, <code>DMS</code>, <code>UTM</code>, and <code>MGRS</code></li>
        <li><strong>Offline POI &amp; Waypoint Drawer</strong> (Water, Hospital, Shelter, Ham Repeater, Pharmacy) + <strong>GPX 1.1</strong> export/import</li>
        <li><strong>Floating Material 3 Expressive Dock</strong> with generous spacing and zero HUD overlap</li>
      </ul>
    </td>
  </tr>
</table>
</details>

<img src="docs/assets/aegis_divider.svg" alt="divider" width="100%" />

## 🧭 Interactive Module Explorer

Click any module below to expand its full capability set, gestures, and offline engines:

<details>
<summary><strong>🤖 01 • COMMAND HUB — On-Device Gemma 4 Agent &amp; Glass-Box Tool Sandbox</strong></summary>

- **On-Device Inference (`LiteRT-LM`):** Runs revision-pinned `gemma-4-E2B-it.litertlm` (~2.58 GB) or `gemma-4-E4B-it.litertlm` completely offline with GPU acceleration (automatic CPU fallback on Conserve power profile or emulators).
- **Glass-Box Tool Transparency:** Every local tool call (`get_location`, `get_telemetry`, `query_nearby_pois`, `search_manuals`, `prepare_mesh_broadcast`) is displayed in an inspectable **Glass-Box Tool Card** with verified parameters and results—zero silent actions.
- **2×2 Compact Telemetry Bento HUD:** Live Heading (`TRUE`/`MAG`), GNSS Altitude, Barometric Pressure & 3-hour storm-drop trend, and Battery/Power Profile.
- **Multimodal & Voice Input:** Attach field photos via zero-permission Android Photo Picker or dictate hands-free using on-device speech recognition.
- **Human-in-the-Loop TX Gate:** AI-drafted mesh transmissions require an explicit **1.2-second physical hold** and are hard-blocked whenever **RF-Silent** is active.

</details>

<details>
<summary><strong>🗺️ 02 • TACTICAL NAV — PMTiles v3 Vector Maps, OSM A* Walking &amp; Compass</strong></summary>

- **MapLibre GL Native (`TextureView` mode):** Renders local `pmtiles://` offline vector archives or pre-cached OpenStreetMap tile regions (`mbgl-offline.db`) in OLED Dark or Night-Red styles.
- **Offline OSM Pedestrian A\* Router (`OsmWalkingRouter`):** Computes multi-waypoint walking routes entirely offline over cached OpenStreetMap trail/road graphs, with route-point picker and live backtrack navigation.
- **Community Hazard Overlay:** Recent mesh reports for flooding, fire/smoke, blocked roads, and infrastructure damage appear as offline map pins. A route passing within 300 m of a reported hazard shows an advisory to verify conditions locally; reports are not treated as verified truth and do not automatically reroute.
- **Live Orientation & Track Breadcrumbs:** Real-time heading cone, north-up / heading-up toggle, persistent track recorder, R-Tree spatial POI search (`aegis_intel.db`), and **GPX 1.1** import/export.
- **Collision-Free HUD:** Flex-weighted coordinate pill on the left, collapsible tactical tool rail on the right, and bottom sheet search anchored cleanly above the floating dock.

</details>

<details>
<summary><strong>📡 03 • OFF-GRID MESH — Encrypted BLE GATT + Nearby DTN &amp; SOS State Machine</strong></summary>

- **Dual Local Transports:** Combines Bluetooth Low Energy GATT (`BleGattTransport`) and Wi-Fi Direct / Nearby Connections (`NearbyTransport`) with store-carry-forward **DTN multi-hop routing** (`DtnRouter`).
- **Cryptographic Identity (`MeshCrypto`):** Hardware-backed Ed25519 signing keys verify sender authenticity and prevent replay/spoofing across `PUBLIC`, `DIRECT`, and `SOS` channels.
- **Live Peer Radar Canvas:** Visualizes active nearby peers, hop counts, and RSSI signal quality in real time.
- **Community Disaster Reports:** Publish a hazard type, severity, short field note, and current location when available. Reports use the existing signed mesh feed, receive high forwarding priority, and remain in the active hazard overlay for 24 hours.
- **Search & Rescue Coordination:** Create tasks and post `ACTIVE` / `RESOLVED` updates through the encrypted group channel. Configure the shared group passphrase first; avoid including personal or sensitive details.
- **Delivery Receipts & Priority Relay:** Signed ACK receipts can travel across relay nodes to the original sender. ACKs require a known sender key, and hazard/rescue traffic is queued below SOS priority.
- **Zero-Accidental-Trigger SOS:** Requires **Slide-to-Arm** → **5-second haptic countdown** before broadcasting signed `SosEmergencyPacket` beacons with GPS fix, accuracy, battery level, and emergency category.

</details>

<details>
<summary><strong>🔍 04 • INTEL &amp; FIELD TOOLS — FTS5 Manual Vault, Passive RF OSINT &amp; Hardening</strong></summary>

- **Offline Survival Manual Vault (`ManualVaultRepository`):** Indexes local `.pdf`, `.txt`, and `.zim` survival manuals into an encrypted SQLite **FTS5** full-text index via a resumable foreground service (`VaultIndexForegroundService`), plus built-in static First-Aid Triage Protocol cards (`Severe Bleeding`, `Hypothermia`, `Thermal Burns`, `Fractures`) available even on `< 6 GB` Tier C devices.
- **Passive RF OSINT (`RfScanHal` + `RfIntelRepository`):** Correlates local BLE/Wi-Fi/cell sightings against offline IEEE OUI vendor tables and regional OpenCelliD towers inside `aegis_intel.db` (strictly passive when RF-Silent is active).
- **Field Survival Utilities:**
  - **Optical ITU `1:3:7` Morse Sender:** Camera torch + full-screen OLED flasher for silent visual signaling.
  - **Dead-Reckoning Step Integrator:** Tracks step distance & bearing when GNSS lock is lost.
  - **Solar Ephemeris:** Offline sunrise, sunset, golden-hour, and twilight calculations from coordinates.
  - **Dead-Man Check-In Timer:** Configurable countdown with haptic alarm and optional auto-SOS escalation.

</details>

<img src="docs/assets/aegis_divider.svg" alt="divider" width="100%" />

## ⚡ System Architecture

<div align="center">
  <img src="docs/assets/aegis_architecture_flow.svg" alt="AEGIS-0 Animated System Architecture" width="100%" />
</div>

<details>
<summary><strong>🔄 Interactive Mermaid Diagram — RF-Silent Kill-Switch &amp; SOS Beacon State Machine</strong></summary>

```mermaid
stateDiagram-v2
    [*] --> Standby: App Launch (Cold Start, Lazy Map Engine)

    state "RF-ACTIVE (Normal / Conserve)" as RfActive {
        Standby --> MeshListening: BLE GATT + Nearby Ready
        MeshListening --> SosArmed: Slide-to-Arm SOS
        SosArmed --> SosCountdown: 5s Haptic Countdown
        SosCountdown --> MeshListening: Operator Cancel
        SosCountdown --> SosBroadcasting: Countdown Elapsed
        SosBroadcasting --> MeshListening: Stop SOS Beacon
    }

    RfActive --> RfSilent: Hold 0.8s RF-Silent Kill-Switch
    state "RF-SILENT (NO TRANSMIT)" as RfSilent {
        [*] --> EmissionsBlocked: Cancel SOS • Stop BLE/Nearby Adv • Block AI TX
        EmissionsBlocked --> PassiveOnly: GNSS • Compass • Maps • Manuals • Torch Morse Active
    }
    RfSilent --> RfActive: Hold 0.8s Re-Enable RF

    RfActive --> PanicWipe: Hold 3.0s + Confirm
    RfSilent --> PanicWipe: Hold 3.0s + Confirm
    PanicWipe --> [*]: Wipe SQLCipher DB, Ed25519 Keys, Prefs & Optional Assets
```

</details>

<img src="docs/assets/aegis_divider.svg" alt="divider" width="100%" />

## 🛡️ Safety Gates & Security Hardening

| Protection Layer | Trigger Gesture | Enforced Behavior |
| :--- | :--- | :--- |
| **RF-Silent (`NO TRANSMIT`)** | **Hold `0.8s`** in Top Status Strip | Immediately cancels active SOS transmissions, shuts down BLE/Nearby advertising and active Wi-Fi scans, and persists across process restart. |
| **AI Mesh TX Gate** | **Hold `1.2s`** on Tool Approval Card | Prevents the on-device LLM from ever transmitting over radio without explicit physical confirmation. |
| **SOS Beacon Arm** | **Slide-to-Arm + `5s` Countdown** | Eliminates pocket-dial false distress signals; includes haptic ticks and instant abort. |
| **Screen Capture Guard** | Toggle in **Intel → Security** | Applies Android `WindowManager.LayoutParams.FLAG_SECURE` to block screenshots and recents thumbnails. |
| **Encrypted SQLCipher Vault** | Always On (Android Keystore) | Encrypts waypoints, tracks, mesh messages, RF logs, and FTS5 manual chunks at rest with AES-256. |
| **Duress Decoy PIN** | Enter Duress PIN at Lock Screen | Opens an isolated empty decoy vault—hiding all waypoints, tracks, chats, mesh logs, and RF sightings. |
| **Panic Wipe** | **Hold `3.0s` + Confirm Dialog** | Halts beacons/LLM, calls `AegisDatabase.wipeAll()`, destroys Ed25519 mesh keys, clears `ShellPreferences`/caches, and optionally wipes `models/`, `maps/`, `intel/`, and `manuals/`. |
| **Night-Red OLED Mode** | Status Strip / Settings / Low-Light Prompt | Shifts the entire UI and vector map overlays to low-luminance deep crimson to preserve scotopic night vision. |

---

## 💾 Storage Layout & RAM Tiers

App-private internal storage holds verified Gemma models; app-specific external storage holds maps, intelligence tables, and manuals:

```text
/data/user/0/com.aistudio.aegis0.k9xmqt/files/models/
├── gemma-4-E2B-it.litertlm      # Recommended for most 6–8 GB devices (~2.58 GB)
└── gemma-4-E4B-it.litertlm      # High-memory flagship devices (>= 10 GB total, >= 5.5 GB free)

/sdcard/Android/data/com.aistudio.aegis0.k9xmqt/files/
├── maps/
│   └── region.pmtiles           # Protomaps PMTiles v3 offline vector map archive
├── routing/
│   └── osm_*.json               # Pre-cached OpenStreetMap pedestrian A* graphs
├── intel/
│   └── aegis_intel.db           # Unified SQLite R-Tree POIs + IEEE OUI + OpenCelliD
└── manuals/
    ├── FM21-76.pdf              # Uncompressed PDF / ZIM / TXT indexed into SQLite FTS5
    └── wilderness_med.txt
```

| Device RAM Tier | Condition | Recommended Model | Default Inference Backend |
| :--- | :--- | :--- | :--- |
| **Tier A (`>= 8 GB` RAM)** | Flagship / Mid-High | `E4B` when runtime RAM (`>= 5.5 GB` free) & thermals permit; else `E2B` | GPU (`Conserve` & emulators drop to CPU) |
| **Tier B (`6 GB` RAM)** | Mid-range | `gemma-4-E2B-it.litertlm` (~2.58 GB) | GPU (`Conserve` & emulators drop to CPU) |
| **Tier C (`< 6 GB` RAM)** | Entry / Low-RAM | Non-AI degraded mode | Auto-init disabled to prevent OOM; Maps, Compass, Mesh, RF Scanner, Morse, GPX, and FTS5 Manuals stay 100% active |

---

## 📦 Offline Provisioning Guide

> Full field provisioning documentation is also mirrored in [`README_PROVISIONING.md`](README_PROVISIONING.md).

<details open>
<summary><strong>1️⃣ One-Time In-App Gemma 4 Download &amp; Integrity Verification</strong></summary>

1. Open **Status Strip → Provisioning Checklist → Choose model &amp; download**.
2. Review the RAM-matched model recommendation and exact download size, then confirm (Wi-Fi by default; mobile data only if explicitly enabled).
3. Downloads run in a resumable foreground service (`GemmaDownloadService`). Partial transfers survive interruptions.
4. Before activation, AEGIS-0 verifies **exact byte size**, **SHA-256 digest**, and the **`LITERTLM` binary header**.

</details>

<details>
<summary><strong>2️⃣ USB / ADB Asset Push &amp; Workstation SHA-256 Verification</strong></summary>

Load offline assets either via the in-app file picker (**Provisioning Checklist → Pick File**) or over USB before field deployment:

```bash
PKG="com.aistudio.aegis0.k9xmqt"
BASE="/sdcard/Android/data/$PKG/files"

adb shell mkdir -p "$BASE/models" "$BASE/maps" "$BASE/intel" "$BASE/manuals"

# 1. Offline vector map pack (Protomaps PMTiles v3)
adb push region.pmtiles "$BASE/maps/region.pmtiles"

# 2. Unified POI R-Tree + IEEE OUI + OpenCelliD database
adb push aegis_intel.db "$BASE/intel/aegis_intel.db"

# 3. Survival manuals (uncompressed PDF text streams / ZIM / TXT)
adb push FM21-76.pdf "$BASE/manuals/FM21-76.pdf"
```

Verify digests on your workstation, then tap **Verify SHA-256** in **Provisioning Checklist**:

```bash
sha256sum gemma-4-E4B-it.litertlm region.pmtiles aegis_intel.db FM21-76.pdf
```

</details>

<details>
<summary><strong>3️⃣ Building <code>aegis_intel.db</code> Offline (Zero Pip Installs)</strong></summary>

Compile OpenStreetMap POIs, IEEE OUI vendor prefixes, and regional OpenCelliD towers into a single read-only SQLite database using Python 3 stdlib only:

```bash
python3 scripts/build_aegis_intel_db.py \
  --output aegis_intel.db \
  --poi-geojson osm_survival_pois.geojson \
  --oui-csv oui.csv \
  --cell-csv opencellid_region.csv \
  --bbox 37.0,38.0,-123.0,-121.8
```

- **POI GeoJSON/CSV:** Populates `poi(id, name, category, lat, lon)` + `poi_rtree(...)` (`water`, `hospital`, `shelter`, `ham_repeater`, `pharmacy`, `fuel`, `trailhead`).
- **IEEE OUI CSV:** Normalizes 6-hex uppercase prefixes into `oui(prefix, vendor)`.
- **OpenCelliD CSV:** Populates `cell_tower(mcc, mnc, lac, cid, radio, lat, lon)` with optional `--bbox` bounding filter.

</details>

---

## 🔋 Power Profiles & Battery Targets

| Power Profile | Battery Threshold | GNSS Duty | LLM Mode | BLE Scan | Screen Mode | Target Continuous Drain |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Normal** | `>= 30%` | `1 Hz` | GPU, 512 thinking budget | Balanced duty cycle | OLED Tactical Dark | `<= 6% / hr` telemetry + mesh standby |
| **Conserve** | `< 30%` | `0.2 Hz` | CPU, 256 thinking budget | Low-power interval | OLED Tactical Dark | `<= 3.5% / hr` telemetry + mesh standby |
| **Survival** | `< 15%` | On-demand | Unloaded to save RAM/SoC | Duty-cycled | Suggests Night-Red OLED | `<= 1.8% / hr` core compass / mesh |

<details>
<summary><strong>📊 Hardware Battery Benchmarking Commands</strong></summary>

```bash
adb shell dumpsys batterystats --reset
# Run field profile test for 30–60 minutes with screen off / periodic checks
adb shell dumpsys batterystats --charged com.aistudio.aegis0.k9xmqt
```

</details>

---

## ✅ Pre-Deployment Operator Checklist

Use this interactive checklist before heading off-grid:

- [ ] **Model Ready:** Gemma 4 E2B or E4B downloaded and verified (`SHA-256` + `LITERTLM` header)
- [ ] **Offline Maps:** Regional `region.pmtiles` pushed *or* local OSM tile area + walking graph cached in **Nav → Offline Tiles**
- [ ] **Intel DB:** `aegis_intel.db` built for target `--bbox` and verified via **Provisioning Checklist**
- [ ] **Manual Vault:** Survival PDFs / TXT / ZIM indexed into SQLCipher FTS5
- [ ] **RF-Silent Drill:** Tested **0.8s hold** kill-switch and confirmed radio silence persists across app restart
- [ ] **Security Setup:** Configured normal lock PIN, optional Duress PIN, and `FLAG_SECURE`

---

## 🛠️ Build, Test & Hardware Verification

<details>
<summary><strong>⚙️ Gradle Build &amp; Robolectric Unit Test Commands</strong></summary>

```bash
# Build debug APK
gradle :app:assembleDebug

# Run full local JVM + Robolectric test suite
gradle :app:testDebugUnitTest
```

</details>

<details>
<summary><strong>🧪 Known Integration Caveats (<code>TODO_VERIFY_API</code>)</strong></summary>

Verify these items during physical `arm64-v8a` device testing against target dependency versions:
1. **`LiteRtLlmEngine.kt` (`litertlm-android:0.18.0`):** Exact `EngineConfig` (`maxNumTokens`, `cacheDir`), `ConversationConfig` thinking budget / `automaticToolCalling`, multimodal `Content.ImageBytes`, and `Message.toolCalls` property signatures are marked `// TODO_VERIFY_API`.
2. **`ManualVaultRepository.kt`:** Uncompressed PDF text streams, plain `.txt`, and basic `.zim` UTF-8 text chunks are indexed in pure Kotlin; `FlateDecode`-compressed PDFs or XZ/Zstd ZIM clusters require linking native Pdfium/MuPDF or `libzim` JNI (`// TODO_VERIFY_API`).
3. **Encrypted Vector DB (`AegisDatabase` + SQLCipher):** SQLite FTS5 and R-Tree execute natively inside the SQLCipher/Room database; full `sqlite-vec` C extension loading requires bundling the `arm64-v8a` native `.so` into SQLCipher's extension loader (`TODO_VERIFY_API` if dense embedding RAG is added alongside FTS5).

</details>

<img src="docs/assets/aegis_divider.svg" alt="divider" width="100%" />

<div align="center">
  <sub><strong>AEGIS-0</strong> • Built for Zero-Signal Resilience • Offline-First Tactical Survival OS for Android</sub>
</div>
