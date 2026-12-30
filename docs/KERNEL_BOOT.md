# Kernel and boot chain

How the Quest 2 (`hollywood`) boots, how HZOS builds its kernel and boot image, and how to test them
later. Usage is in [kernel/README.md](../kernel/README.md), [boot/README.md](../boot/README.md) and
[boot/init/README.md](../boot/init/README.md).

**Status:** the kernel is built and all 27 stock vendor modules match it. On 2026-12-30 the parent booted the built kernel with the stock ramdisk on stock Meta Android 14 (test step 7): `sys.boot_completed=1`, Wi-Fi HAL / audio / sensors / tracking HAL / display all running. GSI and HZOS-image boots with this kernel are still pending.
"Measured" below means read from local dumps or from logs of the legacy GSI boots.

## Kernel

### Source

Meta publishes one commit per Horizon OS build. The branch head is not the right one:

| | Commit | Meta build |
|---|---|---|
| Installed stock build `52371960014100150` | `dba8278b20c9` | `5237196.1410.150` |
| Branch head on 2026-12-29 | `c35c802de4` | `5237196.3000.150` |

`kernel.env` pins the first. Built from it, the three base DTBs are byte-identical to those in the stock
boot image. The six overlays are not identical to the local `dtbo_a.img` dump, which comes from the same
folder as an older boot image. HZOS does not write that partition, so this does not matter for booting.

When the headset takes a system update, pin the matching commit and use the new stock boot image as
template.

### Configuration

`oculus_kona_defconfig` plus `oculus_hollywood_defconfig` resolve to exactly the configuration embedded in
the stock kernel (4,618 symbols, no difference). `gki_defconfig` and the `build.config.*` files are leftovers
from AOSP and are not used for this device.

`configs/hzos.config` changes little, because the stock configuration already has what a VR system needs:

| Change | Reason |
|---|---|
| `LOCALVERSION="-g023a62479ec4"`, `LOCALVERSION_AUTO` off | Same `uname -r` as stock. The source tree adds `-cip132-st16` itself, so the setting must not repeat it. |
| BBR, `sch_fq`, `sch_fq_codel` | Available for wireless streaming experiments. CUBIC stays the default. |

The remaining lines pin stock values, so that a source update cannot drop them unnoticed. Scheduler, thermal
and memory tuning mostly happens at run time (cpusets, uclamp, core control, zram) and belongs to the system
image.

Findings that affect other parts of HZOS:

- **No EROFS.** System images have to be ext4.
- **The ramdisk has to be gzip.** No other decompressor is built in.
- **No `CONFIG_USERFAULTFD`**, which newer ART garbage collection uses. Enabling it changes a core memory
  structure and with it the module interface.
- **`SCHED_TUNE` is off** although the defconfig asks for it. It excludes `UCLAMP_TASK`, which is on.
- **The README's `CROSS_COMPILE_COMPAT` turns on `COMPAT_VDSO`**, which the stock kernel does not have.
  `build.sh` leaves it out.

### Vendor modules

Wi-Fi and audio are modules in the stock vendor partition. They are checked against the CRC of every kernel
symbol they use, so an option that changes a shared structure stops them from loading. `check_modules.py`
compares them with a finished build. `check_config.py kmi` warns before the build.

With `MODVERSIONS`, the loader compares the CRCs and the flags after the release in the vermagic, but not the
release itself (`same_magic()` in `kernel/module.c`). A different suffix alone would not stop a module.

### Build result

Built on 2026-12-29 from `dba8278b20c9` with the pinned clang and `hzos.config`, in 42 minutes on 8 threads:

| Check | Result |
|---|---|
| Release | `4.19.325-cip132-st16-g023a62479ec4` |
| Stock vendor modules (`check_modules.py`) | 27 of 27 match: every symbol CRC and the vermagic flags |
| Module set | The same 27 modules as in the stock vendor partition |
| Configuration | Differs from stock in 7 symbols, none of them used in kernel headers |
| Base DTBs | Identical to the stock boot image |

This shows that the modules will be accepted. It does not show that the kernel boots.

Meta's audio techpack has symlinks that only resolve if the tree is at `<root>/kernel/qcom/kona`. In any other
place the build fails at `pinctrl-lpi.c` with `'core.h' file not found`. `build.sh` uses that path, and the
manifest (`manifests/hzos.xml`), `BoardConfig.mk` and `vendorsetup.sh` were updated by the parent to place the
source at `kernel/qcom/kona` as well. `HZOS_PREBUILT_KERNEL_DIR` remains the alternative for using the
already-built outputs in `artifacts/kernel/hollywood/`.

## Boot chain

```
ABL bootloader (unlocked, slot a)
  │  loads boot.img, picks base DTB and dtbo overlay by SoC and board ID, extends the command line
  ▼
Linux 4.19.325, unpacks the ramdisk
  ▼
/init = HZOS boot shim ── forks a worker that traces PID 1
  │ exec
  ▼
/init.real = stock first-stage init: maps the logical partitions, mounts /system from system_gsi if
  │          DSU is enabled, switches root, then mounts vendor and odm
  │ exec /system/bin/init   ◄── PID 1 is stopped here while the worker applies the overlay
  ▼
SELinux setup → second-stage init → zygote → system_server → HZOS Shell
```

Kernel time from a log of the legacy v121 image:

| ms | Event |
|---:|---|
| 1269 | First-stage init starts |
| 1307 | Switches root to `/system` (`dm-11`, `system_gsi`) |
| 1315 | `/odm` mounted, the legacy overlay begins |
| 1380 | Last legacy bind mount |
| 1397 | init opens the SELinux policy |
| 2145 | Second stage starts |

The legacy overlay finished 17 ms before init read the first file. The shim removes that race.

### Differences from the legacy image

| | Legacy wrapper | HZOS shim |
|---|---|---|
| Timing | Polls and races PID 1 | Holds PID 1 at the exec, polling as fallback |
| Patches | In C, chosen at compile time | In a text file, chosen by settings or the command line |
| Stock system without DSU | Detected through the `system_a` device | Only touches devices listed in `target_dm` |
| Kernel log | Written to unallocated space of `/dev/sdd` | Kernel log and ramoops |
| Reboot timer | Always, 110 s in v130 and 1 h in v134 | Off by default, stops once Android is up |
| Error in the helper | Reboot if the raw device is missing | Logged, boot continues |
| Flattened APEX setup in the wrapper | Failed for all 39 APEXes in the v121 log | Dropped. The separate helper stays, GSI profile only. |
| Base image | v67, with a 16 MB unused file | Stock image |

The raw log ring was dropped on purpose: writing to a fixed offset of a raw disk is a risk that a normal
boot should not take. ramoops is registered at boot (measured), with 128 KB for the console. Whether it
survives a reset of this headset has not been checked.

## Boot image format

Android boot header version 2, little-endian, 4096-byte pages. The file fills the 80 MiB partition.

| Offset | Size | Field | Stock value |
|---:|---:|---|---|
| 0 | 8 | magic | `ANDROID!` |
| 8, 12 | 4 + 4 | kernel size, address | raw arm64 `Image`, `0x8000` |
| 16, 20 | 4 + 4 | ramdisk size, address | gzip newc, `0x1000000` |
| 24, 28 | 4 + 4 | second size, address | 0 |
| 32, 36, 40, 44 | 4 each | tags address, page size, header version, OS version | `0x100`, 4096, 2 |
| 48 | 16 | name | empty |
| 64 | 512 | command line, NUL-terminated | 335 bytes |
| 576 | 32 | boot ID | SHA-1, then 12 zero bytes |
| 608 | 1024 | extra command line | empty |
| 1632, 1636 | 4 + 8 | recovery DTBO size, offset | 0 |
| 1644 | 4 | header size | 1660 |
| 1648, 1652 | 4 + 8 | DTB size, address | three concatenated DTBs, `0x1f00000` |

Kernel, ramdisk, second, recovery DTBO and DTB follow in that order, each padded to a page.

**Boot ID:** SHA-1 over each section followed by its size as 32-bit little-endian, for all five sections,
including the empty ones.

**The command line holds 511 bytes, not 1,088.** `src/fork.md` and the legacy packer treat offsets 64 to
1152 as one field, but the boot ID sits in the middle. A longer line would be cut and overwritten. The
current ones have 386 bytes. The tool refuses more than 511, and does not use the extra field because it is
unknown whether this bootloader reads it.

**Command line guard:** duplicate keys and keys that the bootloader sets are rejected, such as
`androidboot.verifiedbootstate`, `androidboot.vbmeta.*` and `androidboot.veritymode`. HZOS reports the real
state of an unlocked device.

### AVB

Directly after the last section comes an 896-byte `AVB0` structure, unsigned (algorithm 0), with a hash
descriptor for partition `boot` and three properties. The last 64 bytes of the file are the `AVBf` footer.
AVB fields are big-endian.

When any section changes, `bootimg.py` updates:

1. the size in the header, and the boot ID,
2. `image_size` in the hash descriptor,
3. the digest: SHA-256 over the salt and everything before the `AVB0` structure,
4. both sizes and the offset in the footer.

Salt, properties and rollback index stay as they are. Images with a signed structure are refused. The tool
reproduces the stock image bit for bit, and v130 as well. This keeps the image consistent. It does not make
it pass as Meta's, and it is only accepted because the bootloader is unlocked.

### DTB and DTBO

ABL picks one of the three base DTBs by SoC revision and applies the overlay for the board from the `dtbo`
partition (8 MiB, six overlays, matched by board ID). A temporary boot always uses the stock
partition. Therefore:

- Device tree changes for a temporary boot go into the base DTBs.
- Base DTBs need `__symbols__` for the overlays to apply. `bootimg.py` checks this, and that no SoC revision
  of the template is lost.
- `dtbo.img` is built for the full Android build only.

## Test plan

For a later session that the user has approved, run by the one agent that owns USB.

**Never:** `fastboot flash`, `erase` or `set_active`, anything on slot `b`, writes to `misc`, `dtbo` or
`vbmeta`, relocking. Every image below is started with `fastboot boot` and is gone after a reboot.

**Before the first boot:**

- The installed build is `52371960014100150`. Otherwise get matching templates first.
- `bootimg.py verify` passes for the image, and its `.json` file is kept with the results.
- `quest2-boot-bcbfix4.img` is at hand and known to start. The battery is above 50 %.
- DSU is only enabled one-shot (`gsi_tool enable -s`), and only for the steps that say so.

One change per step. Go on only after a result as expected.

| # | Image | DSU | Expected |
|---:|---|---|---|
| 1 | Stock image, unmodified | off | Stock system. Proves the method. |
| 2 | `gsi`, `--set enabled=0` | off | Stock system, log has `reason=disabled` |
| 3 | `gsi` | off | Stock system, log has `reason=root_not_listed` |
| 4 | `gsi` | one-shot | Like v130: `result=applied`, `failed=0`, boot completes |
| 5 | `gsi`, `sensors=shim tracking=1` | one-shot | Like v134: tracking service stays up |
| 6 | Own kernel, `--stock-config`, stock ramdisk | off | Stock system with Wi-Fi, audio, display and tracking |
| 7 | Own kernel with `hzos.config`, stock ramdisk | off | Same |
| 8 | Own kernel, `gsi` | one-shot | Like step 4 |
| 9 | `hzos` with an HZOS system image | one-shot | First HZOS boot |

- Steps 6 and 7 need `check_modules.py` to pass first. Build their image with `bootimg.py repack --kernel`.
  The DTBs of the template can stay, because the built ones are identical.
- `fastboot boot` often reports `Too many links` although the image started. Wait 120 seconds before anything
  else, and do not repeat the command in a loop.
- Save `dmesg` and `/dev/hzos/status` after every step. After a failed one, look for
  `/sys/fs/pstore/console-ramoops-0` on the next stock boot. Check in step 2 whether that works at all.
- If a boot hangs, hold the power button. The headset returns to the stock boot image. If it ends up in
  recovery, boot `quest2-boot-bcbfix4.img`.
- Leave `deadman_sec` at 0 unless the system image contains `hzos-boot-ok.rc`.

## Open points

- Step 7 (built `hzos.config` kernel, stock ramdisk, DSU off, stock system) booted successfully on
  2026-12-30: `/proc/version` shows HZOS-built Linux 4.19.325-cip132-st16-g023a62479ec4, bc=1,
  Wi-Fi/sensors/audio/display up, stock HomeActivity focused. Steps 6, 8 and 9 are still pending.
- The `ptrace` handoff worked in Linux 6.18 namespaces, not yet with a real PID 1 on 4.19. Step 4 tests it.
- The overlay requires permissive SELinux. Moving to enforcing means carrying the changes in HZOS partitions.
- The patched vendor SELinux files were made for the LineageOS GSI. An HZOS image with a different platform
  policy may need its own set.
- `data=plain` has not been tried. Without it, an HZOS image has to handle the encryption settings of the
  stock fstab on the DSU data partition.
