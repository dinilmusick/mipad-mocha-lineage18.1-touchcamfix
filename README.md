# Xiaomi Mi Pad 1 (`mocha`) — LineageOS 18.1 (Touch + Camera Fixed)

Patched **LineageOS 18.1 (Android 11)** build for the **Xiaomi Mi Pad 1 (`mocha`, NVIDIA Tegra K1 / 2 GB RAM)**, built on top of `lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS.zip` (all credit to **MOCHA DEVS**: `Dargons10`, `JoseBMX`, `APPLE`, `Rrex`).

## Why this exists
On `mocha` hardware revisions shipping with **Atmel `mxt1066t` firmware `1.1.AA` (Config CRC `0x207D19`)** and **Sony IMX179 rear camera Chip ID `0x2179`**, the stock `20260927` kernel fails to probe both:

1. **Touchscreen dead (`atmel_mxt_ts: probe of 3-004a failed with error -22`)**
   - The kernel embeds `mxt1066t_config.fw` meant for firmware `1.2.AA` (41 objects, CRC `0x416E4F`).
   - On `1.1.AA` (37 objects, CRC `0x207D19`), the driver sees the CRC mismatch, discards 24 bytes from `T25`, desyncs parsing (`Invalid object type T0`), and aborts probe.
   - **Fix (`0xae6287`):** change `416E4F` → `207D19` (6 ASCII bytes) inside the embedded config header so the driver logs `Config CRC 0x207D19: OK` and keeps the chip's existing working `1.1.AA` config untouched.

2. **Rear camera shows checkered TPG pattern and crashes (`imx179: Chip ID: 0x2179 (expected 0x8179 or 0x0179)`)**
   - The kernel rejects Chip ID `0x2179`, returns `-19`, powers off the sensor, and falls back to the Test Pattern Generator (`TPG`).
   - **Fix (`0x6f9768` & `0x6f9750`):** change `MOVW r3, #0x8179` (`0xe3083179`) → `MOVW r3, #0x2179` (`0xe3023179`) (and update the log string constant). Because the fallback check uses `UBFX r2, r4, #0, #15` against `0x0179`, this accepts `0x2179`, `0x0179`, **and** `0x8179`.

Both patches are reproducible from the upstream ROM with [patch_boot.py](patch_boot.py).

## Verified working on real hardware (`mocha`, 16 GB)
- Android 11 (SDK 30), `18.1-20260927-UNOFFICIAL-mocha`, all 4 Tegra K1 CPU cores online (no Shield/TOS blob flash needed)
- **Touchscreen:** `atmel-maxtouch` (`Config CRC 0x207D19: OK`, multi-touch, `1536×2048`)
- **Rear camera (`imx179`):** `Chip ID verified (0x2179) - sensor ready`, streams `1280×720` cleanly
- **Front camera (`ov5693`):** streams cleanly (logs a non-fatal `-121` warning on `chip_id` read)
- **Wi-Fi, storage, battery/charging, and cold reboots**
- **Modern browsers (32-bit `armeabi-v7a`, Android 10+):**
  - **Cromite v153** (`arm_ChromePublic.apk`) — fast Chromium engine with built-in ad blocking
  - **Firefox 162.0.2** (`fenix-162.0.2.multi.android-armeabi-v7a.apk`) — supports uBlock Origin
  - **F-Droid** (`F-Droid.apk`)

## Release assets
- `lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS-touchcamfix.zip` — full flashable ROM zip with patched `boot.img` swapped in *(disable Zip Signature Verification in TWRP since `boot.img` was replaced)*
- `boot-camtouchfix.img` — standalone patched `boot.img` if you already have `lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS.zip` installed
- `twrp-3.4.0-0-mocha.img` — official TWRP 3.4.0-0 for stock-TOS `mocha`
- `repartition.sh` + static ARM `parted` — from [`Dargons10/Repartition-mocha`](https://github.com/Dargons10/Repartition-mocha) (expands `/system` to ~3 GB)
- `SHA256SUMS.txt` — checksums for every asset

## Installation guide (from stock MIUI KitKat)
> **Warning:** Repartitioning wipes `/system`, `/cache`, and `/data`. Charge the tablet above **50%** (ideally 100%) first.

### 1. Flash TWRP 3.4.0-0
Boot into Fastboot (`Power + Volume Down`), then:
```bash
fastboot flash recovery twrp-3.4.0-0-mocha.img
fastboot boot twrp-3.4.0-0-mocha.img
```

### 2. Repartition eMMC so `/system` (`APP`) is ~3 GB (16 GB model, 1 MiB-aligned)
Partitions 1–25 (boot chain) are untouched.
```bash
adb push parted /tmp/parted
adb shell 'chmod 0755 /tmp/parted'
adb shell '
  set -e
  for m in /sdcard /data /cache /system; do umount -l "$m" 2>/dev/null || true; done
  for n in 29 28 27 26; do umount -l /dev/block/mmcblk0p$n 2>/dev/null || true; done
  sync
  for n in 29 28 27 26; do /tmp/parted -s /dev/block/mmcblk0 rm $n; done
  /tmp/parted -s /dev/block/mmcblk0 unit s mkpart ext4 524288s 6553599s
  /tmp/parted -s /dev/block/mmcblk0 unit s mkpart ext4 6553600s 6563839s
  /tmp/parted -s /dev/block/mmcblk0 unit s mkpart ext4 6563840s 7350271s
  /tmp/parted -s /dev/block/mmcblk0 unit s mkpart ext4 7350272s 30773247s
  /tmp/parted -s /dev/block/mmcblk0 name 26 APP
  /tmp/parted -s /dev/block/mmcblk0 name 27 AP1
  /tmp/parted -s /dev/block/mmcblk0 name 28 CAC
  /tmp/parted -s /dev/block/mmcblk0 name 29 UDA
  for n in 26 27 28 29; do /tmp/parted -s /dev/block/mmcblk0 set $n msftdata on 2>/dev/null || true; done
  sync
'
adb reboot recovery
```
*(For 64 GB models, use [`Dargons10/Repartition-mocha`](https://github.com/Dargons10/Repartition-mocha) `repartition.sh` instead so `UDA` expands automatically.)*

### 3. Format & flash ROM
```bash
adb shell '
  set -e
  for n in 26 27 28 29; do make_ext4fs /dev/block/mmcblk0p$n; done
  mkdir -p /data /cache
  mount -t ext4 /dev/block/mmcblk0p29 /data
  mount -t ext4 /dev/block/mmcblk0p28 /cache
'
adb push lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS-touchcamfix.zip /data/rom.zip
adb shell 'twrp install /data/rom.zip && rm -f /data/rom.zip && rm -rf /cache/* /data/dalvik-cache/*'
adb reboot system
```
If you already flashed the unpatched `20260927` ROM, you only need:
```bash
adb reboot bootloader
fastboot flash boot boot-camtouchfix.img
fastboot reboot
```

### 4. Recommended post-install setup
- **Skip GApps** for best responsiveness on 2 GB RAM; install **Cromite (`arm_ChromePublic.apk`)**, **Firefox (`armeabi-v7a`)**, and **F-Droid** via `adb install`.
- **Do NOT disable “Disable HW Overlays”** if you open Developer Options (turning it off causes a reboot on this build).
- **If your unit's capacitive bottom buttons don't respond**, enable the on-screen 3-button navbar:
  ```bash
  adb shell 'settings --lineage put system force_show_navbar 1'
  ```

## Reproducing the patch from source
```bash
python3 patch_boot.py lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS.zip boot-camtouchfix.img
```

## Custom Retro Fantasy Forest Visuals (One-Command Setup)
Run `./apply-visuals.sh` after flashing the ROM to apply the full custom visual setup automatically:

- **`ForestHome.apk`** (source in `visuals/foresthome/`): ultra-lightweight custom launcher built around the dark-tinted enchanted forest wallpaper:
  - **Razor-thin `24dp` bottom bar** (Home screen only; disappears automatically inside apps) with **pure white monochromatic vector icons only** (no text, no color): **Menu (`3×3` grid / `X`) on the extreme left**, empty center, and **Notifications Bell (with dot indicator) → Wi-Fi → charging bolt → Battery on the right**.
  - **Clean Home screen & full rotation:** supports both **portrait (`6×8`)** and **landscape (`8×6`)** (`fullUser` + `onConfigurationChanged`), preserving saved layout coordinates and dynamically re-centering the App Menu (`4` cols in portrait, `7×2` in landscape) with **system gesture exclusion** on the bottom-bar icon corners so edge-back swipes never swallow taps.
  - **Drag apps to Home:** long-press any app in the menu and drag it directly onto any cell of the Home grid; long-press a Home app to move it or drag to the top **Remove** pill.
  - **Widgets support:** long-press empty Home space → **Add Widget** to open the dark-tinted built-in widget picker (`AppWidgetHost`). Long-press & hold any placed widget to drag or drop on the top **Remove** trash pill (quick hold-and-release opens resize controls; quick tap opens the widget).
  - **Firefox / NewPipe compatibility:** disables Android Picture-in-Picture on Firefox (`appops set org.mozilla.firefox PICTURE_IN_PICTURE ignore`) so Firefox never shrinks into a floating box or collides with NewPipe playback.
  - **Phantom capacitive button fix:** comments out `key 102` (`HOME`), `key 139` (`APP_SWITCH`), and `key 158` (`BACK`) in `/system/usr/keylayout/atmel-maxtouch.kl` (backup at `.orig`) so faulty capacitive flex hardware cannot randomly fire Recents/Home/Back while resting — touchscreen and swipe gestures stay 100% active.
- **`NoStatusBar.apk`** (source in `visuals/nostatusbar/`): native 8 KB `0dp` RRO overlay hiding the top OS status bar completely (true game-like edge-to-edge fullscreen). Swipe down from the top edge anytime for clock, Wi-Fi, battery, Quick Settings, and notifications.
- **Full swipe gestures** (`com.android.internal.systemui.navbar.gestural` + `nohint`, no bottom pill).
- **Theme overlays:** pure dark/black base, forest emerald green accent, square retro tiles, Victor sharp geometric icon pack, Noto Serif font, `0.5x` animations.
- **Wallpaper:** `visuals/enchanted_forest_wallpaper.png` (1536×2048 16-bit/32-bit retro RPG pixel-art forest).
- **Recommended apps (32-bit `armeabi-v7a`):** **Firefox** (default — smooth rendering, toolbar auto-hides on scroll, install uBlock Origin), **NewPipe** (ad-free YouTube, no Play Services), **F-Droid**.

```bash
./apply-visuals.sh
```

## Credits
- **LineageOS 18.1 for Mi Pad 1 (`mocha`):** MOCHA DEVS (`Dargons10`, `JoseBMX`, `APPLE`, `Rrex`)
- **Repartition tool:** [`Dargons10/Repartition-mocha`](https://github.com/Dargons10/Repartition-mocha)
- **TWRP 3.4.0-0:** Team Win Recovery Project
- **Touch (`1.1.AA`) & Camera (`0x2179`) binary kernel patch:** this repo
