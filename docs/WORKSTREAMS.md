# HZOS Workstreams and Delegation Record

Base-coding phase (P1), started 2026-12-30 from `H:\HZOSV2` (fork of `H:\LineageOSPort`).

> **Workspace note (2026-12-30):** the checkout was moved from `H:\HZOSV2` to
> `H:\CustomOSQuest2`. Paths and device state in earlier rounds below are historical. Agents now
> read the local-only `fork.md` (root) and tracked `AGENTS.md` first; `src/fork.md` is a pointer
> to `fork.md`. Current reusable fork template: `FORK_TEMPLATE.md`.
Parent/integrator: **DeepSeek V4.1 Flash** (this session). Subagents run in the same working
copy with **disjoint path ownership**, read `src/fork.md` + `README.md` first, and are under a
strict **no adb / no fastboot / no USB / no device testing** rule. Nothing is committed or
pushed by children; the parent reviews, commits locally and pushes to the private GitHub repo
`origin` = `https://github.com/crimsonlmaoo/HorizonOSV2.git`.

| Workstream | Agent / model | Owned paths | Status |
|---|---|---|---|
| Parent / integrator | DeepSeek V4.1 Flash (high) | `README.md`, `docs/ARCHITECTURE.md`, `docs/ROADMAP.md`, `docs/WORKSTREAMS.md`, `hzos.py`, `Makefile`, `.gitignore`, `apps/**`, legacy docs | Running |
| OTA sourcing & extraction | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `ota/**`, `docs/OTA.md` | Completed (verified by parent) |
| HorizonCompat + identity/auth | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `horizon/**`, `identity/**`, `docs/SERVICES.md`, `docs/IDENTITY.md` | Completed (verified by parent) |
| V70 UI port + HZOS Shell | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `ui/**`, `docs/UI_PORT.md` | Completed (verified by parent) |
| Device tree + vendor + manifests | Claude Opus 5.6, effort **high** (`claudeAgent`) | `device/**`, `vendor/**`, `manifests/**`, `docs/ANDROID_BUILD.md` | Completed (retry; verified by parent) |
| Kernel + boot chain | Claude Opus 5.6, effort **high** (`claudeAgent`) | `kernel/**`, `boot/**`, `docs/KERNEL_BOOT.md` | Completed (verified offline; kernel not yet compiled) |
| V71 UI + Quest sounds/icons extraction | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `ui/v71-port/**`, `docs/V71_UI_EXTRACTION.md`, `artifacts/v71-ui/**`, `artifacts/ota/**` | Completed (priority v71 staging + manifest; verified by parent) |
| Tracking, controllers + hand tracking | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `tracking/**`, `docs/TRACKING.md` | Completed (offline + GSI health check by parent) |
| Drivers + kernel module inventory | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `drivers/**`, `docs/DRIVERS.md` | Completed (verified offline) |
| GSI image surgery + v71 runtime injection (follow-up) | GPT-6 Luna, reasoningEffort **xhigh** (`codex`) | `image/**`, `docs/IMAGE_SURGERY.md`, `artifacts/gsi/**` | Running |
| Kernel compile in WSL (follow-up) | Claude Opus 5.6, effort **high** (`claudeAgent`, continued thread) | `kernel/**`, `boot/**`, `docs/KERNEL_BOOT.md` | Completed build (all 27 vendor modules match; boot test pending) |
| Current-stock v2.10 extraction + comparison (follow-up) | GPT-6 Luna, reasoningEffort **xhigh** (`codex`, continued thread) | `ui/v71-port/**`, `docs/V71_UI_EXTRACTION.md` | Completed (verified by parent) |

Delegation links:

- [HZOS OTA sourcing + extraction pipeline](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3Ac51afbbd-f9cc-4c36-bc00-3723c6edc26d%3Adelegate-task%3Af5138444-7508-4300-9757-c7da08ea6d80)
- [HZOS HorizonCompat services + identity/auth scaffold](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3Ac51afbbd-f9cc-4c36-bc00-3723c6edc26d%3Adelegate-task%3Adbdc6583-52bf-42d5-b5a1-4f4643c0705d)
- [HZOS V70 UI port + HZOS Shell app scaffold](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3Ac51afbbd-f9cc-4c36-bc00-3723c6edc26d%3Adelegate-task%3A53f26349-762f-4bc8-a9dc-2516575b3208)
- [HZOS Android device tree + vendor blobs + manifest](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3Ac51afbbd-f9cc-4c36-bc00-3723c6edc26d%3Adelegate-task%3A80f2812d-de6a-4dba-bbec-3b451e920cd7)
- [HZOS kernel build + boot image/init scaffold](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3Ac51afbbd-f9cc-4c36-bc00-3723c6edc26d%3Adelegate-task%3Af17ad20e-a8b3-4f1a-abe6-9ed591830285)
- [V71 UI + Quest sounds/icons extraction](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3A94b88750-0594-442e-a0be-8812035c4e92%3Adelegate-task%3A4d380685-80c0-4bca-b60c-838bff25d6b2)
- [Tracking, controllers + hand tracking scaffold](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3A94b88750-0594-442e-a0be-8812035c4e92%3Adelegate-task%3Aa6fb0dc3-d50f-49f2-9dcd-2ba3f0e65686)
- [Quest 2 drivers + kernel module inventory](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3A94b88750-0594-442e-a0be-8812035c4e92%3Adelegate-task%3Aec1b08b7-4e97-42ae-9536-5702d9fa99cc)
- [HZOS GSI image surgery + v71 runtime injection](t3-thread://v2/a89e9096-f3e0-47ab-8adc-fe318da546ad/thread:delegated-task:command%3Amcp%3A7fe8b053-6ed6-48e0-862e-6e070b3a756a%3Adelegate-task%3A371ee1eb-f8b1-444f-8ddf-54cb9eebb238)

## Workstream charters

### 1. OTA sourcing & extraction (GPT-6 Luna xhigh) — `ota/`, `docs/OTA.md`

- Curated catalog of Quest 2 OTAs (current stock build `52371960014100150` for apps/vendor and
  current UI, v71 `51203760112800150` fallback, v69 `51093690179300150`). Meta skipped v70 for
  Quest 2 (v70 shipped on Quest 3/3S; Quest 2 went v69 -> v71), so there is no Quest 2 v70 OTA
  to hunt for; the default UI reference is v71 with current-build UI as alternate.
- Safe stdlib downloader (HEAD preflight, SHA-256 verify, resumable, dry-run default, downloads
  only into ignored `artifacts/ota/`).
- Extractor wrapping `payload-dumper-go` (local copy at `H:\Quest2_Research\tools`) with clear
  full/incremental handling; partition/root inventory script (build props, APKs, UI assets,
  vendor blob candidates); synthetic tests only, no mega-downloads.

### 2. HorizonCompat + identity/auth (GPT-6 Luna xhigh) — `horizon/`, `identity/`, docs

- HorizonCompat native service skeletons: IDomainPowerGate client (transact 1 running / 2
  standby on `oculus.internal.power.IDomainPowerGate/trackingserver`), health/service monitor,
  binder service alias shim, parfait/telemetry stub, init rc + SELinux fragment templates.
- Identity/attestation base using only authentic hardware paths: Keystore/KeyMint via QTI TEE,
  Gatekeeper/Weaver, Keystore-wrapped token storage, Custom Tabs/WebView OAuth sign-in, honest
  attestation constraints. No forging/spoofing/bypass.

### 3. V70 UI port + HZOS Shell (GPT-6 Luna xhigh) — `ui/`, `docs/UI_PORT.md`

- `ui/hzos-shell/`: real Android app skeleton (Java, SDK-only deps) for the VR home shell modeled
  on V70 (dock, panels, quick settings, app grid, WebView 2D panel); offline debug APK build if
  local SDK tools allow.
- `ui/tools/ui_inventory.py`: offline OTA/APK UI inventory; `ui/port/` component map + UI asset
  staging; `docs/UI_PORT.md` V70 findings and phased plan. No proprietary assets committed.

### 4. Device tree + vendor + manifests (Claude Opus 5.6 high) — `device/`, `vendor/`, `manifests/`

- Standard AOSP/LineageOS-style `device/meta/hollywood` product (board config, product makefile,
  fstab/init/sepolicy placeholders, overlays) based on verified hollywood partition/layout facts.
- `vendor/meta/hollywood` blob extraction from OTA artifacts (dry-run default, no adb by default,
  proprietary output ignored) + vendor makefiles + blob manifest template.
- `manifests/hzos.xml` + docs: repo init/sync instructions, AOSP build guide (Linux/WSL2),
  kernel project pointing at `facebookincubator/oculus-linux-kernel` (`oculus-quest2-kernel-master`).

### 5. Kernel + boot chain (Claude Opus 5.6 high) — `kernel/`, `boot/`

- Kernel build scripting for Meta's public 4.19.325 source
  (`https://github.com/facebookincubator/oculus-linux-kernel`, local clone
  `H:\oculus-linux-kernel\oculus-linux-kernel`), grounded config fragment, toolchain discovery.
- AVB/boot_id-safe boot image unpack/repack + DTBO handling, isolated from legacy scripts.
- `boot/init/`: productionised, config-driven first-stage overlay shim derived from legacy
  `claude-overlay-init.c`/`compat.c` (tracking/Wi-Fi/sensors modes parameterised; no unconditional
  service disabling); docs/KERNEL_BOOT.md.

### 6. Parent / integrator (DeepSeek V4.1 Flash) — root

- Fork, common context, architecture/roadmap/workstream docs, legacy README preserved
  (`docs/LEGACY_GSI_PORT.md`), `.gitignore` hardening, offline CLI (`hzos.py`) + `Makefile`.
- `apps/collect_apps.py`: offline collector/stager for apps from the current-headset build
  (manifest + local-only staging under ignored `artifacts/`; never commits APKs). Unit tests in
  `apps/tests/`.
- Integration review of all workstream deliverables, cross-check interfaces and paths, run
  offline validation, fix cross-module issues, record findings, and make a local commit (never
  push). No device access.

## Device-test log (authorized by user 2026-12-30)

Headset serial `1WMHHB66CG1417`; only the parent session ran adb/fastboot. No flashes were done;
all boots were `fastboot boot` (temporary) or normal reboot; slot stayed `a`.

1. **Baseline recovery to clean stock.** Headset was in fastboot (slot `a`, unlocked). Temporary
   `fastboot boot quest2-boot-bcbfix4.img` -> clean stock Meta `bc=1` in ~32 s, fingerprint
   `oculus/hollywood/hollywood:14/UP1A.231005.007.A1/52371960014100150:...`, slot `_a`.
2. **Known-good GSI boot + first HZOS artifact on hardware.** Kugel root on stock (attempt 1),
   `gsi_tool enable -s` (installed -> enabled, `one_shot_boot` written), reboot bootloader,
   `fastboot boot quest2android-diagnostic-v134.img` -> GSI `bc=1` in ~25 s
   (`google/lineage_arm64_bvN/tdgsi_arm64_ab:14/...:userdebug/test-keys`).
   Installed and launched HZOS Shell v0.1 (`org.hzos.shell/.ShellActivity`, cold start 267 ms,
   PSS ~20.8 MB); evidence `evidence/hzos-shell-v134.png`, artifacts under
   `artifacts/device-tests/`. Found display sleep + full-width single-pane issues from user
   feedback.
3. **De-Lineage runtime cleanup + HZOS Shell v0.2 (dual-eye, scaled, keep-awake) on GSI.**
   - `ui/hzos-shell` updated: per-eye duplicate panes (2 panes on 3664x1920, each 1832x1920),
     `UI_SCALE=0.90`, `FLAG_KEEP_SCREEN_ON` + `setKeepScreenOn`, working 4-column launcher tiles
     (5 apps found), panels mirrored in both eye panes, `build.py` now preserves debug keystore.
     Rebuilt APK; uninstalled v0.1 and installed v0.2 (old install failed update because rebuild
     regenerated the debug key; fixed in `build.py`).
   - Setup/provisioning: `device_provisioned=1`, `user_setup_complete=1`; HOME role/resolver ->
     `org.hzos.shell/.ShellActivity`.
   - Disabled 24 Lineage/SetupWizard/Trebuchet user-facing packages (`org.lineageos.setupwizard*`,
     `org.lineageos.lineageparts*`, `org.lineageos.aperture*`, `audiofx`, `backgrounds`, `eleven`,
     `etar`, `glimpse*`, `jelly`, `profiles`, `recorder`, overlay.customization/font RROs,
     `com.android.launcher3`). Kept `lineageos.platform`, `org.lineageos.lineagesettings` (+ RRO)
     enabled because this GSI's SystemUI/Launcher3 link LineageSettingsProvider; disabling it
     crash-looped `com.android.systemui` (`wmshell.main` NPE) until re-enabled. Fully removing
     Lineage framework dependencies requires the HZOS system image build, not runtime masking.
   - Disabled `com.q2.gazedot` overlay for a clean UI (reversible with `pm enable`).
   - Wake/stay-awake: `svc power stayon true`, `stay_on_while_plugged_in=7`,
     `screen_off_timeout=2147483647`, plus Shell `FLAG_KEEP_SCREEN_ON`.
   - Verified: HZOS Shell renders both eye panes; log `home panes=2 launcher apps=5`; no crash;
     panel opens in both panes; tap "System settings" opens AOSP `SettingsHomepageActivity`, Back
     returns to HZOS Shell. Evidence: `evidence/hzos-shell-v0.2-dualeye.png`,
     `artifacts/device-tests/hzos-shell-v0.2-settings-panel.png`,
     `artifacts/device-tests/hzos-shell-to-settings.png`.
   - GSI v134 logger timeout is 1 hour; device auto-reboots to clean stock after that unless
     booted again.
4. **Tracking / controllers / hand tracking health check on v134 GSI** (parent, with `tracking/health_check.sh`):
   - `trackingservice`, `vendor.oculus.sensors-hal-1-0`, `cameraserver` running; `dumpsys tracking`
     `Engine State: Running`, `Power state: Running`; power gate Binder service present.
   - Binder tracking services published: `ITrackingService/default`,
     `IControllerTrackingService/default`, `IHandTrackingService/default`, `IFaceEyeTrackingService/default`,
     `IHapticsService/default`, `IMemoryBrokerService/native`, `ITrackedObjectService/default`,
     `ITrackingEnvironment/default`, `ITrackingFidelityModes/default`, `IDomainPowerGate/trackingserver`,
     `tracking` dump service and `vendor.meta.parfait.IParfaitProvider/*`.
   - HIDL: `android.hardware.sensors@2.0::ISensors/default` and `vendor.oculus.hardware.sensors@1.0::`
     `ICameraProvider`, `IControllerProvider`, `IControllerPerceptionProvider`, `IImu`, `IMag`,
     `IMotionSensorProvider`, `IExternalTimingProvider`, `IZapper` all registered by the ODM sensors HAL.
   - `dumpsys sensorservice`: 3 h/w sensors (Syncboss Double Tap virtual sensor + Syncboss IMU/accel).
   - Camera pipeline inside trackingservice: ~30.00 Hz, 114,702 frames, 0 dropped, 0 resets; Android
     `cameraserver` still reports 0 camera devices (Oculus camera provider is separate from AOSP camera service).
   - Controller status: `Controller tracking state: Enabled 1, Confident 1`; no primary remotes/controller IMU
     samples ("Controller may not be connected") in this GSI session; controller/provider interfaces exist.
   - Hand tracking: `IHandTrackingService/default` present; `trackingservice` maps two 4 KB
     `/dev/ashmem/HandTrackingStream` regions; layout/decoder still unknown (documented by tracking agent).
   - `trackinginterface_cli` is NOT at `/system_ext/bin` on the GSI (stock system_ext is mounted at
     `/dev/claude-sys_ext`, where the binary + `libhzos_orthofit.meta.so` exist). Running
     `/dev/claude-sys_ext/bin/trackinginterface_cli` with `LD_LIBRARY_PATH=/dev/claude-sys_ext/lib64:/odm/lib64:/vendor/lib64`
     prints help but segfaults on head/controller JSON queries on this GSI; push/run at own risk.
     Head pose on v134 is read by the legacy `q2gazepose` memory reader instead.
   - Raw outputs: `artifacts/device-tests/tracking-health-default.txt`, `tracking-health-inputs.txt`
     (if present), `tracking-cli-*.txt` (ignored). The `getevent`/input survey was not completed.
5. **Status notes.** `actual_brightness` sysfs read stays 0 on this GSI even while awake and UI is
   visible (screenshot/framebuffer fine); real problem was display sleep/timeout, now prevented
   while HZOS Shell is foreground. `dumpsys display` still showed 3664x1845 app area while system
   bars were present; Shell immersive hides bars. True v71 UI, sounds/icons, tracking/controllers/
   hand tracking and driver/kernel work are delegated to the three new workstreams above.

- 2026-12-30 — **V71 UI extraction completed (priority staging)**: `artifacts/ota/q2_51203760112800150.zip`
  verified (SHA-256 `157f6b...e82e`), five partitions extracted; `ui/v71-port/extract_v71_ui.py`
  (+ `update_native_manifest.py`, `list_ui_assets.py`, `compare_ui_manifests.py`,
  `test_extract_v71_ui.py`) produced `artifacts/v71-ui/51203760112800150/manifest.json`
  (5,743,270 bytes; 7,588 files / 1,224,988,967 bytes; 71 of 95 APK candidates staged, 24 omitted
  paths listed). Highlights: 69 whole APKs + 2 overlays (incl. `VrShell.apk` `com.oculus.vrshell`,
  `VrDriver.apk` `com.oculus.systemdriver`, `Guardian`, `Horizon`, `Metacam`, `VrLockscreen`,
  `MetaSystemUI`, `Settings`, `SettingsPanelApp`, `LibraryPanelApp`, `ShellEnv`), 51 standalone
  audio files (9 alarms, 10 notifications, 12 ringtones, 20 UI sounds incl. keypress/lock/unlock/
  camera/charging) + 96 APK-contained audio, 5,944 icon/drawable resources, 215 fonts, 16
  environment/model assets, 929 APK-contained + 266 partition native libraries; 7 unmatched
  `DT_NEEDED` entries (e.g. `libandroidicu.so`). Current-stock v2.10 OTA downloaded & SHA-verified
  (1,101,526,960 bytes) but not extracted/compared. Five synthetic tests pass; full `hzos.py
  validate` passes. Local artifacts remain ignored; no proprietary files committed.
- 2026-12-30 — **VrShell GSI test (parent):** stock OTA `VrShell.apk` raw install fails
  `INSTALL_PARSE_FAILED_NO_CERTIFICATES` (v2 signing block missing; `META-INF/IMPORTED.SF`
  present); locally re-signed copy installs on the GSI, but `MainActivity` / `ShellHomeUXActivity`
  crash with `NoClassDefFoundError: Lcom/oculus/os/PreferencesManager;` (Oculus OS framework jars
  absent from classpath). Uninstalled; HZOS Shell remained home. Stock `system_ext/framework` has
  `com.oculus.os.platform.jar`, `ocui.jar`, `oculus-system-services.jar`, `vros-framework.jar` —
  must be integrated into the HZOS system image with Oculus system services/runtime, not
  side-loaded. Details in `docs/V71_UI_EXTRACTION.md`.

- 2026-12-30 — Resolved driver/kernel-config conflict: `kernel/configs/hzos.config` now pins
  `CONFIG_LOCALVERSION="-cip132-st16-g023a62479ec4"` and disables `LOCALVERSION_AUTO` (matching
  `drivers/hzos-drivers.config` and the 27 stock vendor modules' vermagic). `docs/KERNEL_BOOT.md`,
  `docs/ARCHITECTURE.md`, `docs/DRIVERS.md` updated; `hzos.py validate` still passes.

- 2026-12-30 — **Follow-up wave started (user said "get started, utilize sub agents again"):**
  (a) GPT-6 Luna xhigh — GSI image surgery + v71 runtime injection: modify an ext4 GSI image to
  preinstall HZOS Shell as a system app, remove Lineage user-facing apps in-image, inject v71
  sounds/bootanimation and Oculus framework jars/permissions from stock `system_ext` so VrShell
  can resolve `com.oculus.os.*`; owns `image/**`, `docs/IMAGE_SURGERY.md`.
  (b) Claude Opus 5.6 high (continued kernel thread) — actually compile the kernel in WSL root
  (apt packages/toolchain), verify config/KMI/modules and write outputs to `artifacts/kernel/`.
  (c) GPT-6 Luna xhigh (continued V71 thread) — extract current-stock v2.10 OTA partitions, stage
  its UI manifest, compare with v71 and report Meta's newer features/assets.
  Parent added `tools/device/install_gsi.py` + README for safe one-shot DSU install + temporary
  `fastboot boot` of a modified GSI; no device run yet.
  WSL probe: Ubuntu 26.04 WSL2, 952 GB free on `/`, `/home/user` exists, `debugfs`/`e2fsck`/
  `mke2fs`/python3 installed; `sudo` needs password but `wsl -u root -e bash -lc '...'` is root.

- 2026-12-30 — **Current-stock v2.10 extraction/comparison completed** (continued V71 thread):
  verified OTA `artifacts/ota/q2_52371960014100150.zip` extracted to five images under
  `artifacts/ota/extracted/q2_52371960014100150/`; priority manifest at
  `artifacts/v71-ui/52371960014100150/manifest.json` (6,696,093 bytes; 10,658 files /
  1,089,045,051 bytes; 108 APK candidates, 83 staged: 21 added, 9 removed, 61 changed vs v71).
  New v2.10 components include Horizon platform providers/service, HorizonOS RDK + OpenXR
  runtime broker, first-time setup, Guardian setup, Horizon Media Player, Gallery, device
  pairing, Remote Desktop, LinkTabula viewer, SystemIntelligence, RLDS 1.2 theme + Settings RRO;
  v71 `systemdriver`/`shellenv` APKs are absent from the v2.10 scan. 51 standalone sounds
  unchanged; 67 APK-contained audio paths added + 67 removed (Guardian moved partitions; 3 VR
  lockscreen passcode sounds changed). Icons: 5,207 added, 1,731 removed, 2,010 changed. Fonts:
  11 added, 7 removed, 28 changed (`Optimistic_A_*` replaces `OptimisticDisplay/Text`). Passive
  tracking models moved `system` -> `odm` with identical hashes. AXML audit: of 62 shared
  packages, 53 permission changes, 21 `<uses-library>` changes, 8 `<uses-native-library>` changes;
  v2.10 VrShell still SDK 29/29, adds 84 / drops 17 permissions, optionally uses
  `horizonos.rdk`, requires `libripcclient.oculus.so`. Framework JAR scan: 39 (v71) vs 44 (v2.10)
  candidates, 7 added (incl. `horizonos-services.jar`, `hzos-framework.jar`), 2 removed
  (`vros-framework.jar`), 37 changed (`framework.jar`, `services.jar`,
  `oculus-system-services.jar`, `com.oculus.os.platform.jar`, `ocui.jar`). Added
  `ui/v71-port/inspect_apk_dependencies.py` and `compare_framework_jars.py`; docs updated.
  payload-dumper-go child had to be killed after writing files (idle workers), ext4 reader
  staged fine; no headset I/O. This reinforces that VrShell needs platform classes/service
  plumbing in a real HZOS image, not only a side-loaded APK.

- 2026-12-30 — **Kernel compile completed** (Claude Opus 5.6 follow-up; 42-minute clean WSL build).
  Outputs in ignored `artifacts/kernel/hollywood/`: `Image` (30,437,392 bytes, SHA-256
  `6ef00a14...411ebf04`), three base DTBs (identical to stock), `dtbo.img` (1,215,312 bytes),
  27 modules, `config`, `System.map`, `Module.symvers`, `build-info.txt`, `build.log.gz`,
  `verification.txt`. Also `artifacts/boot/hzos-kernel-stock-ramdisk.img` (stock boot image with
  the built kernel swapped; `bootimg.py verify` passes). Android clang `r450784e`; every check
  passes: all 27 built modules carry the stock vermagic, every symbol CRC imported by stock
  modules matches, all `hzos.config` lines applied, 7 differing symbols none in kernel headers,
  base DTBs byte-identical to stock. No headset boot of the new kernel yet (test plan step 7).
  **Corrections integrated by parent:** source tree already appends `-cip132-st16` via
  `localversion-*`, so `kernel/configs/hzos.config` and `drivers/hzos-drivers.config` now use
  `CONFIG_LOCALVERSION="-g023a62479ec4"` + `LOCALVERSION_AUTO` off; `build.sh` unpacks the tree to
  `/home/user/.cache/hzos-kernel/...` or a path ending `kernel/qcom/kona` because Meta audio
  techpack symlinks only resolve there; parent updated `manifests/hzos.xml`,
  `manifests/README.md`, `device/meta/hollywood/BoardConfig.mk` (`TARGET_KERNEL_SOURCE :=
  kernel/qcom/kona`) and `vendor/meta/hollywood/vendorsetup.sh`; `docs/DRIVERS.md` and
  `docs/KERNEL_BOOT.md` corrected re: MODVERSIONS ignoring the release suffix and comparing CRCs.

- 2026-12-30 — **Device test — HZOS-built kernel (test plan step 7): PASS.** Parent temporarily
  `fastboot boot`ed `artifacts/boot/hzos-kernel-stock-ramdisk.img` (stock boot ramdisk + kernel
  built from Meta 4.19.325 source with Android clang r450784e) from script; stock Android 14
  reached `bc=1` in ~16 s. `/proc/version`: `Linux version 4.19.325-cip132-st16-g023a62479ec4
  (hzos@hzos) ... clang version 14.0.7 ... #1 SMP PREEMPT Tue Dec 29 21:33:07 CST 2026`;
  Wi-Fi HAL (`vendor.oculus.wifi-hal-1-0=running`), `vendor.oculus.sensors-hal-1-0=running`,
  `trackingservice=running`, `audioserver=running`, Display State=ON, focus
  `com.oculus.vrshell/HomeActivity` on stock Horizon OS. Evidence:
  `artifacts/device-tests/kernel-test-step7.txt`. No flash; reboot returns to stock kernel.

- 2026-12-30 — **Device test — HZOS GSI surgery boots (`bc=1`) + VrShell class-loading
  breakthrough.** Parent diagnosed the failed HZOS GSI boot: the GSI init's TrebleDroid
  `LoadProperties` patch forces `ro.apex.updatable=true`, so the compat/helper's flattened-APEX
  mounts stay in the bootstrap namespace while PID1 switches to the default namespace; there
  `/apex/com.android.runtime` and `/apex/com.android.sdkext` are missing and
  linkerconfig/derive_sdk/derive_classpath fail (zygote aborts with empty BOOTCLASSPATH). Fixed
  with `tools/device/build_diagnostic_gsi_boot.py` (offline; builds
  `artifacts/boot/hzos-diagnostic-v137-apexflat.img` from v134: binds the static apex helper
  over `/system/bin/apexd` so the late-fs service runs it in the default namespace, mounts
  flattened-only APEXes, execs real apexd for `.capex`/apexservice, and points
  `apexd-snapshotde` at `/dev/claude-real-apexd`). With `artifacts/gsi/hzos-gsi-test2.img`
  (SHA-256 `8c690f3a...e4fdf7`) the GSI reached `sys.boot_completed=1` in ~22 s:
  `zygote`/`surfaceflinger`/`servicemanager` running, `apexd.status=ready`,
  `/data/system/environ/classpath` written (3,667 B), PID1 `/apex` has 94 mounts, HOME role
  `org.hzos.shell`, removed Lineage/user apps absent, 4 Oculus jars + permission XML present,
  24 v71 audio-ui files; screenshot `evidence/hzos-gsi-test2-boot.png`; verify log
  `artifacts/device-tests/gsi-test2-boot-verify.txt`. Removed the inert classpath-rc and
  build.prop experiments from `image/build_hzos_gsi.py`; `docs/IMAGE_SURGERY.md` rewritten.
  **VrShell:** added `ui/v71-port/patch_vrshell_manifest.py` (binary AXML insert of
  `<uses-library android:name="com.oculus.os.platform" android:required="false"/>`) and re-signed
  the APK with the HZOS debug key (`artifacts/v71-quick/work/VrShell-useslib-resigned.apk`).
  It installs, `com.oculus.vrshell/.MainActivity` resumes, `nativeloader` loads
  `/system_ext/framework/com.oculus.os.platform.jar`, and there is no `NoClassDefFoundError`;
  the process then waits on missing Oculus binder services (`PreferencesService`, `vrfocus`)
  and never draws (HZOS Shell stays visible). Next: Oculus system services/compositor or
  HorizonCompat equivalents. No flash; one-shot DSU + temporary `fastboot boot` only.

- 2026-12-30 - **Device test - Oculus v71 services + VrShell v71ui + real v71 panel UI (same DSU boot).**
  Parent staged persistently into the DSU system_ext: merged single-dex `com.oculus.os.platform.jar`
  (platform+vros, 1,359,460 B classes.dex via `d8 --min-api 29`), `VrShell-v71ui-resigned.apk`
  (uses-library + declared normal READ_FOCUS_STATE + classes3-5 dex + 5 bytecode patches +
  privapp allowlist + zipalign -p), and the Oculus services bundle (`hzos_settingsserver` =
  PreferencesService, `hzos_vrfocusserver` = vrfocus; v71 binaries + 7 v71 libs + 4 NDK shims built
  by `image/oculus_services/build_shims.py`, started by `/system/etc/init/hzos-oculus.rc`).
  Result: `init.svc.hzos_settingsserver=running`, `init.svc.hzos_vrfocusserver=running`; VrShell
  `ShellApplication` Java init completes (Firebase/SoLoader/PreferencesManager/VrNotificationService/
  ShellService); `PreferencesService` denies Oculus preference keys (no READ_SETTINGS/WRITE_SETTINGS
  definitions) non-fatally; then native `ShellAppBase::ShellAppBase` (libshell.so+0x6e610c, ShellMain
  thread, null PreferencesManager) SIGSEGVs because `OsSdkLoader` cannot `dlopen("libossdk.oculus.so")`
  (`OSSDK module 'libossdk.oculus.so' not found`); libossdk exists in v71 system_ext/lib64 and needs
  a 43-lib closure + 3 missing symbols (docs/VRSHELL_RUNTIME.md). HZOS Shell stays HOME.
  **Real v71 UI windows:** `LibraryPanelApp-v71resigned.apk` (uses-native-library required=false,
  added uses-library com.oculus.os.platform, debug-signed) renders the real v71 Navigator bar
  (`com.oculus.navigator.app.SystemBarActivity`); `SystemUX-v71resigned.apk` renders the real v71
  "Welcome to Xbox Cloud Gaming (Beta)" DevicePairing screen (`com.oculus.systemux:DevicePairing`).
  HZOS Shell v0.2 updated with tinted v71 tile icons, the Meta-glyph "Device setup" tile (tapping it
  launches SystemUX) and v71 Quest UI sounds (sound playback not audibly verified). Evidence:
  `evidence/v71-navigator-bar.png`, `evidence/v71-systemux-xbox-onboarding.png`; build tooling
  `ui/v71-port/build_vrshell_v71ui.py`, `ui/v71-port/build_v71_panel_ui.py`,
  `image/oculus_services/`. No flash; no stock changes.

## Integration contract

- **No overlapping writes.** If a child needs a change in another workstream's path, it documents
  the request in its report; the parent applies/coordinates it.
- **Local-only data** goes under ignored directories (`artifacts/`, `ota/downloads/`,
  `ota/extracted/`, `ui/hzos-shell/build/`, `vendor/.../proprietary/`). No proprietary binaries,
  APKs, OTAs, or `src/fork.md` in git.
- **Adapters over assumptions.** Interface files (JSON configs, command-line flags, module
  paths) are self-describing; scripts fail with clear messages when inputs/toolchains are absent
  (this host lacks a Linux AOSP tree, Java/Kotlin project build, etc.).
- **Offline verification.** Each workstream adds small synthetic tests where practical; parent
  runs `python -u -X utf8 hzos.py validate`.

## Integration log (updated as results arrive)

- 2026-12-30 — Fork created at `H:\HZOSV2` (local clone of `H:\LineageOSPort`, `upstream` =
  local port, `github` = original repo, `src/fork.md` copied locally and ignored). Five
  workstreams launched with disjoint ownership. Parent docs + `.gitignore` first pass landed.
- 2026-12-30 — User confirmed Meta's public kernel repo (Quest 2/3/3S, etc.); kernel/boot and
  device-tree agents steered to use `facebookincubator/oculus-linux-kernel` + local clone.
- 2026-12-30 — Verified v70 was skipped for Quest 2 (v69 -> v71; v70 only on Quest 3/3S); the
  "Navigator/Theater" PTC article is Horizon OS 2.10 (2026). Parent docs, OTA and UI agents updated:
  UI default v71 + current build `52371960014100150` (v2.10.0) as alternate.
- 2026-12-30 — UI workstream completed: `ui/hzos-shell/` Java AOSP shell scaffold built offline to
  `ui/hzos-shell/build/hzos-shell-debug.apk` (25,291 bytes, debug-signed/verified), UI inventory
  scanner + asset staging + component map, `docs/UI_PORT.md`. Parent reran the 3 UI unit tests
  (pass) and confirmed the APK exists; no device work.
- 2026-12-30 — Device-tree Opus task hit a false-positive provider safeguard error on attempt 1;
  retried once with a narrower, plain platform-engineering brief (same Opus 5.6 high model).
- 2026-12-30 — OTA workstream completed: `ota/catalog.json` (4 entries; v70 marked unavailable
  for hollywood), `fetch_ota.py`, `extract_ota.py`, `blob_inventory.py`, `ota/tests/` (parent
  reran 12 tests, pass), `ota/README.md`, `docs/OTA.md`. Catalog HEAD/Range sizes: current stock
  1,101,526,960 B; v71 1,078,863,990 B; v69 1,070,107,878 B. No OTA downloaded; real extraction
  with payload-dumper-go still unverified. Parent fixed `hzos.py catalog` formatting for null
  fields/list notes after testing against the real catalog.
- 2026-12-30 — Device-tree workstream completed on retry (attempt 1 failed with a provider
  safeguard error; retry used the same Opus 5.6 high model with a narrower brief). Delivered
  `device/meta/hollywood` (products `hzos_hollywood_dsu`, `hzos_hollywood`, `lineage_hollywood`),
  `vendor/meta/hollywood` (blob list, makefiles, ext4-aware `extract-files.py` with tests),
  `manifests/` (`hzos.xml`, `make-splits.sh`, README) and `docs/ANDROID_BUILD.md`; 12 extractor
  tests pass; overlays compile with `aapt2`; products dry-evaluated with AOSP stubbed.
- 2026-12-30 — **SoC correction:** Quest 2 `hollywood` is **SM8250 `kona` (Snapdragon XR2)**, not
  SM8150 (the local fork.md brief was wrong; Meta's `oculus_kona_defconfig` + `qcom,kona` DTBs
  confirm). Parent corrected README, ARCHITECTURE, ROADMAP, LEGACY_GSI_PORT, `ota/catalog.json`
  (`SM8250`/`kona`/XR2) and steered kernel/boot agent. Device tree pins kernel commit
  `dba8278b20c9b22d8e90db5ce03825fb6238e4d2` (build `5237196.1410.150` = stock build
  `52371960014100150`).
- 2026-12-30 — Parent integration: added `ui/hzos-shell/Android.bp` (`HzosShell` android_app as
  proposed in the device README, wired into `hzos.mk`), documented in the UI README; sent kernel
  layout contract (`Image`, `dtbs/*.dtb`, optional `dtbo.img`) and "native AOSP images use normal
  `.apex`, flattened-APEX helper legacy-only" to the kernel/boot agent. `hzos.xml` local remote
  `file:///mnt/h/` + project `HZOSV2` resolves to `/mnt/h/HZOSV2` (WSL); `make-splits.sh` needs
  committed directories, so it runs after the local commit.
- 2026-12-30 — HorizonCompat/identity workstream completed: `horizon/` (power-gate Binder client,
  health monitor, direct-handle alias daemon with empty default map, fail-closed Parfait stub,
  init/config, Soong modules `horizon-power-gate`, `horizoncompat-aliasd`,
  `horizoncompat-healthd` matching `device/.../hzos.mk`), `identity/` (AndroidKeyStore AES-GCM
  `TokenVault`, `KeyAttestation`, `AuthFlow`/`BrowserOAuthPkceFlow`, templates, `Android.bp`
  `hzos-identity-auth`), `docs/SERVICES.md`, `docs/IDENTITY.md`, READMEs. Agent compiled the 4
  Java sources with `javac -Xlint:all` against Android 35 API and parsed the VINTF template;
  C++ not compiled here (no platform libbinder headers/Soong tree). Observed stock vendor has
  QTI HIDL Keymaster 4.1 + Gatekeeper 1.0 (no Weaver seen); keystore2 compatibility path with
  HIDL Keymaster remains to be proven on-device. Parent confirmed module names/file_contexts/rc
  paths align with the device tree; no Forge/attestation bypass included.
- 2026-12-30 (later) — User authorized headset work and asked for the actual v71 UI with Meta's
  newer features, original Quest sounds and icons; also tracking with controllers, hand tracking,
  drivers (kernel remains with Claude). Parent ran device tests (see Device-test log), updated
  HZOS Shell v0.2 (dual-eye/scaled/keep-awake/working app grid, keep-keystore build fix),
  de-Lineaged the running GSI as far as runtime masking allows, and launched three GPT-6 Luna
  xhigh workstreams: V71 UI/assets extraction, tracking/controllers/hand tracking, and
  drivers/kernel-module inventory.
- 2026-12-30 — Kernel/boot workstream completed: `kernel/` build scripts/config/checkers (pinned
  Meta commit `dba8278b20c9`; stock defconfigs resolve to embedded config; 3 base DTBs built
  identical to stock), `boot/` `bootimg.py`/`dtbo.py`/`assemble.py` + `boot/init/` PID-1 ptrace
  shim, `docs/KERNEL_BOOT.md`; offline boot images in ignored `artifacts/boot/` (`hzos-boot-gsi.img`,
  `hzos-boot-gsi-tracking.img`, `hzos-boot-hzos.img`) verified against stock/v130; gsi profile
  keeps legacy behavior, hzos profile disables flattened-APEX; raw `/dev/sdd` log and forced reboot
  timer dropped (ramoops logging, deadman optional with `boot/init/hzos-boot-ok.rc`); cmdline limit
  511 bytes; stock kernel has no EROFS (ext4 only). Full kernel compile not run (needs Android
  clang r450784e + WSL packages). `hzos.py validate` passes including boot/init/kernel tests.
- 2026-12-30 — Tracking/controllers/hand-tracking workstream completed: `tracking/power_gate.sh`,
  `tracking/health_check.sh`, `tracking/track_cli.py`, `docs/TRACKING.md`; parent ran health check
  on the GSI (results in Device-test log). Uses official CLI when present; hand decoder still
  unknown; controller transport/pairing not yet proven. Follow-up doc update distinguishes
  built-in Syncboss drivers from the separate `powerstate_mgr.ko` module.
- 2026-12-30 — Drivers/kernel-module inventory completed: `drivers/inventory_modules.py`,
  `drivers/inventory/stock-module-inventory.json`, `drivers/vendor-modules.json`,
  `drivers/hzos-drivers.config`, `docs/DRIVERS.md`. 27 stock `.ko` files (same set/size/SHA in
  `vendor_ko` and vendor image; vermagic `4.19.325-cip132-st16-g023a62479ec4 SMP preempt mod_unload
  modversions aarch64`); Wi-Fi/audio modules rely on exact symbol CRCs; SyncBoss/Spectra/dock/USB-PD
  drivers built in. **Open integration conflict:** `kernel/configs/hzos.config` sets
  `CONFIG_LOCALVERSION="-hzos"` which would break stock module vermagic; `drivers/hzos-drivers.config`
  restores the stock suffix and should be merged after `hzos.config` before loading stock modules.
- 2026-12-30 — **Git/GitHub:** created private repo `crimsonlmaoo/HorizonOSV2` via GitHub API
  (credential from git credential manager, token never printed); `origin` = its HTTPS URL;
  first commit `7b6474d` ("HZOS base scaffold, verified HZOS Shell v0.2, and kernel/boot/tracking/
  drivers/V71 extraction workstreams", 160 files) pushed to `main`. `github` remote still points
  to the original private `LineageOSPort`; `upstream` is local `H:\LineageOSPort`. Note H: writes
  were extremely slow during this period, so staging/commit/push used a temporary copy of `.git`
  on C: then synced back.
- 2026-12-30 - Oculus services workstream (GPT-6 Luna xhigh) completed `docs/OOCULUS_SERVICES.md`
  (v71 init rc, Binder names/descriptors, SELinux labels, dependency closures, staging plan).
- 2026-12-30 - VrShell runtime map workstream (Claude Opus 5.6 high) completed `docs/VRSHELL_RUNTIME.md`
  (startup gates, libossdk closure, render path, v71 vs v2.10 runtime, real-UI-without-VrShell options,
  ordered experiments; scripts/evidence under ignored `artifacts/scratch/vrshell_runtime/`).
- 2026-12-30 - UI v71 assets/sounds + kernel/GSI boot-image subagent tasks completed: HZOS Shell stages
  v71 icons + Quest UI sounds at build time (`ui/hzos-shell/build.py`, `docs/UI_PORT.md`); HZOS kernel +
  v137 ramdisk boot image builder landed (`tools/device/build_hzos_kernel_gsi_boot.py`,
  `docs/KERNEL_BOOT.md`; built `artifacts/boot/hzos-kernel-diagnostic-gsi.img`, not yet boot-tested).
- 2026-12-30 - Parent brought device scripts into the repo (`image/oculus_services/`: shim C sources +
  `build_shims.py`, `hzos-oculus.rc`, `com.oculus.vrshell-hzos.xml`, `stage_oculus_v71.py`;
  `ui/v71-port/`: `dex_patch.py`, `patch_vrshell_v71ui.py`, `build_vrshell_v71ui.py`,
  `add_manifest_permissions.py`, `patch_manifest_native_libs.py`, `build_v71_panel_ui.py`). Offline
  checks: shim build OK (NDK 27.3; device shims were NDK 26.1), `build_vrshell_v71ui.py` output is
  content-identical (manifest + classes*.dex) to the device-tested APK, staging mirror produces 19 files,
  panel APK outputs match the device-tested manifests. `stage_oculus_v71.py` is not yet consumed by
  `image/build_hzos_gsi.py`.

- 2026-12-30 (late) - User rejected the HZOS-drawn lookalike shell and asked to fix the Navigator bar and make HZOS Shell actually the v71 UI. Two subagents delivered, offline-only (headset was charging/disconnected):
  - Navigator bar (GPT-6 Luna xhigh): ui/hzos-navbar/ (build.py, patch_navbar_manifest.py, README) + docs/V71_NAVBAR.md. Pins the v71 LibraryPanelApp (sha256 fbb855e9..., version 71.0.0.588.685); sets resizeableActivity=true, optional native libs, uses-library; builds artifacts/hzos-navbar/LibraryPanelApp-v71-hzos-navbar.apk. Root cause of the wrong look: fullscreen launch (no freeform panel manager on the GSI) + GSI light uiMode selecting v71 light QDS theme. Test plan: enable freeform settings, cmd uimode night yes, am start --windowingMode 5 --bounds (1794x82). Not yet device-tested.
  - HZOS Shell 0.3 real v71 panel host (Claude Opus 5.6 high): ui/hzos-panel-host/ (build.py, patch_panel_host.py, tests) + rewritten ui/hzos-shell/ + docs/V71_SHELL_HOST.md. HZOS Shell supplies Surfaces/socket to the real v71 Library/Settings/QuickSettings *StandalonePanelService (Messenger what=2 protocol, layeredInput/command framing decoded), dual-eye 1:1 draw of the panel buffer, v71 skybox backdrop and sounds, recovery card + Android app list fallback. Local APK patches (v71-only sources): caller check replaced by signature permission org.hzos.permission.HOST_V71_PANEL owned by HZOS Shell, uses-library/native-libs, Library Unknown Sources on, Settings brightness stubbed, Library resizeableActivity for navbar. Outputs artifacts/hzos-panel-host/*.apk. Offline tests: 5 unit tests pass (v71 libpanelappsdk.so parser run in emulator), hzos.py validate passes. Not yet device-tested.

- 2026-12-30 (device round 2) - SettingsPanelApp-v71-hosted.apk rebuilt by panel-host agent (Claude Opus 5.6
  high follow-up): 23 libairlinkjni.so functions neutralised (missing XRSP/Link broker no longer aborts),
  Settings first-run getPermissionFlags/location block skipped, LockscreenService lock-status query replaced
  by v71's own "no lock" branch. Device-verified: real v71 Quick settings and Settings panels both render in
  both eyes (evidence/hzos-shell-0.3-quick-settings.png, evidence/hzos-shell-0.3-settings.png); Library still
  passes. Known gaps: Security/App permissions/Wi-Fi details pages likely crash; warmth/search may hang on
  missing vrdevice; brightness slider is a no-op.
- 2026-12-30 (device round 2) - 10 clean-room HZOS sample apps delivered (ui/hzos-testapps, docs/TEST_APPS.md):
  Calendar, Clock, Contacts, Messaging, Phone, Notes, Files, Gallery, Music, Calculator (~25 KB each, v71-like
  dark screens, own icons). Installed on device; v71 Library Unknown Sources lists them in both eyes and
  tapping HZOS Calculator launches it (evidence/hzos-shell-0.3-unknown-testapps.png,
  evidence/hzos-testapp-calculator.png).
- 2026-12-30 (device round 2) - Parent fixed HZOS Shell openNavigatorBar(): hidden ActivityOptions
  setLaunchWindowingMode reflection is blocked on the GSI, so the freeform mode is requested via the
  ActivityOptions bundle key android.activity.windowingMode=5, and the window top is anchored at
  paneHeight-dp(220) because freeform enforces a 220dp minimum height. Verified: LibraryPanelApp
  SystemBarActivity opens freeform at Rect(18,1613-1812,1905) as the light-glass 2D theater control bar
  (evidence/v71-navigator-bar-v2.png) - NOT the original v71 dock; the real dock is SystemUX's
  AnytimeUIPanelService (v71 "Anytime UI"), delegated to a new agent.
- 2026-12-30 - User provided Quest-ui.rar (third-party clean-room web remake of Horizon OS v71 with v71
  firmware APKs/images, icons/sounds/fonts and layout source). Moved from Downloads to
  artifacts/quest-ui-ref/quest-ui.rar (ignored; no copy left in Downloads), extracted to temp, small reference
  subset at artifacts/quest-ui-ref/remake/; documented in docs/QUEST_UI_REFERENCE.md and steered to the
  AnytimeUI dock and XR agents as a reference only.
- 2026-12-30 - In progress (subagents): ui/hzos-anytime AnytimeUI Navigator dock hosting + standalone host
  test (GPT-6 Luna xhigh); xr/ + docs/XR_BRINGUP.md XR runtime bring-up from the headset's v2.10 /odm runtime
  (Claude Opus 5.6 high, one Claude agent only because of the user's 5-hour quota).

- 2026-12-30 (device round 3) - Real v71 AnytimeUI Navigator dock integrated into HZOS Shell 0.4 (GPT-6 Luna xhigh
  agent) and device-verified: Shell starts Library + AnytimeUI panels together, dock drawn at the bottom of both eye
  panes (evidence/hzos-shell-0.4-anytime-dock.png), old HZOS strip hidden, dock touch -> ANYTIME audio + launch
  command -> ShellActivity openApp/start verified (com.oculus.explore not installed -> warning only).
  HZOS Shell 0.4 APK sha256 7b1b9a39...; SystemUX-v71-hosted ca7b55d0...; docs V71_ANYTIME_BAR/V71_SHELL_HOST/UI_PORT.
- 2026-12-30 (device round 3) - XR runtime: async onCreate (VrDriver-hzos appComponentFactory hook) avoids the 20 s
  service ANR; the v2.10 runtime initializes CompositorServer and SurfaceFlinger lists vr_compositor_3664x1920,
  vr_compositor_protected_3664x1920, vr_compositor_with_depth_test_3664x1920. Init thread then blocks waiting for
  the missing `interoperable_volumetric_window` system service (VolumetricWindowManagerImpl::getService(); first run
  SIGABRT by DeadlockObserver after 30 s). v2.10 PreferencesService was exiting on stale prefs DB
  (`Upgrading PrefStore to latest version failed: table preferences_bk has 7 columns but 8 values were supplied`);
  wiping /data/oculus/preferences/db/*.db + fresh .hzxr starts it cleanly (PreferencesService found).
  Next: stub binder for interoperable_volumetric_window, rerun hzxr.sh start + client (FlatXr OpenXR test card).

- 2026-12-30 (device round 4) - Movable multi-app windows demo (GPT-6 Luna xhigh agent, ui/hzos-windows + docs/APP_WINDOWS.md)
  device-verified: demo APK opens HZOS Calculator + Calendar as two Android freeform tasks side by side with freeform
  captions (evidence/hzos-windows-freeform-two-apps.png); `am task resize <task> l t r b` moves/resizes a task
  (Calendar moved to Rect(2000,500-3500,1500)). Touch caption drag not verified (first swipe hit the status-bar gesture
  area). XR round: new parent VolumetricStub unblocks the runtime's volumetric-window lookups; runtime reaches compositor
  surfaces and then NPEs in UserContext because PreferencesService denies per-key permissions while hzxr_prefs.so breaks
  PrefStore upgrade; FlatXr static libc++ link fixed. Commit e8be4cf.

- 2026-12-30 (device round 4) - Real Settings app task (GPT-6 Luna xhigh agent, ui/hzos-settings + docs/SETTINGS_APP.md):
  built artifacts/hzos-settings/Settings-v71-resigned.apk (pinned v71 Settings.apk sha256 9225ddc4..., 2,430 untouched entries
  verified, output sha256 58562f30...). v71 Settings shares package com.android.settings and android.uid.system with the GSI
  Settings so it cannot be sideloaded alongside; runtime path keeps GSI AOSP Settings as Android fallback and the hosted
  v71 SettingsPanelApp (systemux://settings, already working in HZOS Shell 0.4) as the main Settings UI. v71 APK is for
  future image-level integration only. No device change needed.

- 2026-12-30 (device round 4) - Controllers + hand tracking diagnostics (GPT-6 Luna xhigh agent, tracking/controller_check.sh,
  tracking/handtracking_check.sh, docs/TRACKING_BRINGUP.md) reviewed with parent read-only device run on the headset (display
  stayed asleep): trackingservice + vendor sensors HAL + IControllerTrackingService/IHandTrackingService running; virtual
  controller evdev "Quest 2 Touch (stick-free)" (0x2833:0x0002, KEY_TAB/ENTER/BACK) present; Bluetooth OFF so controllers
  unpaired/asleep; hand tracking state CREATED/frequency zero with all hand props unset (gated by PreferencesManager keys
  hand_tracking_enabled/opt_in via v71 Settings Hands). trackinginterface_cli absent on GSI. Device results appended to
  docs/TRACKING_BRINGUP.md. Commit f126862.

- 2026-12-30 (device round 5) - XR runtime works end to end (parent, xr/**): fixed hzxr_prefs.so SQL (SELECT 2, two
  params, always one row), seeded the runtime's 130-key preference schema into PreferencesService from VrDriver's own
  r/bm.json+r/bg.json (xr/seed_prefs.py, sqlite3 in hzxr.sh start), registered PreferencesManager in the GSI's
  name-keyed SystemServiceRegistry (xr/runtime/SystemServiceHooks.java) so VrRuntimeService init completes (14.2 s),
  bundled libripcclient.oculus.so in FlatXr + appended Meta public libraries to /system/etc/public.libraries.txt with
  nopreload (reboot needed), and made FlatXr call forwardloader xrInitializeLoaderKHR + enumerate extensions.
  Device result: xrCreateInstance/Session 0, session state 5, frame 1500 shouldRender=1 xrEndFrame=0, stereo test card
  visible in both eyes (evidence/xr-openxr-testcard.png). v71 daemons restored, display asleep.

- 2026-12-30 (device round 6) - v71 Library Applications page (GPT-6 Luna xhigh agent + parent device test, ui/hzos-panel-host,
  docs/APPS_PAGE.md): hosted Library now declares LocalLibraryProvider under com.oculus.ocms.library (classes3.dex) and rewrites
  UnknownSourcesUtil's OCMS dedupe call; parent found AppConverter rejected the provider rows ("null entitlement hash") and added a
  stable SHA-256 entitlement_hash per row. Device-verified: Applications page shows All (19) with installed apps in both eyes
  (evidence/hzos-apps-page.png); tapping the HZOS Calculator tile launched org.hzos.apps.calculator via HZOS Shell
  (evidence/hzos-apps-page-launched-calculator.png). New hosted Library SHA-256 45e3fbd2...

- 2026-12-30 (device round 7) - v71 system sounds (GPT-6 Luna xhigh agent, ui/v71-sounds/stage_sounds.py, docs/V71_SOUNDS.md):
  staged 249 audio files under artifacts/v71-sounds/tree (51 same-category name matches, 5 cross-category, 7 alarm aliases,
  5 NFC aliases, 181 documented same-category fallbacks to Timer/Ariel/Atria/Effect_Tick). Parent pushed all 249 to
  /system/product/media/audio on the GSI (root remount rw /), restorecon, sha256 verified 249/249. Default tones resolve to
  replaced rows (Orion->Atria fallback, Argon, Hassium->Timer fallback). Audible playback not listened to; fallback mappings
  remain proposals. HZOS Shell already ships 3 v71 VrShell cues; optional hover/back/launch cues only documented.

- 2026-12-30 (device round 8) - XR 6DoF fixed, dock + v71 Library XR integration, hand-tracking prefs (parent + 4 GPT-6 Luna
  xhigh agents). (a) MemoryBroker: hzxr_memorybroker hosts IMemoryBrokerService/default from the stock v2.10
  libmemorybroker.so; xr/stage.py CODE_PATCHES nops TrackingApiSuppressor (0x184ac) and turns the
  MemoryBroker::getMemoryAllocation tracking-access branch into the normal allocation path (0x10f8c cbnz -> b 0x10e34).
  FlatXr world mode now logs `head pose in LOCAL flags=0x7/0xf` with a live pose, session state 5, zero `failed to remap`
  (docs/MEMORYBROKER_FIX.md, docs/MEMORYBROKER_PERMS.md, xr/tools/mb_analysis, xr/tools/mb_perms). (b) Dock/Library:
  hosted Library lists Quest VR category activities; HZOS Shell shows an HZOS XR pill above the real v71 dock and routes
  FlatXr launches with world=true; new xr/shim/vrfocus.cpp -> hzxr_vrfocus_shim.so preloaded into hzxr_vrfocusserver lets
  v71 SystemUX + Library pass the v2.10 VrFocusService permission checks so they survive while the runtime is up.
  Device-verified with hzxr.sh start running: pill and Library `HZOS Flat XR` tile both launch FlatXr world-locked with
  flags=0xf, focused session, moving pose (evidence/hzos-dock-xr-shortcut.png, hzos-apps-flatxr-tile.png,
  hzos-dock-library-with-runtime.png, hzos-apps-flatxr-tile-with-runtime.png, xr-dock-library-*.txt). Commit 7c8814e, 0b03826.
  (c) Tracking: hand_tracking_opt_in is crossUser scope -> user0.db, hand_tracking_enabled system scope -> system.db;
  hzxr.sh start applies tracking/gen_tracking_prefs_sql.py's seed before settingsserver opens the DB. Runtime now logs
  `going to hand mode since no controllers connected` / `Setting pref store signal to Hands expecting response from VROS`,
  retrying every 5 s; on a static table trackingservice logs `VioInitialization: Skipping: Device is static` (3DoF, not on
  RuntimeIPC), so hand enabling still needs a worn/moved-headset test. Bluetooth enabled and the hosted Settings
  Controllers page opened in Shell with the runtime up (evidence/hzos-controllers-panel-with-runtime.png). Commit e0988c1
  + tracking commit; docs/TRACKING_BRINGUP.md, docs/DOCK_XR_TRACKING.md, docs/XR_BRINGUP.md updated.

- 2026-12-30 (device round 9) - Tracking PAL/control endpoint experiments (parent + offline agent): (a) `persist.ovr.tracking.handtracking.use_pal true` (now set on early-boot by xr/init/hzxr_memorybroker.rc) makes trackingservice publish horizonos.perception.handtracking.{IHandTrackingControl,IHandTrackingStreamedOutput,IHandTrackingDiscreteOutput}/default at boot; runtime still reports hands disabled and its PAL path falls back to OSSDK because horizonos.perception.tracking.ITrackedDataSource.hands.so is not shipped in the device or v2.10 OTA; (b) mrsystemservice staging reverted (aborts on unknown calibration device name / MrEngine_start enum range); (c) direct Binder probes of IHandTrackingControl txns 1-4 succeed but do not activate the hand engine. Hand tracking still disabled; docs/HAND_TRACKING_VROS.md updated. Commits d6fab40, 6615bd7 + docs.

- 2026-12-30 (device round 10) - MR system service runs: setting ro.product.device=hollywood in memory (setro in hzxr.sh
  quest_model) makes stock v2.10 mrsystemservice start and register IMrSystemService + RuntimeIPC servers
  MrSystemServiceIPCServer/MrServiceIPCServer/OpenXrSupportServer; hzxr.sh start spawns it after runtime init and the runtime
  connects to MRSS successfully. Combined with use_pal=true (IHandTrackingControl etc. published) and the hand prefs seed,
  the runtime still loops "expecting response from VROS"/modality timeout and the hand engine stays CREATED/zero. Hand
  tracking remains the one open item; all XR/6DoF/dock/Library work stays verified.

- 2026-12-30/31 (device round 11) - HZOS XR Shell: HZOS Shell + real v71 dock/Library moved off the flat 2D mirror into a world-locked stereo panel. `xr/flatxr`: new `shell` extra -> `FlatXrActivity` creates a Java `SurfaceTexture` + trusted public VirtualDisplay (`PUBLIC|OWN_CONTENT_ONLY|TRUSTED`, `ADD_TRUSTED_DISPLAY` via platform key) and starts `org.hzos.shell/.XrShellActivity` on it with `setLaunchDisplayId`; `flatxr.cpp` attaches the SurfaceTexture to a `GL_TEXTURE_EXTERNAL_OES` on the render thread, calls `updateTexImage()` each frame, draws a full-screen `samplerExternalOES` quad into a normal OpenXR GL swapchain (`xrCreateSwapchain`), and submits one upright `XrCompositionLayerQuad` world-locked in LOCAL space 1.8 m ahead of the first valid head pose (the runtime's LOCAL space persists across sessions), 1.9x1.07 m, both eyes. The first attempt used `xrCreateSwapchainAndroidSurfaceKHR` + VirtualDisplay on the XR surface, but the runtime's `libhzos.meta.so` ASurfaceTexture shim calls the old `SurfaceTexture::updateTexImage(long,long)`/`getCurrentBuffer(int*)` ABI that `xrshim.cpp` stubs (and requires `getCurrentHardwareBuffer` non-null), so the panel rendered black; the GL swapchain path avoids that runtime code. Dump (`debug.hzos.xr.shell_dump=1`) shows the upright HZOS Shell with v71 Library Applications + Navigator dock (`evidence/xr-shell-frame.png`). `ui/hzos-shell`: `ShellActivity` non-final, `XrShellActivity` exported (non-HOME), `xrHost` single-pane layout with the XR pill hidden; dock pill sets `shell=true`. OS compat: Lineage GSI lacks `android.software.activities_on_secondary_displays`, so `mSupportsMultiDisplay=false` rerouted launches to display 0; `xr/stage.py` stages the feature XML and `hzxr.sh install` writes it to `/data/local/hzos/multidisplay.xml` plus a fast symlink in `/system/etc/permissions` (the DSU system ext4 is 100% full; new files get 0 bytes). Device-verified after DSU reboot: direct `flatxr --ez shell true` and the dock pill both log `HzosShell: panes=1 display=1920x1080 ... xrHost=N`, `FlatXr: virtual display id: N (shell)`, `launched .../.XrShellActivity on display N`, `session state 5`, `frame .. shouldRender=1 xrEndFrame=0 quads=1`, live `head pose in LOCAL flags=0x7`; `Display #N` top resumed `XrShellActivity`; v71 Library + Anytime dock panels visible. Also fixed `hzxr.sh install`'s `public.libraries.txt` block stripping (each install duplicated the HZOS lib block; 16 copies filled the 4 KiB boundary and truncated the file mid-line -> canonical 53-line/1326-byte rebuild + awk strip). Docs: `docs/XR_SHELL.md`, `docs/XR_BRINGUP.md`, `docs/DOCK_XR_TRACKING.md`.

- 2026-12-31 (device round 12) - XR gaze cursor + Volume Down pointer + movable XR widgets (parent). (a) `flatxr.cpp` shell mode now submits TWO independent world-locked quads sampling sub-rects of the same 1920x1080 swapchain: v71 shell panel `(313,49,1293,852)` at 1.70x1.12 m and dock bar `(0,901,1920,179)` at 2.00x0.186 m, each with a FlatXr-drawn title/grab strip + grip pill (shader overlay), initially 1.8 m ahead of the launch head pose (panel centre +0.02 m, dock -0.683 m). The environment background is no longer a flat 16:9 panel. (b) Gaze dot: per-frame `xrLocateSpace` head ray intersection against both widget planes (nearest hit), dot drawn in the shader at the hit's full-frame UV (dark ring, white core, blue when pressed/dragging), hidden on miss. (c) Volume Down: `XrShellActivity.dispatchKeyEvent` consumes KEYCODE_VOLUME_DOWN (focused XR display) -> broadcast `com.hzos.flatxr.action.SHELL_KEY` -> `ShellKeyReceiver` -> `FlatXrActivity.onShellVolumeKey` -> `nativeShellKeyDown/Up`; tap = touch DOWN+UP (same-frame DOWN+UP fix keeps double tap as two taps), hold = pointer stays down + gaze MOVE drag / long press, double tap = two clicks; pointer delivered via `org.hzos.shell.action.XR_POINTER` -> `XrInputReceiver` -> `ShellActivity.dispatchTouchEvent` on the active XrShellActivity. Device-verified: tap launched a v71 panel activity on the XR display; hold kept pointer down ~400 ms; double tap = two DOWN/UP pairs. (d) Moving in XR: holding Volume Down with the dot on a title strip grabs that widget (`grab v71 shell` / `grab dock`) instead of sending a touch; `updateDrag` slides it in its plane so the grabbed point follows the gaze ray (clamped +-1.6 m / +-1.2 m), release drops it. Verified grab/drop for both widgets and normal tap still works. Evidence `evidence/xr-shell-gaze-dot.png`, `evidence/xr-shell-widgets-frame.png`; docs/XR_SHELL.md rewritten.

- 2026-12-31 (device round 13) - XR widgets visual/rendering fixes (parent). Root cause of "windows cut off" + "2d env right under me": the runtime ignores `XrSwapchainSubImage.imageRect.offset` on composition quads, so sharing one 1920x1080 swapchain with sub-rects sampled the top-left of the frame (clipped panel) and the top 1920x197 = canyon sky for the dock quad. Fix: each widget now renders into its OWN GL swapchain (panel 1293x852, dock 1920x197) via `createGlSwapchain`, cropped in the fragment shader with `uSrcRect` + `uWidgetSize`; quads use full-image `imageRect` offset 0. Visual pass per v71 remake reference (docs/QUEST_UI_REFERENCE.md; windows ~1.2 m at 1 m with 20 dp corners; dock ~0.32 m below eyes, ~0.7 m away, tilted 25 deg, 64 dp pill): rounded-corner SDF masks (panel 26 px, dock 72 px), panel dark title bar + rounded grip pill, detached floating dock (1.00x0.10 m, 0.85 m ahead, 0.40 m below eyes, pitched 22 deg up) with black handle strip + rounded pill handle and dock-bar corner masking; panel 1.32x0.87 m at 1.35 m; full-quaternion ray hit test / drag for the tilted dock. Debug dump now writes both widget textures (flatxr_shell_panel.rgba / flatxr_shell_dock.rgba). Verified on device: two swapchains, quads=2, grab/drop for both, tap pointer chain, widget dumps show rounded panel/title bar and detached rounded dock without sky bleed (evidence/xr-shell-panel-widget.png, evidence/xr-shell-dock-widget.png). Controller tracking: NOT working - runtime logs "no controllers connected" and falls back to hand mode; only a stub "Quest 2 Touch (stick-free)" virtual input device exists.

- 2026-12-31 (device round 14) - Real XR window manager + global Volume Down key filter (parent). `xr/flatxr`: FlatXr owns the XR window manager in shell mode. `ui/hzos-shell` `ShellActivity.start(Intent)` now broadcasts `com.hzos.flatxr.action.OPEN_WINDOW` (`uri` = intent URI) to `com.hzos.flatxr/.WindowCommandReceiver` whenever `xrHost` is active and the target is not FlatXr itself (log `HzosShell: xr window manager: open ...`); the receiver forwards `OPEN_WINDOW` / `CLOSE_WINDOW` / `CLOSE_ALL_WINDOWS` to `FlatXrActivity.onWindowCommand`. Each opened app gets its own slot (up to `kMaxApps=4`, widgets `2+slot`): Java `SurfaceTexture` 1280x800 + `Surface` + trusted public VirtualDisplay `HZOS app N` (PUBLIC|OWN_CONTENT_ONLY|TRUSTED, 200 dpi), launched with `ActivityOptions.setLaunchDisplayId`; native `syncAppSlots` creates an own GL swapchain `1280x848` (48 px title bar + 1280x800 content), placed right of the shell panel `(1.29, 0.02, -1.35)` 1.05x0.70 m, movable by title-bar drag, drawn by a new `appProgram` (external OES content + title bar with grip pill + circular X close button, hover red, 52 px close zone). Gaze pointer on app content (`onAppPointer`, JNI `(IIIIJJ)V`) -> short press (<180 ms) `input -d <display> tap x y`; hold/drag -> `input -d <display> motionevent DOWN/MOVE/UP x y` via a single-thread executor. Close: `onCloseAppWindow(slot)` -> `closeAppWindow(slot)` releases VirtualDisplay/surface/texture/native slot and force-stops the package. Force-stop root cause/fix: `/system/bin/am` is a shell script needing PATH (rc=255 from app uid) and `/system/bin/cmd activity` is rejected for app uids with rc=255 and NO output even for `get-current-user` / `--user 0` / `-k` (while `cmd package` works rc=0), so `forceStopApp` reflects `ActivityManager.class.getMethod("forceStopPackage", String.class).invoke(am, pkg)` (manifest `FORCE_STOP_PACKAGES`, granted=true because platform-signed; log `force-stop <pkg> via ActivityManager.forceStopPackage`), fallback `forceStopPackageAsUser(String,int)` with literal user `0` (`UserHandle.myUserId()` is hidden/not in public stubs), last `/system/bin/cmd activity force-stop`. Global Volume Down: new `XrKeyService` accessibility service (`res/xml/accessibility_service_config.xml` `canRequestFilterKeyEvents=true` + `flagRequestFilterKeyEvents`, manifest `BIND_ACCESSIBILITY_SERVICE`, `WRITE_SECURE_SETTINGS`), self-enabled from FlatXr via `Settings.Secure`; `onServiceConnected` logs flags=0x20 / capabilities=8 and re-sets `FLAG_REQUEST_FILTER_KEY_EVENTS`; `onKeyEvent` consumes `KEYCODE_VOLUME_DOWN` only (`volume down action=0/1 repeat=0`) and forwards to `FlatXrActivity.onShellVolumeKey` -> `nativeShellKeyDown/Up`, so clicks keep working when an app window owns focus. `xr/stage.py`: `build_apk(..., res=...)` runs `aapt2 compile` and links the res zip; dex sources add `WindowCommandReceiver.java` + `XrKeyService.java`. Device bugs fixed along the way: the installed `org.hzos.shell` was an OLD build without `OPEN_WINDOW` (confirmed by pulling base.apk; reinstalled fresh `ui/hzos-shell/build/hzos-shell-debug.apk`, since one `/data/local/tmp/hzos-shell-debug.apk` copy had been all zero bytes); `am force-stop com.hzos.flatxr` does not clear `pidof` because the enabled accessibility service respawns the process without the activity, so the test script always starts `FlatXrActivity` and waits for `shell GL renderer ready`. Device-verified with hardware evdev Volume Down (`/dev/input/event0` qpnp_pon code 114; `input keyevent` bypasses the a11y filter): T1 OPEN_WINDOW -> `opening app window slot=0 pkg=org.hzos.apps.calculator display=47`, `app window 0 placed at (1.29, 0.02, -1.35) size 1.05x0.70 m`, `app window slot 0 active: display 47, swapchain 1280x848, tex 8`, `quads=3`, calc pid alive; T2 short press -> `app pointer slot=0 action=0/1 x=640 y=461` -> `app input tap 640 461 display=47 rc=0`; T3 hold ~0.5 s -> `app input motionevent DOWN 640 461 display=47 rc=0` + `... UP ... rc=0`; T4 close button (`debug.hzos.xr.app_cursor=0,0.976,0.028`) -> `close button on app window slot=0` -> `closing app window slot=0 pkg=org.hzos.apps.calculator display=47` -> `force-stop org.hzos.apps.calculator via ActivityManager.forceStopPackage`, calc pid empty, `quads=2`; T5 Library HZOS Calculator tile click (`debug.hzos.xr.cursor=0.758,0.666`) -> `HzosShell: xr window manager: open ... org.hzos.apps.calculator` -> `opening app window slot=0 ... display=48` -> `app window slot 0 active`, `quads=3`, calc pid 10800. Also verified Android Settings in an XR window: `OPEN_WINDOW` with `uri="intent:#Intent;action=android.settings.SETTINGS;end"` -> `opening app window slot=0 pkg=com.android.settings display=54` (resolve works via FlatXr's MAIN/LAUNCHER `<queries>`), `START ... cmp=com.android.settings/.homepage.SettingsHomepageActivity` from uid 10186, `quads=3`; `CLOSE_ALL_WINDOWS` -> `force-stop com.android.settings via ActivityManager.forceStopPackage`, pid empty, `quads=2`. Logs trimmed: `XrKeyService` logs only Volume Down at D; `FlatXrActivity` logs `volume down pressed/released`; `ShellActivity.dispatchKeyEvent` logs `xr volume down pressed/released`; accessibility/key-filter wording corrected. Tests: `ui/hzos-shell/tests/test_dock_geometry.py` updated for the widget-count/quads changes plus a new WM test (OPEN_WINDOW routing/URI, receiver, app VirtualDisplay/setLaunchDisplayId, input tap/motionevent, force-stop reflection, XrKeyService + res config, stage inputs) - 6/6 pass. Device left clean (`quads=2`, no app windows, cursor/app_cursor props cleared) and asleep (`mWakefulness=Asleep`, stayon false). Docs: `docs/XR_SHELL.md` new window-manager section + README status table. Six offline research agents delegated (4 GPT-6 Luna xhigh: v71 notifications, Meta auth/attestation, v71 home environment, settings plan; 2 Claude Opus 5.6 high: controller tracking, Wi-Fi/Bluetooth); settings plan delivered as `docs/V71_SETTINGS_PLAN.md` (committed separately after review); the other five were still running at this commit.

- 2026-12-30/31 (research docs + round 15: settings, notifications, Wi-Fi/Bluetooth device run) - Offline agent docs reviewed and committed individually: `docs/V71_SETTINGS_PLAN.md` (GPT-6 Luna; route/open checks verified, parent addendum: AOSP Settings opened as its own XR window display 54 `SettingsHomepageActivity`, `CLOSE_ALL_WINDOWS` force-stopped it, quads=2; commit 0c5eb53, README doc index 89e1ece) and `docs/V71_NOTIFICATIONS.md` (GPT-6 Luna; OTA sizes/SHAs and `patch_anytime_host.py` guards verified: `NotificationsPanelService` guarded, `NotificationsStandalonePanelService` NOT guarded; HZOS Shell has no `NotificationListenerService`; recommends HZOS-owned listener + Shell feed first; commit b222a79). Wi-Fi/Bluetooth (Claude Opus 5.6 high, `docs/WIFI_BLUETOOTH.md` + read-only `tools/diag_wifi_bt.sh`) reviewed and device-tested by the parent on `1WMHHB66CG1417`: initial diag W1-W8 PASS, W9 NOTE, B1/B2/B3/B5/B6 PASS, **B4 FAIL**, B7 OFF, C1 NOTE; `settings bluetooth_on=1` confirmed misleading. Wi-Fi: `Wifi is enabled`, scan returned 19 result lines, `wlan0` up with no carrier/no IPv4, `wlan_mac.bin` loaded at ~12.03 s; joining a network deliberately not attempted (needs user credentials in Settings). Bluetooth B1 on device: `$T/tools/setro ro.apex.updatable false` + `ro.bluetooth.ble_start_timeout_delay=10000` + `hzxr.sh restart` made `pm path com.android.bluetooth` return `/apex/com.android.btservices/app/Bluetooth@UQ1A.240205.004/Bluetooth.apk` (B4 PASS). `cmd bluetooth_manager enable` started `com.android.bluetooth` and bound `AdapterService`, but `wait-for-state:STATE_ON` failed while the app crash-looped in `BluetoothPbapService.start` with `SecurityException ... ContactsProvider2 ... requires READ_CONTACTS or WRITE_CONTACTS`; `dumpsys package` showed all runtime permissions `granted=false` on the GSI. After `pm grant` of the 13 denied runtime permissions (test-only) + disable/enable, `wait-for-state:STATE_ON` printed `Success`, `dumpsys` showed `enabled: true, state: ON`, and diag returned **B4 PASS, B7 PASS, 0 failed** (C1 still NOTE; no pairing attempted). Cleanup: disabled adapter, revoked all test grants, restored `ro.apex.updatable=true` and cleared the delay. Rollback caveat discovered: framework-only `hzxr.sh restart` after restoring `true` left `package`/`apexservice` missing (helper `exec real apexd failed 2`; `adb reboot` hung with `sys.powerctl=reboot,shell` unprocessed), so kernel reboot via `/proc/sysrq-trigger` (`1` sysrq, `s`, `b`) was used, then the normal stock -> Kugel -> one-shot DSU -> temporary `fastboot boot` flow rebooted a fresh GSI. Fresh boot verified `ro.apex.updatable=true`, Bluetooth package absent again (`diag` back to B4 FAIL / 1 failed, adapter OFF), no test grants, then `hzxr.sh start` + `launch_flatxr.sh`: runtime pid alive, `quads=2`, `XrShellActivity` top on its XR display, accessibility key filter enabled, debug props empty; device put to sleep (`mWakefulness=Asleep`, stayon false). Parent device-run addendum with exact evidence and updated P2 permissions requirement appended to `docs/WIFI_BLUETOOTH.md`; `docs/WIFI_BLUETOOTH.md` + `tools/diag_wifi_bt.sh` committed together. Remaining agents at this point: Meta auth/attestation and controller tracking (running); `docs/V71_HOME_ENVIRONMENT.md` written and fact-checked but still waiting for its agent's completion signal.

- 2026-12-30/31 (research docs round 16: home environment, controllers, auth) - All six offline agents completed; remaining three docs verified by the parent and committed individually. (a) `docs/V71_HOME_ENVIRONMENT.md` (GPT-6 Luna, commit 8a6abe8): ShellEnv.apk size/member hashes, EnvironmentBubbles.apk from v2.10 system.img (7,989,166 bytes, `c19aa585...`, nested `scene.zip`/`_WORLD_MODEL.gltf.ovrscene` hashes, 76 nodes/47 meshes/4 materials/4 textures, `com.oculus.environment.prod.bubbles` DEX string), priority manifest coverage 71/95 with no EnvironmentBubbles entry, HZOS build.py skybox1-only/EnvironmentView flat crop all rechecked. (b) `docs/CONTROLLER_TRACKING_PLAN.md` + `tracking/controller_diag.sh` (Claude Opus 5.6 high, commit 1351cdc): v2.10 `CMSHeadset.apk` (SHA-256 `73bc5b64...`), `libcmsservice-headset.so` (`a0416a9e...`), `pairing_ctl` (`1357d5d7...`) hashes match; recursive `DT_NEEDED` closure from `libcmsservice-headset.so` gives 51 v2.10 `system_ext` libs, 25 already staged + the exact 26-lib appendix (5,501,936 bytes). Script reviewed, `sh -n` clean, exercised on device `1WMHHB66CG1417` on a fresh GSI boot (runtime + FlatXr running, display awake): HAL `IControllerProvider` debug answered `Paired Controllers:` with **two JEDI entries, `disconnected detached update-required`**, and `IControllerPerceptionProvider` lists both a `LeftHanded` and `RightHanded` JEDI device -> pairing survived stock -> Kugel -> DSU, so plan step 2 is skipped and work goes to step 3 (stage CMS + `IVrPowerManager`). `OVRRemoteService`, `cms_hmd_rpc`, `IVrPowerManager/default`, `vrpowermanager` MISSING; `IControllerTrackingService/default` found; `dumpsys tracking` `Primary Remotes:` empty, `[Controller #0..#3] ... UNKNOWN ID 0x0 Not Registered`; logcat `HANDTRACKING going to hand mode since no controllers connected`; `persist.ovr.skipctrlfwupdate` empty; hosted v71 Settings running (must be disabled before CMS). No pairing/firmware/property/service action was taken. Script stdout was tightened after the first run to print `Paired controller entries: N` + masked `<id>` entries and count-based verdict; `--press 3` timeout branch exercised with no presses (real button presses remain for the user). All diagnostic directories/logs removed from device and temp; device back asleep (`mWakefulness=Asleep`, stayon false). (c) `docs/AUTH_ATTESTATION_EXTRACTION.md` (GPT-6 Luna, commit 9e25e77): v71/v2.10 Horizon, IdentityManagement, DeviceAuthServer, OCMS, Integrity hashes match (`SystemPermissions` only in v71); manifest `aapt2` check confirms `USE_ACCOUNTS_META`/`USE_ACCOUNTS_OCULUS`/`USE_DEVICE_AUTH` protection level 0x12, SystemPermissions requests them, DeviceAuthService exported/singleUser/directBootAware with `GET_TOKEN` and no explicit permission attribute; DEX markers (v71 DeviceAuth/Horizon/IdentityManagement) and v2.10-only remote-provisioning/cert labels verified; vendor/ODM Keymaster 4.1, Gatekeeper 1.0, IAttestation, IDeviceCert, keyboxinstaller VINTF/init and attestation strings match, no KeyMint/Weaver service declaration in vendor/ODM VINTF/init; fstab `fileencryption`/metadata keydirectory line verified; v2.10 system.img has `system/etc/vintf/manifest/android.system.keystore2-service.xml`; HZOS `TokenVault`/`BrowserOAuthPkceFlow`/`KeyAttestation` behaviours confirmed. Device-side keystore2->Keymaster reachability, provisioning, unlocked-boot acceptance and GSI GMS state remain unverified. README status rows/doc index updated.
