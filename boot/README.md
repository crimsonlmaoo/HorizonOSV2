# Boot images

Offline tools for Quest 2 boot images. Nothing here talks to a device. The format, the boot chain and the
test plan are in [docs/KERNEL_BOOT.md](../docs/KERNEL_BOOT.md).

| Path | Purpose |
|---|---|
| `assemble.py` | Stock image + shim + profile, and optionally a new kernel → temporary boot image |
| `bootimg.py` | `info`, `verify`, `ls`, `cat`, `unpack`, `repack` |
| `dtbo.py` | `info`, `unpack`, `build` for DTBO images |
| `init/` | The [boot shim](init/README.md) |
| `profiles/` | `gsi` (LineageOS GSI, legacy behaviour) and `hzos` (HZOS DSU image) |

```powershell
$stock = 'H:\Quest2Android\work\stock-boot-original-backup.img'
$donor = 'H:\Quest2Android\artifacts\quest2android-diagnostic-v134.img'
python -u -X utf8 boot\assemble.py --profile gsi --template $stock --donor $donor
python -u -X utf8 boot\assemble.py --profile gsi --template $stock --donor $donor `
    --set sensors=shim --set tracking=1 --out artifacts\boot\hzos-boot-gsi-tracking.img
python -u -X utf8 boot\bootimg.py verify artifacts\boot\hzos-boot-gsi.img
```

Images go to `artifacts\boot`, next to a `.json` file with the hash of every input. They contain Meta's
kernel and init and must not be committed.

The template has to be the stock image of the build that is installed on the headset, because kernel and
vendor modules belong together. `H:\Quest2_Research\backups\boot_a.img` is an older build (security patch
2026-06-01, not 2026-10-05).

## Tests

```powershell
python -u -X utf8 -m unittest discover -s boot\tests
```

Set `HZOS_STOCK_BOOT` and `HZOS_STOCK_DTBO` to local dumps to also check that both formats are reproduced
bit for bit.
