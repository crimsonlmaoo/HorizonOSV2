# HZOS — Horizon-compatible OS for Meta Quest 2 (`hollywood`, SM8250)

HZOS is a clean-room, AOSP/LineageOS-based operating system project for the **Meta Quest 2**
(`hollywood`, Snapdragon XR2 / **SM8250 `kona`**). This repository (`H:\HZOSV2`) is a fork of the
`LineageOSPort` boot-port repository and is being built up into HZOS in phases.

> **Phase status: base scaffold complete; device testing authorized by the user on 2026-12-30.**
> Testing so far uses only temporary `fastboot boot` images and one-shot DSU on the known-good
> LineageOS 21 GSI vehicle; no partition was flashed. HZOS Shell v0.2 is running as the de-Lineaged
> default HOME on that GSI while the real v71 UI, kernel/boot, tracking and driver workstreams are
> in progress. See [docs/WORKSTREAMS.md](docs/WORKSTREAMS.md).

The inherited upstream port already proves that a standard **LineageOS 21 (Android 14) GSI** can
reach `sys.boot_completed=1` on the Quest 2 through **one-shot DSU + a temporary `fastboot boot`
diagnostic image** (see the legacy details in [docs/LEGACY_GSI_PORT.md](docs/LEGACY_GSI_PORT.md)
and the local-only [src/fork.md](src/fork.md)). HZOS builds on that knowledge instead of starting
from zero on boot mechanics.

---

## What HZOS is building

| Pillar | What it means | Primary paths |
|---|---|---|
| **AOSP base** | AOSP / LineageOS 21+ system built our way, keeping the existing working boot model during bring-up (DSU-installed system image + temporary boot image). | `device/meta/hollywood/`, `vendor/meta/hollywood/`, `manifests/` |
| **Kernel & boot** | Build the Quest 2 4.19.325 kernel from Meta's public source tree ([facebookincubator/oculus-linux-kernel](https://github.com/facebookincubator/oculus-linux-kernel), branch `oculus-quest2-kernel-master`; local clone at `H:\oculus-linux-kernel\oculus-linux-kernel`) and package a correct boot image (AVB hash, `boot_id`, DTBO), plus a clean first-stage init overlay. | `kernel/`, `boot/` |
| **Horizon compatibility** | Bring up the stock vendor HALs and Horizon binder services (tracking, sensors, camera, parfait, power gate) through an explicit compatibility layer instead of ad-hoc boot hacks. | `horizon/` |
| **V70 UI** | Port the Horizon OS V70-era UI: extract assets from an OTA, map stock UI components, and ship an AOSP-runnable **HZOS Shell** that reproduces the V70 experience. | `ui/`, `docs/UI_PORT.md` |
| **Apps** | Take the current headset's apps (current stock build `52371960014100150`) where licensing/technical constraints allow, plus HZOS-native replacements. | `apps/`, `ui/`, `vendor/`, `ota/` |
| **Identity** | Working **hardware-backed** attestation and authentication: Keystore/KeyMint on the device's TEE, Gatekeeper, and normal Meta account sign-in. Authentic only — no attestation forgery, auth bypass, or DRM circumvention. | `identity/` |
| **Optimization** | Boot time, memory, thermal and scheduler tuning for the standalone VR form factor, with measurements at each phase. | `kernel/configs/`, `docs/ROADMAP.md` |

### Note on “V70” and OTA availability

Versioning here is confusing, so the verified facts are:

- **Meta skipped v70 for Quest 2.** The community archive at
  [cocaine.trade/Quest_2_firmware](https://cocaine.trade/Quest_2_firmware) lists v69 then v71 for
  Quest 2, and contemporary coverage confirms v70 shipped only to Quest 3 / 3S. There is no public
  Quest 2 v70 OTA: **v69** = build `51093690179300150` (Android 12) and **v71** = build
  `51203760112800150` (Android 12, the UI-refresh release Quest 2 got instead of v70).
- **Current stock is newer.** The headset's current build `52371960014100150` is labelled
  **v2.10.0** in the 2026 numbering (Android 14). The recent "streamlined Navigator / Theater
  environment" PTC article refers to **Horizon OS 2.10 PTC (2026)**, not to v70.

So the UI source is kept **configurable** with two concrete candidates: **v71** as the nearest
archived Quest 2 stable corresponding to the skipped v70, and the **current v2.10 build** (whose
UI is already newer and whose apps/vendor files are needed anyway). If the user meant a specific
build, only that OTA needs to be supplied. See [docs/OTA.md](docs/OTA.md) and
[docs/UI_PORT.md](docs/UI_PORT.md) for the verified catalog work.

---

## Safety invariants (inherited and still mandatory)

These apply to every script, agent and future test session:

- **Never flash `boot_b`.** Keep slot `a` active.
- **Never flash test images or GSI/HZOS system images to permanent partitions.** Use one-shot
  DSU + temporary `fastboot boot` only, until the user explicitly changes the plan.
- **Never relock the bootloader. Never write RPMB.** Never erase/flash `misc` (only zero
  `misc[0:832]` when clearing a stuck BCB, using the proven recovery image).
- Stock `boot_a` stays recoverable from the local backup; Meta's `super` partitions stay untouched.
- **No device testing, `adb`, `fastboot`, USB or Kugel during the base-coding phase.**
- **Never commit** `src/fork.md`, multi-GB images/OTAs, raw dumps, or Meta proprietary
  binaries/APKs. Proprietary firmware stays local-only under ignored `artifacts/` paths.

See [src/fork.md](src/fork.md) for the full verified device, recovery, root, and tracking notes.

---

## Repository map

| Path | Owner workstream | What it is |
|---|---|---|
| `src/`, `scripts/`, `tools/`, `evidence/` | legacy (upstream) | Working GSI boot port: ramdisk wrapper, compat helper, APEX helper, Kugel/DSU trial runners. Kept intact as the known-good reference and current boot path. |
| `docs/ARCHITECTURE.md` | parent | Target HZOS architecture, boot flow, legacy comparison, security model. |
| `docs/ROADMAP.md` | parent | Phased plan from base scaffold to device testing and a full HZOS release. |
| `docs/WORKSTREAMS.md` | parent | Workstream ownership, delegation record, deliverables and integration notes. |
| `docs/LEGACY_GSI_PORT.md` | legacy | Original upstream README (GSI boot port details/troubleshooting). |
| `ota/`, `docs/OTA.md` | OTA workstream | OTA catalog, verified downloader, payload/partition extraction, blob/UI inventory. |
| `device/meta/hollywood/`, `vendor/meta/hollywood/`, `manifests/`, `docs/ANDROID_BUILD.md` | Device workstream | AOSP/LineageOS device tree, vendor blob extraction, repo manifests, build docs. |
| `kernel/`, `boot/`, `docs/KERNEL_BOOT.md` | Kernel/boot workstream | Kernel build scripts/config fragment, boot image tooling, production first-stage init. |
| `horizon/`, `identity/`, `docs/SERVICES.md`, `docs/IDENTITY.md` | Services workstream | HorizonCompat service layer, authentic Keystore/KeyMint/Gatekeeper/OAuth base. |
| `ui/`, `docs/UI_PORT.md` | UI workstream | V70/V71 UI extraction tooling, component map, and the HZOS Shell app. |
| `apps/` | parent | Offline collector/stager for apps from the current-headset build (local-only, never committed). |
| `hzos.py`, `Makefile` | parent | Offline workspace CLI (`doctor`, `validate`, `status`), no device actions. |
| `artifacts/` (ignored) | local only | Downloaded OTAs, extracted images, built outputs, proprietary blobs. Never committed. |

A detailed layering diagram and data flow live in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Quick start (offline, no headset needed)

Requirements on this Windows host: Python 3.11+ (3.14 is installed), Git, and optionally the
Android SDK/NDK already present at `C:\Users\User\AppData\Local\Android\Sdk` and
`H:\android-ndk-r29`. Reference assets used by scripts live outside the repo and are read-only:
`H:\Quest2Android\artifacts\` (stock/diagnostic boot images, GSI images),
`H:\oculus-linux-kernel\oculus-linux-kernel\` (kernel source), and
`H:\Quest2_Research\tools\payload-dumper-go.exe`.

```powershell
cd H:\HZOSV2
python -u -X utf8 hzos.py doctor     # check local tools/reference paths; no device access
python -u -X utf8 hzos.py validate   # offline syntax/unit checks across workstreams
python -u -X utf8 hzos.py status     # workstream + catalog summary
```

Fetching and extracting OTAs is deliberately explicit and goes to ignored `artifacts/` only:

```powershell
python -u -X utf8 ota\fetch_ota.py --help
python -u -X utf8 ota\extract_ota.py --help
python -u -X utf8 ota\blob_inventory.py --help
```

Device testing commands will be added in later phases and must only be run with user approval;
the legacy trial runner (`tools/run_boot_trial.py`) remains as reference and is **not** part of
the base-coding flow.

---

## Current honest status

- **Base scaffold done:** repository forked to `H:\HZOSV2`; OTA pipeline, device tree/vendor
  plumbing/manifests, kernel/boot tooling, HorizonCompat + identity/auth base, UI port tooling and
  HZOS Shell app scaffold all landed; offline validation CLI added. See
  [docs/WORKSTREAMS.md](docs/WORKSTREAMS.md) for exact deliverables and caveats.
- **On-device (authorized 2026-12-30, temporary `fastboot boot` + one-shot DSU only):** booted
  clean stock via `quest2-boot-bcbfix4.img`, then one-shot DSU + `quest2android-diagnostic-v134.img`
  to a working LineageOS 21 GSI (`bc=1`), installed HZOS Shell there, and verified:
  - HZOS Shell v0.2 renders **one complete UI pane per eye** (each 1832x1920), scaled 0.90x,
    with working launcher tiles (Clock, Contacts, Messaging, Phone, Settings), mirrored panels,
    WebView 2D panel, AOSP Settings handoff, and `FLAG_KEEP_SCREEN_ON` so the display stays awake.
  - Runtime **de-Lineage cleanup**: HZOS Shell is the default HOME role; SetupWizard, Trebuchet,
    LineageParts, Aperture, Eleven, Jelly, Recorder and 18 other Lineage user-facing packages are
    disabled; provisioning complete. Internal `org.lineageos.lineagesettings` provider had to stay
    enabled because this GSI's SystemUI crashes without it; removing Lineage framework code for
    real requires the HZOS system image rather than runtime masking.
  - Evidence: [evidence/hzos-shell-v0.2-dualeye.png](evidence/hzos-shell-v0.2-dualeye.png) and
    `artifacts/device-tests/` (ignored). Details in [docs/WORKSTREAMS.md](docs/WORKSTREAMS.md).
  - **HZOS-built kernel boot test passed (step 7):** temporarily booted
    `artifacts/boot/hzos-kernel-stock-ramdisk.img` (stock ramdisk + kernel compiled from Meta's
    source with Android clang r450784e). Stock Android 14 reached `sys.boot_completed=1`;
    `/proc/version` shows the HZOS-built kernel (`#1 SMP PREEMPT ... clang 14.0.7/r450784e`);
    Wi-Fi HAL, audio, sensors/tracking HAL and display all running; focus on stock
    `com.oculus.vrshell/HomeActivity`.
- **Workstreams completed (offline/artifacts):** kernel/boot build + AVB-safe repack + first-stage
  shim; tracking/controllers/hand-tracking scaffold; drivers/kernel-module inventory; and the v71
  OTA extraction (priority staging: 71 APKs incl. `VrShell`, 51 standalone sounds + 96 APK sounds,
  5,944 icons/drawables, 215 fonts, 216 native libraries; 7,588 files / 1.22 GB local artifacts;
  manifest `artifacts/v71-ui/51203760112800150/manifest.json`; see `docs/V71_UI_EXTRACTION.md` and
  `docs/WORKSTREAMS.md`). Current-stock v2.10 OTA is downloaded/verified but not extracted/compared.
- **HZOS GSI image surgery boots (`bc=1`):** `image/build_hzos_gsi.py` + the HZOS-patched
  diagnostic boot image built by `tools/device/build_diagnostic_gsi_boot.py` (from v134; fixes
  the default-namespace flattened-APEX problem caused by the GSI's forced
  `ro.apex.updatable=true`) booted on the headset: HZOS Shell is HOME, removed Lineage/user
  apps are absent, the four v71 Oculus framework jars + shared-library XML and v71 sounds are
  installed. Evidence: [evidence/hzos-gsi-test2-boot.png](evidence/hzos-gsi-test2-boot.png),
  `docs/IMAGE_SURGERY.md`.
- **HZOS Shell v71 icons/sounds:** `ui/hzos-shell/build.py` stages v71 PNG icons and the four
  Quest UI sounds from the extracted v71 UI manifest at build time; the shell tints the v71
  monochrome permission glyphs and keeps the real Settings launcher icon. The app grid also
  adds a "Device setup" tile (Meta glyph icon) that launches the v71 SystemUX device-pairing
  screen when that package is installed. Verified on-device (screenshots
  `artifacts/device-tests/hzos-shell-v71tiles3.png`, `device-setup-via-tile.png`, ignored).
- **First real v71 UI on the GSI:** the original v71 `LibraryPanelApp` Navigator bar
  (`com.oculus.navigator.app.SystemBarActivity`) and `SystemUX` device pairing
  (`com.oculus.panelapp.devicepairing.DevicePairingActivity`, showing the "Welcome to Xbox Cloud
  Gaming (Beta)" onboarding) render as normal full-panel windows after re-signing with
  `ui/v71-port/build_v71_panel_ui.py`. Required manifest edits: `uses-native-library
  required=false` (else install is refused) and `<uses-library com.oculus.os.platform>` (else
  `NoClassDefFoundError: com.oculus.os.VrAccountManager`). Verified on-device; evidence:
  [evidence/v71-navigator-bar.png](evidence/v71-navigator-bar.png) and
  [evidence/v71-systemux-xbox-onboarding.png](evidence/v71-systemux-xbox-onboarding.png).
  Details in [docs/VRSHELL_RUNTIME.md](docs/VRSHELL_RUNTIME.md) section 4c / E1.
- **HZOS Shell 0.3 hosts the real v71 panels (device-verified 2026-12-30):** HZOS Shell no longer
  draws its own home. It hosts the real v71 **Library** panel as home (both eyes, viewport
  1427×892 over the v71 skybox), plus the real v71 **Quick settings** and **Settings** panels
  through the decoded `*StandalonePanelService` protocol (Surface + socket + `layeredInput`). All
  three load and render on the headset; the HZOS-drawn switcher strip remains as the fallback
  launcher, and a recovery card appears if a panel fails. Local compatibility patches (v71-only
  APKs, every other entry byte-identical): Meta-VrShell caller check replaced with an HZOS-Shell
  signature permission, Library Unknown Sources on, Settings brightness stubbed, 23 Link-broker
  native calls neutralised, Settings first-run permission block and lockscreen query bypassed.
  Evidence: `evidence/hzos-shell-0.3-library.png`, `hzos-shell-0.3-quick-settings.png`,
  `hzos-shell-0.3-settings.png`; docs `V71_SHELL_HOST.md`. Known gaps: Security / App permissions /
  Wi-Fi details pages may crash, warmth/search may hang on the missing `vrdevice`, brightness is
  fixed.
- **HZOS sample apps for the Library:** `ui/hzos-testapps/` builds 10 clean-room test apps
  (Calendar, Clock, Contacts, Messaging, Phone, Notes, Files, Gallery, Music, Calculator, ~25 KB
  each). Installed as data apps they appear in the v71 Library's Unknown Sources list and launch
  from its tiles (verified with HZOS Calculator on device). See `docs/TEST_APPS.md`.
- **Navigator bar:** the real v71 Navigator **dock** (the dark bottom bar with avatar/status capsule,
  bell, coloured app tiles, settings gear, apps grid) is `SystemUX.apk`'s
  `com.oculus.panelapp.anytimeui.AnytimeUIPanelService`; hosting it as HZOS Shell's persistent main
  bar is in progress (`ui/hzos-anytime/`, `docs/V71_ANYTIME_BAR.md` pending). The freeform
  `SystemBarActivity` opened by the strip's "Navigator bar" button is only the 2D theater control
  bar (v71 light-glass row), not the dock.
- **Quest-UI reference:** the user-supplied `Quest-ui.rar` (a third-party clean-room web remake of
  Horizon OS v71 with its firmware APKs/images, icons/sounds/fonts and layout source) now lives,
  ignored, at `artifacts/quest-ui-ref/quest-ui.rar`; see `docs/QUEST_UI_REFERENCE.md` for contents
  and how it is used as a reference only.
- **v71 VrShell on the GSI (in progress):** raw OTA APK is missing its v2 signature block; after
  local re-signing it installs. `ui/v71-port/build_vrshell_v71ui.py` now produces the tested
  `VrShell-v71ui` system app: `zipalign -p` + debug signature, manifest `<uses-library
  com.oculus.os.platform>` + declared normal `READ_FOCUS_STATE`, classes3-5 dex from
  vros-framework / oculus-system-services / ocui, a single-dex merged platform+vros jar
  (`hzos_platform_merged_single.jar`), a privapp allowlist, and five verified bytecode patches
  for missing SpatialInputHostManager. `ShellApplication` Java init completes (Firebase,
  SoLoader, PreferencesManager, notifications, ShellService) and both Oculus services are
  contacted. The process then crashes in native `libshell.so` (`ShellAppBase::ShellAppBase`,
  SIGSEGV at +0x6e610c) because `OsSdkLoader` cannot `dlopen("libossdk.oculus.so")` — the v71
  OSSDK platform library is absent from the GSI. Root cause pinned from the tombstone and
  logcat (`OSSDK module 'libossdk.oculus.so' not found`); the wider closure is mapped in
  [docs/VRSHELL_RUNTIME.md](docs/VRSHELL_RUNTIME.md). HZOS Shell stays the visible home until
  the Oculus runtime/compositor (or HorizonCompat equivalents) can actually draw.
- **Oculus v71 native services run on the GSI:** `hzos_settingsserver` (publishes
  `PreferencesService`) and `hzos_vrfocusserver` (publishes `vrfocus`) run as init services
  from `hzos-oculus.rc` in `/system/system_ext/bin`, with an `LD_PRELOAD` shim restoring two
  Android 12 symbols removed from Android 14 `libbinder`/`libaudioclient`, three stub libs, and
  the v71 private library closure. Sources/tooling: `image/oculus_services/`
  (`build_shims.py`, `stage_oculus_v71.py`), research in
  [docs/OOCULUS_SERVICES.md](docs/OOCULUS_SERVICES.md). The staging tree is built offline but
  `image/build_hzos_gsi.py` does not yet consume it (the live DSU image was staged directly).
- **HZOS-built kernel + diagnostic GSI boot image:** `tools/device/build_hzos_kernel_gsi_boot.py`
  packages the HZOS-built `Image` into the v137 diagnostic ramdisk
  (`artifacts/boot/hzos-kernel-diagnostic-gsi.img`, SHA-256 `0ff6e971…72ddd`); offline
  verified only — not yet booted on the headset. See [docs/KERNEL_BOOT.md](docs/KERNEL_BOOT.md).
- **Not yet done:** HZOS AOSP system image build, booting the HZOS-built kernel together with a
  working HZOS system image, full v71 VrShell bring-up (the `libossdk.oculus.so` VR/tracking/
  compositor library closure and companion Oculus services), wiring the Oculus services staging
  tree into `image/build_hzos_gsi.py`, controllers/hand tracking bring-up, attestation/auth
  validation, driver/HAL bring-up beyond the legacy v134 tracking base.
