#!/usr/bin/env python3
"""Byte-exact Android Boot Image v2 kernel swapper.

Preserves stock ramdisk (including Magisk/root), recovery DTBO, and DTB.
Only intended for generating RAM-bootable test images (`fastboot boot`),
NEVER for permanent flashing (`fastboot flash boot`).
"""
import hashlib
import struct
import sys

PAGE_SIZE = 4096


def align_up(n: int, align: int = PAGE_SIZE) -> int:
    return ((n + align - 1) // align) * align


def parse_v2(data: bytes) -> dict:
    if len(data) < PAGE_SIZE or data[:8] != b"ANDROID!":
        raise ValueError("Input file is not a valid ANDROID! boot image")
    (
        kernel_size,
        _kernel_addr,
        ramdisk_size,
        _ramdisk_addr,
        second_size,
        _second_addr,
        _tags_addr,
        page_size,
        header_version,
        _os_version,
    ) = struct.unpack_from("<10I", data, 8)
    if header_version != 2:
        raise ValueError(
            f"Unsupported boot image header_version={header_version} (expected 2). "
            "Do NOT attempt to repack — stop here."
        )
    if page_size != PAGE_SIZE:
        raise ValueError(
            f"Unsupported page_size={page_size} (expected {PAGE_SIZE}). "
            "Do NOT attempt to repack — stop here."
        )
    rec_size, _rec_off, _hdr_size = struct.unpack_from("<IQI", data, 1632)
    dtb_size, _dtb_addr = struct.unpack_from("<IQ", data, 1648)
    off = page_size
    kernel = data[off : off + kernel_size]
    off += align_up(kernel_size)
    ramdisk = data[off : off + ramdisk_size]
    off += align_up(ramdisk_size)
    second = data[off : off + second_size]
    off += align_up(second_size)
    rec = data[off : off + rec_size]
    off += align_up(rec_size)
    dtb = data[off : off + dtb_size]
    return {
        "header": bytearray(data[:page_size]),
        "kernel": kernel,
        "ramdisk": ramdisk,
        "second": second,
        "rec": rec,
        "dtb": dtb,
        "header_end": off + align_up(dtb_size),
    }


def build_v2(parts: dict, new_kernel: bytes, total_size: int = 0) -> bytes:
    hdr = bytearray(parts["header"])
    ramdisk = parts["ramdisk"]
    second = parts["second"]
    rec = parts["rec"]
    dtb = parts["dtb"]

    struct.pack_into("<I", hdr, 8, len(new_kernel))
    # Update SHA-1 boot id (offset 576, 32 bytes; first 20 bytes = SHA-1)
    h = hashlib.sha1()
    for blob in (new_kernel, ramdisk, second, rec, dtb):
        h.update(blob)
        h.update(struct.pack("<I", len(blob)))
    hdr[576 : 576 + 32] = h.digest() + b"\x00" * 12

    out = bytearray()
    out += hdr
    for blob in (new_kernel, ramdisk, second, rec, dtb):
        if not blob:
            continue
        out += blob
        pad = align_up(len(blob)) - len(blob)
        out += b"\x00" * pad
    if total_size and len(out) < total_size:
        out += b"\x00" * (total_size - len(out))
    return bytes(out)


def main() -> None:
    if len(sys.argv) < 2:
        print("Usage: repack_boot_v2.py --verify <stock_boot.img>")
        print("       repack_boot_v2.py <stock_boot.img> <new_Image.gz> <out_boot.img>")
        sys.exit(1)

    if sys.argv[1] == "--verify":
        if len(sys.argv) != 3:
            print("Usage: repack_boot_v2.py --verify <stock_boot.img>")
            sys.exit(1)
        with open(sys.argv[2], "rb") as f:
            raw = f.read()
        parts = parse_v2(raw)
        rebuilt = build_v2(parts, parts["kernel"], len(raw))
        same_body = rebuilt[: parts["header_end"]] == raw[: parts["header_end"]]
        same_hdr_except_id = (
            rebuilt[:576] == raw[:576] and rebuilt[608:PAGE_SIZE] == raw[608:PAGE_SIZE]
        )
        tail_nonzero = any(b != 0 for b in raw[parts["header_end"] :])
        print(f"kernel={len(parts['kernel'])} ramdisk={len(parts['ramdisk'])} dtb={len(parts['dtb'])}")
        print(f"stock_id={raw[576:596].hex()} rebuilt_id={rebuilt[576:596].hex()}")
        print(f"hdr_match_except_id={same_hdr_except_id} exact_match={same_body} tail_nonzero={tail_nonzero}")
        if not same_hdr_except_id:
            sys.exit(2)
        return

    if len(sys.argv) != 4:
        print("Usage: repack_boot_v2.py <stock_boot.img> <new_Image.gz> <out_boot.img>")
        sys.exit(1)

    with open(sys.argv[1], "rb") as f:
        stock_raw = f.read()
    with open(sys.argv[2], "rb") as f:
        new_kernel = f.read()
    if new_kernel[:2] != b"\x1f\x8b":
        raise ValueError("new_kernel must be a gzip-compressed Image.gz")

    parts = parse_v2(stock_raw)
    rebuilt = build_v2(parts, new_kernel, 0)
    with open(sys.argv[3], "wb") as f:
        f.write(rebuilt)
    print(
        f"Wrote {sys.argv[3]} ({len(rebuilt)} bytes): "
        f"kernel={len(new_kernel)}, ramdisk={len(parts['ramdisk'])}, dtb={len(parts['dtb'])}"
    )
    print("SAFETY REMINDER: Boot strictly in RAM with 'fastboot boot <out_boot.img>' (never 'fastboot flash').")


if __name__ == "__main__":
    main()
