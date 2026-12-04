# AEGIS-0 Offline Provisioning & Field Operations Guide

AEGIS-0 is **offline-first**. Internet access is used only after the user approves a one-time Gemma download (or a future explicit model update); inference, maps, navigation, manuals, mesh and emergency tools work locally. Gemma is downloaded into internal app storage, resumes after interruption, and is promoted to the usable model filename only after exact-size, SHA-256 and LiteRT-LM header verification. A successful install needs no later network access.

---

## 1. Storage Layout & RAM Tier Selection

App-specific external storage holds maps, intelligence data and manuals. The model is kept in internal app-private storage:
```text
/data/user/0/com.aistudio.aegis0.k9xmqt/files/models/
├── gemma-4-E2B-it.litertlm      (recommended for most mid-range devices)
└── gemma-4-E4B-it.litertlm      (high-memory devices)

/sdcard/Android/data/com.aistudio.aegis0.k9xmqt/files/
├── maps/
│   └── region.pmtiles            (PMTiles v3 vector map archive)
├── intel/
│   └── aegis_intel.db            (SQLite R-Tree POIs + IEEE OUI + OpenCelliD)
└── manuals/
    ├── FM21-76.pdf
    └── wilderness_med.txt        (PDF / ZIM / TXT files indexed into SQLite FTS5)
```

| Device RAM Tier | Condition | Recommended Model | Default Inference Backend |
| :--- | :--- | :--- | :--- |
| **Tier A (`>= 8 GB` RAM)** | Flagship / Mid-High | E4B only when runtime memory and thermal headroom permit; otherwise E2B | GPU (`Conserve` drops to CPU) |
| **Tier B (`6 GB` RAM)** | Mid-range | `gemma-4-E2B-it.litertlm` (~2.58 GB) | GPU (`Conserve` drops to CPU) |
| **Tier C (`< 6 GB` RAM)** | Entry / Low-RAM | Non-AI degraded mode | Model auto-init disabled to avoid OOM; Maps, Compass, Mesh, RF Scanner, Morse, GPX, and Manual FTS remain active |

---

## 2. One-time Gemma download and local assets

Open **Status Strip -> Provisioning Checklist -> Choose model & download**. Review the suggested model and size, then confirm. Wi-Fi is the default; mobile data is used only if explicitly selected. Android may ask to allow a progress notification. Pause and resume preserve the partial download. The app verifies the pinned artifact's exact size, SHA-256 and `LITERTLM` header before making it available to the inference engine.

The model catalog is revision-pinned to the upstream LiteRT Community Gemma 4 E2B/E4B bundles. Gemma model terms apply. Downloads are optional; the rest of AEGIS-0 remains available if the download is skipped or fails.

Provision maps, intelligence data and manuals via the file picker or USB:

You can load files either inside the app (**Status Strip -> Provisioning Checklist -> Pick File**) or over USB before deployment:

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

### Integrity Verification (SHA-256)

1. Generate reference hashes on your workstation before field deployment:
   ```bash
   sha256sum gemma-4-E4B-it.litertlm region.pmtiles aegis_intel.db FM21-76.pdf
   ```
2. Open **Provisioning Checklist** in AEGIS-0 and tap **Verify SHA-256** on each present asset to compare the on-device digest against your workstation output.

---

## 3. Building `aegis_intel.db` Offline

Use `scripts/build_aegis_intel_db.py` (Python 3 stdlib only, zero pip installs) to compile OpenStreetMap POIs, IEEE OUI vendor prefixes, and regional OpenCelliD towers into a single read-only SQLite database:

```bash
python3 scripts/build_aegis_intel_db.py \
  --output aegis_intel.db \
  --poi-geojson osm_survival_pois.geojson \
  --oui-csv oui.csv \
  --cell-csv opencellid_region.csv \
  --bbox 37.0,38.0,-123.0,-121.8
```

- **POI GeoJSON/CSV:** Populates `poi(id, name, category, lat, lon)` and `poi_rtree(id, minLat, maxLat, minLon, maxLon)`. Recognized categories: `water`, `hospital`, `shelter`, `ham_repeater`, `pharmacy`, `fuel`, `trailhead`.
- **IEEE OUI CSV:** Normalizes `Assignment` / `prefix` to 6 uppercase hex characters into `oui(prefix, vendor)`.
- **OpenCelliD CSV:** Populates `cell_tower(mcc, mnc, lac, cid, radio, lat, lon)` with an optional `--bbox` filter (`minLat,maxLat,minLon,maxLon`) to keep regional packs compact.

---

## 4. Power Profiles, Battery Drain Targets & Benchmarking

| Power Profile | Battery Threshold | GNSS Duty | LLM Mode | BLE Scan | Screen Mode | Target Continuous Drain (Screen Off / Periodic Check) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Normal** | `>= 30%` | `1 Hz` | GPU, 512 thinking budget | Balanced duty cycle | OLED Tactical Dark | `<= 6% / hr` telemetry + mesh standby |
| **Conserve** | `< 30%` | `0.2 Hz` | CPU, 256 thinking budget | Low-power interval | OLED Tactical Dark | `<= 3.5% / hr` telemetry + mesh standby |
| **Survival** | `< 15%` | On-demand | Unloaded to save RAM/SoC | Duty-cycled | Suggests Night-Red OLED | `<= 1.8% / hr` core compass / mesh |

Measure actual drain on hardware using Android's offline battery profiler:
```bash
adb shell dumpsys batterystats --reset
# Run field profile test for 30-60 minutes with screen off / periodic checks
adb shell dumpsys batterystats --charged com.aistudio.aegis0.k9xmqt
```

---

## 5. Hardening, Security & Field Continuity

- **RF-Silent (`NO TRANSMIT`) Kill-Switch:** Hold 0.8s in the top bar. Immediately cancels active SOS transmissions, disables Nearby/BLE advertising and Wi-Fi active scans, and persists across process restart.
- **Process-Death Continuity:** RF-Silent state, active SOS message note, breadcrumb track recording toggle, dead-man check-in deadline, and `FLAG_SECURE` persist in synchronous commit storage (`ShellPreferences`).
- **Screen Capture Guard (`FLAG_SECURE`) & Duress PIN:** Enable under **Intel -> Field Tools -> Security & Hardening**. Entering the optional Duress PIN at startup opens an isolated empty decoy vault (no waypoints, tracks, chat history, mesh logs, or RF history rendered).
- **Panic Wipe (Hold 3.0s + Confirmation Dialog):** Stops active beacons/model runtime, executes `AegisDatabase.wipeAll()`, wipes Ed25519 mesh identity files, clears `ShellPreferences` and caches, and optionally wipes provisioned `models/`, `maps/`, `intel/`, and `manuals/`.
- **GPX 1.1 & Optical Morse:** Export/import waypoints and tracks offline on **Nav -> Waypoints**; signal optical ITU `1:3:7` Morse via flashlight torch or OLED screen pulse on **Intel -> Field Tools**.

---

## 6. Known Integration Caveats (`TODO_VERIFY_API`)

Verify these items during hardware testing against target device/dependency versions:
1. **`LiteRtLlmEngine.kt` (`litertlm-android:0.18.0`):** Exact `EngineConfig` (`maxNumTokens`, `cacheDir`), `ConversationConfig` thinking budget / `automaticToolCalling`, multimodal `Content.ImageBytes`, and `Message.toolCalls` property signatures are marked `// TODO_VERIFY_API` pending physical arm64-v8a device verification.
2. **`ManualVaultRepository.kt`:** Uncompressed PDF text streams, plain `.txt`, and basic `.zim` UTF-8 text chunks are indexed in pure Kotlin; `FlateDecode`-compressed PDFs or XZ/Zstd ZIM clusters require linking native Pdfium/MuPDF or `libzim` JNI (`// TODO_VERIFY_API`).
3. **Encrypted Vector DB (`AegisDatabase` + SQLCipher):** SQLite FTS5 and R-Tree execute natively inside the SQLCipher/Room database; full `sqlite-vec` C extension loading requires bundling the `arm64-v8a` native `.so` into SQLCipher's extension loader (`TODO_VERIFY_API` if dense embedding RAG is added alongside FTS5).
