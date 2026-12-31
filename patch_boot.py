#!/usr/bin/env python3
"""
Reproducibly patch Xiaomi Mi Pad 1 (mocha) LineageOS 18.1 (20260927-UNOFFICIAL-MOCHA_DEVS)
boot.img for units with:
  1. Atmel mxt1066t touchscreen firmware 1.1.AA (Config CRC 0x207D19, 37 objects)
  2. Sony IMX179 rear camera reporting Chip ID 0x2179

Usage:
  python3 patch_boot.py lineage-18.1-20260927-UNOFFICIAL-MOCHA_DEVS.zip boot-camtouchfix.img
  # or pass boot.img directly:
  python3 patch_boot.py boot.img boot-camtouchfix.img
"""

import hashlib
import lzma
import os
import struct
import sys
import zipfile


LZMA_OFFSET = 0x2438
OLD_TOUCH_CRC = b"416E4F"
NEW_TOUCH_CRC = b"207D19"

# ARMv7 MOVW instructions inside imx179 chip ID check (drivers/media/platform/tegra/imx179.c)
PATCH_IMX_CMP_OFF = 0x6F9768
PATCH_IMX_CMP_OLD = 0xE3083179  # MOVW r3, #0x8179
PATCH_IMX_CMP_NEW = 0xE3023179  # MOVW r3, #0x2179

PATCH_IMX_LOG_OFF = 0x6F9750
PATCH_IMX_LOG_OLD = 0xE3082179  # MOVW r2, #0x8179
PATCH_IMX_LOG_NEW = 0xE3022179  # MOVW r2, #0x2179


def load_boot_img(path: str) -> bytearray:
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path, "r") as z:
            return bytearray(z.read("boot.img"))
    with open(path, "rb") as f:
        return bytearray(f.read())


def patch_boot(src: str, dst: str) -> None:
    boot = load_boot_img(src)
    if boot[:8] != b"ANDROID!":
        raise ValueError("Input is not a valid Android boot.img")

    ksz, kaddr, rsz, raddr, ssz, saddr, tags, ps = struct.unpack("<8I", boot[8:40])
    k = bytes(boot[ps : ps + ksz])

    dec = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE)
    raw = bytearray(dec.decompress(k[LZMA_OFFSET:]))
    tail = dec.unused_data
    orig_lzma_len = len(k) - LZMA_OFFSET - len(tail)

    # Patch 1: mxt1066t_config.fw CRC (avoids parsing 1.2.AA config onto 1.1.AA chip)
    if raw.count(OLD_TOUCH_CRC) != 1:
        raise ValueError(f"Expected 1 occurrence of {OLD_TOUCH_CRC!r}, found {raw.count(OLD_TOUCH_CRC)}")
    idx = raw.find(OLD_TOUCH_CRC)
    raw[idx : idx + 6] = NEW_TOUCH_CRC
    print(f"[1/2] mxt1066t CRC patch at 0x{idx:x}: {OLD_TOUCH_CRC.decode()} -> {NEW_TOUCH_CRC.decode()}")

    # Patch 2: imx179 chip ID check (accepts 0x2179 in addition to 0x0179/0x8179 via UBFX mask)
    cmp_word = struct.unpack_from("<I", raw, PATCH_IMX_CMP_OFF)[0]
    if cmp_word != PATCH_IMX_CMP_OLD:
        raise ValueError(f"Unexpected instruction at 0x{PATCH_IMX_CMP_OFF:x}: 0x{cmp_word:08x}")
    struct.pack_into("<I", raw, PATCH_IMX_CMP_OFF, PATCH_IMX_CMP_NEW)

    log_word = struct.unpack_from("<I", raw, PATCH_IMX_LOG_OFF)[0]
    if log_word != PATCH_IMX_LOG_OLD:
        raise ValueError(f"Unexpected instruction at 0x{PATCH_IMX_LOG_OFF:x}: 0x{log_word:08x}")
    struct.pack_into("<I", raw, PATCH_IMX_LOG_OFF, PATCH_IMX_LOG_NEW)
    print(f"[2/2] imx179 chip ID patch at 0x{PATCH_IMX_CMP_OFF:x} & 0x{PATCH_IMX_LOG_OFF:x}: 0x8179 -> 0x2179")

    # Recompress using the original LZMA1 parameters
    orig_props = k[LZMA_OFFSET]
    orig_dict = struct.unpack("<I", k[LZMA_OFFSET + 1 : LZMA_OFFSET + 5])[0]
    pb = orig_props // 45
    rem = orig_props % 45
    lp = rem // 9
    lc = rem % 9

    filters = [{
        "id": lzma.FILTER_LZMA1,
        "dict_size": orig_dict,
        "lc": lc,
        "lp": lp,
        "pb": pb,
        "preset": 9 | lzma.PRESET_EXTREME,
    }]
    new_lzma = bytearray(lzma.compress(bytes(raw), format=lzma.FORMAT_ALONE, filters=filters))
    if len(new_lzma) > orig_lzma_len:
        raise RuntimeError(f"Recompressed LZMA ({len(new_lzma)}) exceeds original slot ({orig_lzma_len})")

    hdr_uncomp = struct.unpack("<Q", k[LZMA_OFFSET + 5 : LZMA_OFFSET + 13])[0]
    if hdr_uncomp != 0xFFFFFFFFFFFFFFFF:
        new_lzma[5:13] = struct.pack("<Q", hdr_uncomp)

    padded = bytes(new_lzma) + b"\x00" * (orig_lzma_len - len(new_lzma))
    new_k = k[:LZMA_OFFSET] + padded + tail

    # Round-trip verification
    verify = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE).decompress(new_k[LZMA_OFFSET:])
    if verify != bytes(raw):
        raise RuntimeError("Round-trip decompression verification failed")

    # Rebuild boot.img preserving exact layout and updating SHA-1 id
    new_boot = bytearray(boot)
    new_boot[ps : ps + ksz] = new_k
    roff = ps + ((ksz + ps - 1) // ps) * ps
    rd = bytes(boot[roff : roff + rsz])
    sha = hashlib.sha1()
    sha.update(new_k)
    sha.update(struct.pack("<I", len(new_k)))
    sha.update(rd)
    sha.update(struct.pack("<I", len(rd)))
    sha.update(b"")
    sha.update(struct.pack("<I", 0))
    new_boot[576:608] = sha.digest() + b"\x00" * 12

    os.makedirs(os.path.dirname(os.path.abspath(dst)), exist_ok=True)
    with open(dst, "wb") as f:
        f.write(new_boot)

    print(f"Delta: {len(new_lzma) - orig_lzma_len} bytes | Wrote {dst} ({len(new_boot)} bytes)")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print(f"Usage: {sys.argv[0]} <input.zip|boot.img> <output-boot.img>")
        sys.exit(1)
    patch_boot(sys.argv[1], sys.argv[2])
