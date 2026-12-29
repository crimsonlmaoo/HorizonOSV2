# LineageOSPort — Quest 2 LineageOS 21 GSI Boot Port

Private work-in-progress port that boots a **LineageOS 21 (Android 14, SDK 34)** GSI on **Meta Quest 2 (`hollywood`, SM8150, stock 4.19 kernel)** via **DSU + temporary `fastboot boot` diagnostic ramdisk**, reaching **`sys.boot_completed=1` on the GSI** and a **readable LineageSetupWizard setup screen**.

![Welcome to LineageOS setup screen on Quest 2 GSI](evidence/gsi-setup-v130-screenshot.png)

Verified milestone (trial `v130`):
- `sys.boot_completed=1` with GSI fingerprint `google/lineage_arm64_bvN/tdgsi_arm64_ab:14/UQ1A.240205.004/...` (non-oculus fingerprint, normal `device` ADB, not stock fallback and not recovery).
- `mCurrentFocus` on `org.lineageos.setupwizard/org.lineageos.setupwizard.WelcomeActivity` with crisp rendered "Welcome to LineageOS" setup UI (`Start` button, accessibility settings, etc.).
- Display sleep requested afterwards (`input keyevent 223`) and device interaction stopped.

## Safety invariants (must never be broken)

- **Never flash `boot_b`.** Slot `a` remains the active slot (`current-slot: a`).
- **Never flash GSI or test boot images to permanent partitions.** GSI is only booted via **DSU**; diagnostic boot images are only booted temporarily via **`fastboot boot`**.
- Meta's `super` logical system partitions (`system_a`, `system_ext_a`, `product_a`, `vendor_a`, `odm_a`) stay untouched. `boot_a` holds original stock Meta boot (or original stock backup image restored for clean stock recovery).
- Never relock the bootloader. Never write RPMB. Meta stock software remains recoverable (`fastboot` to bootloader and normal stock boot once DSU is disabled).

## Architecture

1. **Ramdisk PID 1 wrapper** (`src/wrapper/claude-overlay-init.c`):
   - Opens raw block logger device (`sdd`, major 8 minor 48) and `/dev/kmsg` before fork.
   - Forks a logger child that writes **only to unallocated raw space on `sdd`** (offset 3 MiB onward, 1200-block ring + cursor header — never touches an ext4 journal, never wraps away the tail) and after timeout calls `reboot()` directly so one-shot DSU returns the headset to clean Meta stock.
   - Parent (PID 1) launches `prepare_gsi_policy_for(1)` from `src/wrapper/compat.c` and **`execv("/init.real", ...)`** so real Android init runs as PID 1 (`SetupCgroups` and PID-1 checks pass).
2. **`compat.c` chroot helper**: waits for first-stage switch root, chroots into target root, and bind-mounts:
   - Patched SELinux CIL/policy files (removing unsupported Linux 5.8 `bpf` references cleanly via compatibility policy inputs — policy compiles via `secilc` with only non-fatal `bpf` warnings and loads).
   - Custom `apexd.rc` (`claude-apexd-v114.rc`) with real `/system/bin/apexd` main service (provides `apexservice` AIDL so `SystemServer` `ApexManager` does not block), plus Agent B's `claude-usb.rc` ADB override.
   - `ro.zygote=zygote64_32` in `/odm/etc/build.prop` (provides `zygote_secondary` socket required by `ActivityManagerService.finishBooting` -> `ZygoteProcess.bootCompleted`).
   - Patches `/vendor/etc/init/hw/init.kona.rc` to strip its `override` `surfaceflinger` block so GSI's `surfaceflinger.rc` is used, and patches `init.usb.rc`/`adbd.rc` adbd paths.
   - Stages `claude-apex-setup`, `claude-usb-up.sh`, dual-eye `bootanimation-fit.zip` and binds our bootanimation zip over `/product/media/bootanimation.zip`.
3. **Static APEX & data helper** (`src/apex-helper/apex_setup.c`, run for `apexd-bootstrap`):
   - Bind-mounts all 39 flattened APEX directories from `/system/system_ext/apex/<dir>` to `/apex/<pkg>` and `/apex/<manifest package>` (including `com.android.vndk.v34` from `com.android.vndk.current`) plus `@version` paths, writes `apex-info-list.xml` (with explicit `chmod 0644` so `servicemanager` VINTF parsing succeeds).
   - Writes Agent C's validated fallback `ld.config.txt` (`src/ldconfig/`) so `linkerconfig` failures never leave broken linker namespaces.
   - Formats DSU `userdata_gsi` (`dm-*`) as plain unencrypted ext4 and binds an unencrypted ext4 `/data` entry into `/vendor/etc/fstab.hollywood` (bypasses `vold`/`vdc` `encryptFstab` deadlock and `cannot wipe within GSI`).
   - Strips `<feature name="android.software.device_lock" />` from `com.android.devicelock` APEX `privapp_allowlist_...xml` (which bundled that feature declaration) so `DeviceLockService` doesn't crash `SystemServer` when PMS hasn't scanned the APEX controller APK.
4. **Kernel cmdline on temporary boot image**:
   - Appends `enforcing=0 androidboot.selinux=permissive audit=0` (permissive during bring-up, and disables SELinux AVC audit floods that otherwise drown kmsg and logcat).
5. **USB ADB bring-up** (`src/assets/claude-usb-up.sh` + `claude-usb.rc`):
   - Builds a configfs gadget using Meta's USB IDs `2833:0086` (already bound to WINUSB on Windows), mounts FunctionFS `adb`, starts APEX `adbd` (`/apex/com.android.adbd/bin/adbd`), and binds `ffs.adb` to UDC with a watchdog.
6. **Framework unblockers used to reach setup cleanly**:
   - **Sensors**: `SENSORS_HAL_FIX_MODE=2` at wrapper compile time hides the `sensors@2.0` VINTF fragment and strips the ODM sensors HAL rc block so native `SensorService` (in-process in `system_server`) registers zero-sensor `sensorservice` immediately (bypassing ODM prebuilt HAL linker symbols `__android_log_buf_assert` / `EventFlag` which belong to Meta's custom `liblog` and VNDK `libfmq.so`).
   - **Wi-Fi service**: binds an XML into `/system/etc/permissions` adding `<feature name="android.hardware.wifi" />` so `SystemServer` starts Java `WifiService` and publishes `wifi` (`WifiManager` non-null). Without this, `LineageSetupWizard` crash-looped with `NullPointerException` on `WifiManager.setWifiEnabled`.

## Building and running

1. `python scripts/build_boot_image.py H:/Quest2Android/artifacts/my-test-boot.img`
   - Uses NDK clang to compile wrapper `init` and `claude-apex-setup` (with `PT_TLS` `p_align` patched to 64 — NDK's default emutls gives `0x8` which bionic 64-bit aborts on!).
   - Repacks the diagnostic template ramdisk and recomputes `boot_id` and AVB hash descriptor + footer offsets.
2. Boot stock Meta to `boot_completed=1` with Kugel root reachable on TCP 4444 (`tools/root4444.py` forwards `tcp:4444`).
3. `python tools/run_boot_trial.py H:/Quest2Android/artifacts/my-test-boot.img`
   - Runs `gsi_tool enable -s` (one-shot DSU — first-stage marks DSU `disabled` on entry so any later reboot from GSI returns straight to clean Meta stock).
   - Runs `fastboot boot <image>` and watches for GSI `sys.boot_completed=1` (non-oculus fingerprint), wakes display, launches `SetupWizardActivity`, captures a screenshot.

## Known current state and next steps

- Currently configured for **first-boot setup milestone** (zero-sensor `sensorservice` mode 2; ODM `trackingservice`, sensors HAL, and ODM Wi-Fi HAL disabled via temporary rc binds).
- `libmetalogshim.so` (`src/metalogshim/`) already solves Meta's missing `__android_log_buf_assert@@LIBLOG` via `LD_PRELOAD` (staged on an `/odm` mount path so vendor linker namespace permits preloading it).
- `EventFlag` symbols missing on GSI (`createEventFlagEilPPS1_` etc.) are exported by **stock VNDK v34 `libfmq.so`** (`/apex/com.android.vndk.v34/lib64/libfmq.so` on stock Meta) — porting pose/head tracking next should stage stock's VNDK `libfmq.so` or link against it alongside `libmetalogshim.so` and enable ODM sensors/tracking services.
- Head-pose client APIs identified on stock: `/system_ext/lib64/libtrackingserviceclients.so` (`createHeadTrackingFbs(version=8|9)` / `createHeadPoseTrackerV2`) and wrapper `libheadtracker.oculus.so` (`createHeadTracker(type)`, `getHeadTrackerState(...)`, `destroyHeadTracker`), plus official `/system_ext/bin/trackinginterface_cli`.
- Meta `boot_b` and Meta system partitions are untouched. SteamOS backups from prior work are outside this repo.

## Repository layout

- `src/wrapper/` — ramdisk `init` wrapper and `compat.c` bind/compat helper
- `src/apex-helper/` — static APEX bind + ext4 data helper
- `src/metalogshim/` — Meta `__android_log_buf_assert` LD_PRELOAD shim
- `src/ldconfig/` — validated fallback `ld.config.txt` helper + config
- `src/assets/` — `claude-apexd.rc`, `claude-usb.rc`, `claude-usb-up.sh`, dual-eye `bootanimation-fit.zip`
- `scripts/` — `build_boot_image.py` and GPT-6's DSU/ext4 patch scripts
- `tools/` — packer, Kugel root TCP helpers, DSU trial runner
- `evidence/` — verified GSI setup screen screenshot
