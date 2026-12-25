"""Unit tests for patches/surya/repack_boot_v2.py."""
import gzip
import hashlib
import os
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(SCRIPT_DIR))

import repack_boot_v2 as rb  # noqa: E402


def make_synthetic_boot_v2(
    kernel: bytes,
    ramdisk: bytes = b"RAMDISK_DATA",
    second: bytes = b"",
    rec: bytes = b"REC_DTBO",
    dtb: bytes = b"DTB_BLOB",
    header_version: int = 2,
    page_size: int = 4096,
    trailing_size: int = 0,
) -> bytes:
    """Build a synthetic Android Boot Image v2 for unit testing."""
    hdr = bytearray(page_size)
    hdr[:8] = b"ANDROID!"
    struct.pack_into(
        "<10I",
        hdr,
        8,
        len(kernel),
        0x00008000,
        len(ramdisk),
        0x01000000,
        len(second),
        0x00F00000,
        0x00000100,
        page_size,
        header_version,
        0x1E000000,
    )
    struct.pack_into("<IQI", hdr, 1632, len(rec), 0, 1660)
    struct.pack_into("<IQ", hdr, 1648, len(dtb), 0x01F00000)

    h = hashlib.sha1()
    for blob in (kernel, ramdisk, second, rec, dtb):
        h.update(blob)
        h.update(struct.pack("<I", len(blob)))
    hdr[576 : 576 + 32] = h.digest() + b"\x00" * 12

    out = bytearray(hdr)
    for blob in (kernel, ramdisk, second, rec, dtb):
        if blob:
            out += blob
            pad = rb.align_up(len(blob), page_size) - len(blob)
            out += b"\x00" * pad
    if trailing_size:
        out += b"\x00" * trailing_size
    return bytes(out)


class RepackBootV2Tests(unittest.TestCase):
    def test_align_up_page_boundaries(self) -> None:
        self.assertEqual(rb.align_up(0), 0)
        self.assertEqual(rb.align_up(1), 4096)
        self.assertEqual(rb.align_up(4095), 4096)
        self.assertEqual(rb.align_up(4096), 4096)
        self.assertEqual(rb.align_up(4097), 8192)
        self.assertEqual(rb.align_up(8192), 8192)

    def test_parse_and_rebuild_v2_is_byte_exact(self) -> None:
        kernel = gzip.compress(b"KERNEL_V1" * 600)
        ramdisk = b"MAGISK_RAMDISK" * 50
        rec = b"RECOVERY_DTBO" * 20
        dtb = b"DEVICE_TREE" * 30
        raw = make_synthetic_boot_v2(kernel, ramdisk, b"", rec, dtb, trailing_size=8192)

        parts = rb.parse_v2(raw)
        self.assertEqual(parts["kernel"], kernel)
        self.assertEqual(parts["ramdisk"], ramdisk)
        self.assertEqual(parts["second"], b"")
        self.assertEqual(parts["rec"], rec)
        self.assertEqual(parts["dtb"], dtb)

        rebuilt = rb.build_v2(parts, kernel, len(raw))
        self.assertEqual(rebuilt, raw)

    def test_parse_v2_rejects_bad_magic_and_short_input(self) -> None:
        with self.assertRaises(ValueError):
            rb.parse_v2(b"NOTIMG" + b"\x00" * 5000)
        with self.assertRaises(ValueError):
            rb.parse_v2(b"ANDROID!" + b"\x00" * 100)

    def test_parse_v2_rejects_unsupported_header_version(self) -> None:
        for bad_ver in (0, 1, 3, 4):
            raw = make_synthetic_boot_v2(b"\x1f\x8b" + b"\x00" * 100, header_version=bad_ver)
            with self.assertRaises(ValueError):
                rb.parse_v2(raw)

    def test_parse_v2_rejects_unsupported_page_size(self) -> None:
        for bad_ps in (2048, 8192):
            raw = make_synthetic_boot_v2(b"\x1f\x8b" + b"\x00" * 100, page_size=bad_ps)
            with self.assertRaises(ValueError):
                rb.parse_v2(raw)

    def test_build_v2_swaps_kernel_and_preserves_other_sections(self) -> None:
        old_kernel = gzip.compress(b"OLD_KERNEL" * 200)
        new_kernel = gzip.compress(b"NEW_AWDL_KERNEL" * 500)
        ramdisk = b"KEEP_ME_RAMDISK"
        rec = b"KEEP_ME_REC"
        dtb = b"KEEP_ME_DTB"
        raw = make_synthetic_boot_v2(old_kernel, ramdisk, b"", rec, dtb)

        parts = rb.parse_v2(raw)
        repacked = rb.build_v2(parts, new_kernel, 0)
        reparsed = rb.parse_v2(repacked)

        self.assertEqual(reparsed["kernel"], new_kernel)
        self.assertEqual(reparsed["ramdisk"], ramdisk)
        self.assertEqual(reparsed["rec"], rec)
        self.assertEqual(reparsed["dtb"], dtb)
        self.assertEqual(len(repacked) % rb.PAGE_SIZE, 0)
        # Boot ID SHA-1 must change when kernel changes
        self.assertNotEqual(raw[576:596], repacked[576:596])

    def test_cli_verify_and_repack(self) -> None:
        script = str(SCRIPT_DIR / "repack_boot_v2.py")
        old_kernel = gzip.compress(b"OLD" * 400)
        new_kernel = gzip.compress(b"NEW" * 600)

        with tempfile.TemporaryDirectory() as tmp:
            stock = os.path.join(tmp, "stock_boot.img")
            img_gz = os.path.join(tmp, "Image.gz")
            out_img = os.path.join(tmp, "out_boot.img")
            bad_gz = os.path.join(tmp, "bad.bin")

            with open(stock, "wb") as f:
                f.write(make_synthetic_boot_v2(old_kernel))
            with open(img_gz, "wb") as f:
                f.write(new_kernel)
            with open(bad_gz, "wb") as f:
                f.write(b"NOT_GZIP")

            v = subprocess.run([sys.executable, script, "--verify", stock], capture_output=True, text=True)
            self.assertEqual(v.returncode, 0, v.stderr)
            self.assertIn("exact_match=True", v.stdout)

            r = subprocess.run([sys.executable, script, stock, img_gz, out_img], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertTrue(os.path.exists(out_img))
            self.assertEqual(rb.parse_v2(Path(out_img).read_bytes())["kernel"], new_kernel)

            # Non-gzip kernel must fail
            bad = subprocess.run([sys.executable, script, stock, bad_gz, out_img], capture_output=True, text=True)
            self.assertNotEqual(bad.returncode, 0)


if __name__ == "__main__":
    unittest.main()
