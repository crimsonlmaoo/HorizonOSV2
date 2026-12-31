# HZOS Roadmap

This roadmap turns the Quest 2 LineageOS 21 GSI boot port into **HZOS**: a fast, fully working,
Horizon-compatible Android-based OS for the Meta Quest 2 (`hollywood`, SM8250 `kona` / Snapdragon XR2), with a V70-era
UI, current-headset apps, the kernel built from Meta's source, and authentic attestation/auth.

**Testing policy:** no device testing of any kind happens until the user explicitly approves it.
Phases P0–P2 are offline-only (code, builds, static/unit checks). Every later phase has a hard
"approval gate" and follows the safety invariants in the README / `src/fork.md` (no `boot_b`
flashes, no permanent test flashes, one-shot DSU + temporary `fastboot boot` only, never relock).

Status legend: ☑ done · ◐ in progress / scaffolded · ☐ not started

---

## Phase P0 — Fork and workstream setup ☑

- [x] Read `H:\LineageOSPort\src\fork.md` and upstream README.
- [x] Clone the port locally to `H:\CustomOSQuest2` (originally `H:\HZOSV2`, moved 2026-12-30; history preserved; `upstream` → local port,
      `github` → original repo; `src/fork.md` copied locally and remains ignored).
- [x] Define workstreams with non-overlapping path ownership and launch subagents:
      GPT-6 Luna xhigh (OTA, HorizonCompat+identity, UI), Claude Opus 5.6 high (device tree,
      kernel/boot), parent DeepSeek V4.1 Flash (architecture, roadmap, integration, validation).

## Phase P1 — Base coding (current) ◐

Goal: every workstream has real, coherent base code, and the workspace validates offline.
No headset, no OTA mega-downloads, no AOSP build yet.

- [x] Architecture and roadmap docs, legacy docs preserved (`docs/LEGACY_GSI_PORT.md`).
- [x] Workstream ownership and integration contract (`docs/WORKSTREAMS.md`).
- [ ] OTA pipeline: catalog (incl. v70 findings), verified downloader, extractor, inventory.
- [ ] Device tree + vendor extraction + repo manifests + AOSP build guide.
- [ ] Kernel build scripts/config fragment + AVB-safe boot image tooling + boot-shim refactor.
- [ ] HorizonCompat service scaffolds + identity/auth design and templates.
- [ ] V70/V71 UI component map + HZOS Shell app skeleton (+ offline debug APK if possible).
- [ ] Root offline CLI (`hzos.py`) and `.gitignore` hardening.
- [ ] Parent integration review: syntax/unit checks, cross-workstream consistency, inventory,
      local commit (no push).

**Exit criteria:** all workstream modules present and documented; `python hzos.py validate`
passes offline; no proprietary binaries or `fork.md` staged; no device interaction occurred.

## Phase P2 — Offline build readiness ☐

Goal: turn scaffolded sources into reproducible build artifacts on this PC or WSL2.

- [ ] Download the chosen OTA(s) into ignored `artifacts/ota/` (current build `52371960014100150`
      v2.10 for apps/vendor + current UI; v71 `51203760112800150` as the nearest v70-era UI
      fallback, since Meta skipped v70 for Quest 2) and confirm SHA-256. Offline-only; no headset
      needed.
- [ ] Extract partitions and produce `vendor/meta/hollywood/proprietary` via `extract-files.py`.
- [ ] Build HZOS Shell debug APK offline with SDK build-tools; sign with a local debug key.
- [ ] Build the HZOS first-stage shim with NDK; verify `PT_TLS` alignment and unit tests.
- [ ] Compile the Quest 2 4.19.325 kernel + DTBO from source with the HZOS config fragment;
      compare version string/driver set against stock.
- [ ] Set up a Linux/WSL2 or container AOSP/LineageOS 21 (or 22.2) source tree; sync with
      `manifests/hzos.xml`; run `lunch hzos_hollywood` (or GSI-style equivalent).
- [ ] Assemble a DSU-installable HZOS system image integrating HZOS Shell + horizoncompat base.
- [ ] Repack a temporary HZOS boot image and verify AVB/footer/boot_id consistency offline.

**Exit criteria:** system image, boot image, kernel, APK and blob trees build reproducibly from
scripts in the repo; all artifacts ignored by git; nothing flashed or booted.

## Phase P3 — First HZOS temporary boot (requires user approval) ☐

Gate: user explicitly authorizes device testing.

- [ ] Confirm stock headset state (`sys.boot_completed=1`, slot `a`, backup hashes).
- [ ] One-shot DSU install of HZOS system image (never permanent) + `fastboot boot` HZOS image.
- [ ] Reach `sys.boot_completed=1` with HZOS fingerprint; capture logcat/kmsg ring/screenshot.
- [ ] HZOS Shell launches as home; ADB works; display/compositor/touch/buttons work.
- [ ] Verify automatic return to clean stock Meta (one-shot DSU / watchdog) after each trial.

**Exit criteria:** HZOS boots via DSU + temporary boot, HZOS Shell is the visible home UI, and
the headset returns cleanly to stock after a reboot/timeout.

## Phase P4 — Kernel from source + real vendor/Horizon services ☐

- [ ] Boot the kernel built from Meta 4.19.325 source with the HZOS boot shim (temporary boot);
      compare boot time, drivers, thermal and stability against stock kernel.
- [ ] Bring up the real sensors HAL under HorizonCompat (`libmetalogshim` + stock VNDK
      `libfmq`/EventFlag; linker namespace placement under `/odm`).
- [ ] Bring up tracking: `trackingservice`, `IDomainPowerGate` wake recipe, camera frames from
      `cameraserver`/vendor camera HAL; verify head pose (90 Hz) via `trackinginterface_cli` and
      direct-read tools already built upstream.
- [ ] Bring up Wi-Fi/BT/audio/display brightness/controllers/battery/charging indicators.
- [ ] Replace remaining legacy boot binds with HZOS-native services/config where practical;
      define native first-stage init path (or document why the shim stays).

**Exit criteria:** sensors, 6DoF/3DoF tracking, controllers, Wi-Fi, audio and power management
work on HZOS; kernel is from source; SELinux plan for enforcing is drafted.

## Phase P5 — V70-era UI port, HZOS Shell and apps ☐

- [ ] Extract v71 and/or current-build v2.10 UI assets/APKs/overlays (v70 was skipped for Quest 2);
      complete the component map: run-via-HorizonCompat vs RRO overlay vs HZOS Shell reimplementation.
- [ ] Ship the full HZOS Shell experience modeled on V70: environment/panels, dock, app library,
      quick settings, notifications, 2D app panel, window focus/input, settings.
- [ ] Integrate selected apps from the current headset build (local-only blobs) where they run
      with HorizonCompat; replace the rest with HZOS-native apps.
- [ ] VR input model: controller/keyboard/mouse/gaze fallback; boot animation and branding.
- [ ] Performance pass on UI frame pacing and memory.

**Exit criteria:** V70-style UI is the default home, apps launch reliably, and the input model
works with headset controllers and physical buttons.

## Phase P6 — Authentic attestation, authentication and account flows ☐

- [ ] KeyMint/Keystore through the device TEE (QSEE/QTI KeyMaster firmware) with key attestation
      generating real hardware-backed certificates; Gatekeeper/Weaver/lockscreen credential flow.
- [ ] Keystore-wrapped credential/token storage; secure lock state; SELinux enforcing for
      identity services.
- [ ] Meta account sign-in via standard OAuth web flow (Custom Tabs/WebView) using the user's own
      credentials; test token refresh, sign-out, multi-account isolation.
- [ ] Document and verify which attestation verdicts can legitimately pass on an unlocked custom
      OS and which cannot; **no spoofing/forging/bypass**.
- [ ] Backup/restore and data migration behavior for identity data.

**Exit criteria:** hardware-backed keys/attestation and sign-in work authentically end-to-end;
no bypasses or forged attestation are present anywhere in the codebase.

## Phase P7 — Optimization, hardening and release ☐

- [ ] SELinux enforcing with complete HZOS policy; remove permissive cmdline.
- [ ] Encrypted user data (FBE) with hardware-backed keys for real installs; keep unencrypted
      DSU test mode only as an explicit bring-up option.
- [ ] Boot-time, memory, thermal, scheduler and power tuning; measurement baselines and
      regression thresholds.
- [ ] Update mechanism, reproducible builds, artifact manifest/SBOM, checksummed releases.
- [ ] Decide long-term install vehicle with user (DSU wrappers, GSI-style image, or full slot
      ROM after complete backups and explicit approval).
- [ ] Complete documentation: user guide, recovery, contribution, threat model.

**Exit criteria:** HZOS is usable as a daily driver on the Quest 2, optimized, documented and
recoverable without touching stock backups.

---

## Immediate next steps after P1

1. Parent reviews workstream outputs, fixes cross-module inconsistencies, runs `validate`.
2. Confirm with the user: (a) v70 was skipped for Quest 2 → use v71 as the nearest UI base, or
   target the current v2.10 UI, or supply a specific OTA; (b) Android base version (LineageOS 21
   vs 22.2); (c) approval to perform offline OTA downloads and builds (P2), then device testing
   (P3).
