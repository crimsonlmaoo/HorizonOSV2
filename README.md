# HZOS — a clean-room Horizon-compatible OS for Meta Quest 2 (`hollywood`, SM8250)

HZOS is a clean-room, AOSP/LineageOS 21-based operating system project for the **Meta Quest 2**
(`hollywood`, Snapdragon XR2 / SM8250 `kona`). Everything here is built and tested on a real
headset over a **one-shot DSU + temporary `fastboot boot`** flow — no permanent partitions are
flashed.

> **Forking this into your own custom Quest 2 OS?** Start with
> [FORK_TEMPLATE.md](FORK_TEMPLATE.md) (architecture, safety invariants, bring-up order, fork and
> Git checklist) and [AGENTS.md](AGENTS.md) (rules for LLM agents). Copy the template to a
> local-only, gitignored `fork.md` and fill in your own headset and workspace details.

> **TL;DR:** real Horizon OS v71 UI (Library, Navigator dock, Settings) is running inside a
> standalone OpenXR shell on a Quest 2, with 6DoF head tracking, a gaze cursor, Volume Down
> click/hold/double-tap, and a real XR window manager: apps open as separate movable XR windows
> (own VirtualDisplay + title bar + close button), while the v71 shell panel and floating dock
> stay independent. Next up: controller tracking, hand tracking, and the v71 settings /
> notifications / home-environment / authentic account workstreams.

---

## Status at a glance

| Area | Status | Notes |
|---|---|---|
| Quest 2 boot vehicle (one-shot DSU + temp `fastboot boot`) | 🟢 Working | LineageOS 21 GSI boots to `sys.boot_completed=1`; stock vendor partitions untouched |
| HZOS kernel/boot diagnostic image | 🟢 Working | `artifacts/boot/hzos-kernel-diagnostic-gsi.img`; boot/init shim docs in `docs/KERNEL_BOOT.md`, `docs/IMAGE_SURGERY.md` |
| HZOS Shell app (`org.hzos.shell`) | 🟢 Working | Hosts the real v71 panels; single-pane on XR displays, dual-pane on the headset's 3664x1920 display |
| Real v71 Library / Navigator dock / Settings panels | 🟢 Working | Real v71 APKs hosted as panel services (`docs/V71_SHELL_HOST.md`, `docs/V71_ANYTIME_BAR.md`) |
| v2.10 OpenXR runtime + 6DoF head tracking | 🟢 Working | Session focused, live `head pose in LOCAL flags=0xf`; MemoryBroker fix in `docs/MEMORYBROKER_FIX.md` |
| HZOS XR Shell (v71 panel + detached floating dock in XR) | 🟢 Working | Two independent world-locked, rounded, movable quads with title/handle strips and rounded corners (`docs/XR_SHELL.md`) |
| Gaze cursor + Volume Down input | 🟢 Working | Head-ray dot on the aimed widget; tap = click, hold = press & hold / drag, double-tap = double click; hold on a title strip grabs/moves the widget in XR; global Volume Down key filter (`XrKeyService`) works while an app window has focus |
| Dock / Library XR launch integration | 🟢 Working | **HZOS XR** dock pill and Library `HZOS Flat XR` tile launch the XR client |
| v71 system sounds | 🟢 Staged | 249 audio files staged and pushed (`docs/V71_SOUNDS.md`); audible check not exhaustively listened to |
| Window manager (separate app windows, close button, dock/shell separate) | 🟢 Working | Apps launched from HZOS Shell open as their own movable XR windows (own VirtualDisplay + 1280x848 swapchain, FlatXr title bar with grip + X close, up to 4); gaze tap/hold/drag input goes to the app display; X close force-stops the app via `ActivityManager.forceStopPackage`; shell panel + dock stay separate (`docs/XR_SHELL.md`) |
| Android Settings in an XR window | 🟢 Working | `android.settings.SETTINGS` launched through the window manager opens `SettingsHomepageActivity` on its own display/quad and closes cleanly (`docs/XR_SHELL.md`, `docs/SETTINGS_APP.md`) |
| Wi-Fi | 🟠 Partial | Enabled and scanning on the GSI (19 scan-result lines); no network joined yet (`docs/WIFI_BLUETOOTH.md`) |
| Bluetooth | 🟠 Partial (test-only RAM path) | With `ro.apex.updatable=false` + runtime permission grants, adapter reaches `state: ON`; not in the image yet; controller pairing still needs `OVRRemoteService`/`CMSHeadset` (`docs/WIFI_BLUETOOTH.md`) |
| Touch controllers (6DoF controllers, buttons, pairing) | 🔴 Not working | Two JEDI controllers are paired and visible to the sensors HAL, but `CMSHeadset`/`OVRRemoteService` and `IVrPowerManager` are missing, so `Primary Remotes` stays empty and the runtime falls back to hand mode (`docs/CONTROLLER_TRACKING_PLAN.md`) |
| Hand tracking | 🔴 Blocked | Hand prefs seeded, PAL endpoints published, MR service connected, but the runtime waits forever for the VROS hand-mode response; tracker engine stays `CREATED` with 0 fps (`docs/HAND_TRACKING_VROS.md`) |
| Identity / attestation | 🟠 Planned | Authentic hardware-backed attestation and normal account sign-in only; no spoofing or bypass (`docs/IDENTITY.md`, `docs/AUTH_ATTESTATION_EXTRACTION.md`) |

Legend: 🟢 device-verified working · 🟠 in progress / partial / next · 🔴 not working or blocked.

---

## What works today (device-verified)

- **Boot**: Quest 2 boots the HZOS diagnostic boot image with a DSU-installed GSI. The stock
  boot slot `a` is kept; `boot_b` is never touched and no image is flashed to a permanent
  partition.
- **XR runtime**: the stock v2.10 OpenXR runtime runs on the GSI (`hzxr.sh start`), with a working
  MemoryBroker so head tracking reaches OpenXR clients. World-locked test cards and the XR shell
  render in stereo at 60 fps.
- **HZOS Shell**: real v71 `LibraryPanelApp` and `AnytimeUI` dock run inside HZOS Shell; the
  v71 panels' focus/permission checks work alongside the v2.10 runtime through a small shim
  (`docs/DOCK_XR_TRACKING.md`).
- **HZOS XR Shell**: the v71 shell panel and the v71 dock are presented as two separate
  world-locked XR quads with their own swapchains, rounded corners, a dark title bar / grip
  handle, and a detached floating dock tilted toward the eyes. Both can be moved in XR by
  holding Volume Down on their title strip and aiming with the head.
- **Gaze + controls**: a stereo gaze dot is ray-cast from the headset onto the widgets.
  Volume Down clicks at the dot; holding keeps the press down (drag / long-press); two quick
  presses are a double click. Volume Up is untouched. In shell mode an accessibility key filter
  (`XrKeyService`) catches Volume Down globally, so clicks keep working even when an app window
  has input focus.
- **Input into HZOS Shell**: gaze-pointer events are injected into the active XR shell view
  hierarchy, so the real v71 Library/dock respond like touch input (verified by launching a v71
  panel activity from a tile).
- **XR window manager**: when HZOS Shell runs in XR, app launches are broadcast to FlatXr
  (`OPEN_WINDOW`) instead of covering the shell. Each app gets its own VirtualDisplay, swapchain
  and movable XR quad with a FlatXr-drawn title bar (grip + circular X close), up to 4 at once.
  Gaze clicks/holds on the app content are sent to that app's display (`input -d <id> tap` /
  `motionevent`); tapping the X closes the window and force-stops the app. Verified end to end on
  the headset: Library tile -> calculator in its own window -> tap -> hold/drag -> close ->
  `quads=2`; AOSP Settings likewise opens in its own XR window.

See the walkthrough in [docs/XR_SHELL.md](docs/XR_SHELL.md) and screenshots in
[`evidence/`](evidence/).

---

## What's next / known limitations

| Item | Status | Where it stands |
|---|---|---|
| **Window manager extras** | 🟠 Next | App windows can be moved and closed; resizing/rotation and an XR keyboard surface for app text input are not implemented yet (max 4 app windows) |
| **Touch controllers** | 🟠 Next | Both controllers are already paired (two JEDI entries in the sensors HAL) and survive the DSU path; missing `CMSHeadset`/`OVRRemoteService` and `IVrPowerManager` block tracking (`docs/CONTROLLER_TRACKING_PLAN.md`) |
| **Hand tracking** | 🔴 | Software path investigated (see [docs/HAND_TRACKING_VROS.md](docs/HAND_TRACKING_VROS.md)); tracker engine never activates; missing VROS hand-mode response / PAL data provider |
| **Exiting XR** | 🟠 | Force-stopping the XR client leaves the runtime's black presentation window until `hzxr.sh stop; hzxr.sh start` |
| **v71 Settings writes** | 🟠 | v71 settings use the older `vros.preferences.IPreferencesService` descriptor while the v2.10 runtime uses `internal.horizonos.os.preferences`; reads/writes via v71 Settings can warn |

---

## Safety and testing rules

- **Never flash `boot_b`.** Keep slot `a` active; never relock the bootloader.
- **Never flash test/GSI/HZOS images to permanent partitions.** Use one-shot DSU + temporary
  `fastboot boot` only, unless the plan is explicitly changed.
- **Never write RPMI/misc**, never rename `/metadata/gsi/dsu`.
- **Authentic attestation/auth only** — no spoofing, forging or bypassing Meta/Google attestation
  or DRM.
- **No proprietary third-party material is redistributed in this repo.** User-supplied reference
  archives (v71 web remake, firmware dumps, APKs, OTA zips) live under ignored `artifacts/` and
  are never committed; extracted UI assets shipped to the device are pinned to the documented
  v71 OTA build. See [docs/QUEST_UI_REFERENCE.md](docs/QUEST_UI_REFERENCE.md).

---

## Repository map

| Path | What it is |
|---|---|
| `ui/hzos-shell/` | HZOS Shell Android app: hosts v71 panels (Library, Settings, Anytime dock), XR single-pane mode (`XrShellActivity`), gaze-pointer receiver |
| `ui/hzos-anytime/`, `ui/hzos-panel-host/` | v71 Anytime dock / panel hosting helpers |
| `xr/flatxr/` | OpenXR client + XR window manager (`FlatXrActivity`, `flatxr.cpp`, `WindowCommandReceiver`, `XrKeyService`) — test cards, world mode, HZOS XR Shell renderer, separate movable app windows with title bars/close button, global Volume Down key filter |
| `xr/shim/`, `xr/stage.py`, `xr/scripts/hzxr.sh` | v2.10 runtime staging, shims (focus/MemoryBroker/OS-ABI fixes), device-side XR control script |
| `boot/`, `kernel/`, `device/`, `vendor/` | Boot image tooling/shim, kernel config, device/vendor trees |
| `tracking/`, `identity/`, `horizon/` | Tracking/VROS bring-up notes & tools, identity, Horizon compat |
| `apps/` | HZOS-native sample apps (Calculator, Clock, Settings, etc.) |
| `docs/` | All technical deep-dives and bring-up logs |
| `evidence/` | Committed screenshots/logs proving device-verified features |
| `artifacts/` | Ignored, local-only build outputs, DSU images, temporary reference archives |

---

## Build & test

```powershell
# from the repository root
python -u -X utf8 hzos.py validate     # repo checks: syntax, tracked files, all 11 test groups
python -u -X utf8 ui\hzos-shell\build.py
```

Device control (root adb shell, staged from `artifacts/xr/stage` to `/data/local/tmp/hzxr`):

```sh
sh /data/local/tmp/hzxr/tools/hzxr.sh start          # start v2.10 runtime + shims + MR service
sh /data/local/tmp/hzxr/tools/hzxr.sh client shell   # open FlatXr in HZOS XR Shell mode
sh /data/local/tmp/hzxr/tools/hzxr.sh stop           # stop XR, restore v71 daemons
```

---

## Documentation index

- **XR & shell**: [docs/XR_SHELL.md](docs/XR_SHELL.md) · [docs/XR_BRINGUP.md](docs/XR_BRINGUP.md) · [docs/DOCK_XR_TRACKING.md](docs/DOCK_XR_TRACKING.md)
- **v71 UI hosting**: [docs/V71_SHELL_HOST.md](docs/V71_SHELL_HOST.md) · [docs/V71_ANYTIME_BAR.md](docs/V71_ANYTIME_BAR.md) · [docs/V71_NAVBAR.md](docs/V71_NAVBAR.md) · [docs/V71_SOUNDS.md](docs/V71_SOUNDS.md) · [docs/V71_HOME_ENVIRONMENT.md](docs/V71_HOME_ENVIRONMENT.md) · [docs/UI_PORT.md](docs/UI_PORT.md) · [docs/QUEST_UI_REFERENCE.md](docs/QUEST_UI_REFERENCE.md)
- **Tracking / runtime**: [docs/TRACKING_BRINGUP.md](docs/TRACKING_BRINGUP.md) · [docs/CONTROLLER_TRACKING_PLAN.md](docs/CONTROLLER_TRACKING_PLAN.md) · [tracking/controller_diag.sh](tracking/controller_diag.sh) · [docs/HAND_TRACKING_VROS.md](docs/HAND_TRACKING_VROS.md) · [docs/MEMORYBROKER_FIX.md](docs/MEMORYBROKER_FIX.md) · [docs/MEMORYBROKER_PERMS.md](docs/MEMORYBROKER_PERMS.md)
- **Identity / attestation**: [docs/AUTH_ATTESTATION_EXTRACTION.md](docs/AUTH_ATTESTATION_EXTRACTION.md) · [docs/IDENTITY.md](docs/IDENTITY.md)
- **Settings / apps**: [docs/V71_SETTINGS_PLAN.md](docs/V71_SETTINGS_PLAN.md) · [docs/V71_NOTIFICATIONS.md](docs/V71_NOTIFICATIONS.md) · [docs/SETTINGS_APP.md](docs/SETTINGS_APP.md) · [docs/APP_WINDOWS.md](docs/APP_WINDOWS.md) · [docs/APPS_PAGE.md](docs/APPS_PAGE.md)
- **Radios / connectivity**: [docs/WIFI_BLUETOOTH.md](docs/WIFI_BLUETOOTH.md) · [tools/diag_wifi_bt.sh](tools/diag_wifi_bt.sh)
- **Boot / system**: [docs/KERNEL_BOOT.md](docs/KERNEL_BOOT.md) · [docs/IMAGE_SURGERY.md](docs/IMAGE_SURGERY.md) · [docs/ANDROID_BUILD.md](docs/ANDROID_BUILD.md) · [docs/LEGACY_GSI_PORT.md](docs/LEGACY_GSI_PORT.md)
- **Project tracking**: [docs/WORKSTREAMS.md](docs/WORKSTREAMS.md) (chronological device-round log) · [docs/ROADMAP.md](docs/ROADMAP.md)
- **Forking / agents**: [FORK_TEMPLATE.md](FORK_TEMPLATE.md) (reusable custom-OS template + Git guide) · [AGENTS.md](AGENTS.md) (agent rules, safety invariants, ownership/workflow)

---

## Notes on provenance

- HZOS is a clean-room project. No code or assets from third-party reference material are
  copied or committed; reference archives are local-only under ignored `artifacts/`.
- UI assets and panel APKs come from the documented v71 OTA build and are validated by pinned
  SHA-256 checks in the staging scripts.
- Local handoff briefs (`fork.md`, `src/fork.md`) and local notes are intentionally not tracked;
  see the repository checks in `hzos.py validate`. The tracked, reusable version is
  [FORK_TEMPLATE.md](FORK_TEMPLATE.md), and agent rules live in [AGENTS.md](AGENTS.md).
