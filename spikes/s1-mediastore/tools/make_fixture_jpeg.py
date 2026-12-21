#!/usr/bin/env python3
"""S1 spike fixture üretici (Pillow gerektirmez).

GPS + DateTimeOriginal EXIF'i gömülü, geçerli bir 1x1 baseline JPEG üretir.
Gerçek kamera çözünürlüğünde değildir; amaç EXIF/MediaStore davranışını sınamaktır.
Gerçek boyutlu örnek için cihaz kamerasıyla çekilen JPEG/HEIC de kullanılmalıdır
(bkz. docs/spikes/mediastore.md §4).

Kullanım:
  python3 make_fixture_jpeg.py --out fixtures --gps 41.0082,28.9784 \
      --datetime "2024:05:17 14:23:45" --name s1_gps.jpg
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import pathlib
import struct
import sys

# Geçerli, EXIF'siz 1x1 gri JPEG (SOI..EOI dahil).
TINY_JPEG_B64 = (
    "/9j/4AAQSkZJRgABAQEAYABgAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0a"
    "HBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAAAAAAAA"
    "AAAAAAAAAAAACf/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AVN//2Q=="
)


def _rational(num: int, den: int) -> bytes:
    if den == 0:
        raise ValueError("denominator 0")
    return struct.pack("<II", num, den)


def _dms(value: float) -> list[tuple[int, int]]:
    value = abs(value)
    deg = int(value)
    rem = (value - deg) * 60.0
    minutes = int(rem)
    seconds = (rem - minutes) * 60.0
    return [
        (deg, 1),
        (minutes, 1),
        (int(round(seconds * 1_000_000)), 1_000_000),
    ]


def build_exif_app1(lat: float, lon: float, datetime_original: str) -> bytes:
    """APP1 segment içeriği (marker hariç payload) üretir."""
    date_str = datetime_original.encode("ascii") + b"\x00"
    if len(date_str) != 20:
        raise ValueError("datetime 'YYYY:MM:DD HH:MM:SS' biçiminde 19 karakter olmalı")

    lat_ref = b"N\x00" if lat >= 0 else b"S\x00"
    lon_ref = b"E\x00" if lon >= 0 else b"W\x00"

    lat_rationals = b"".join(_rational(n, d) for n, d in _dms(lat))
    lon_rationals = b"".join(_rational(n, d) for n, d in _dms(lon))

    # TIFF header 8 bayt; IFD'ler art arda, veri alanı en sonda.
    ifd0_offset = 8
    exif_ifd_offset = ifd0_offset + 2 + 3 * 12 + 4          # 50
    gps_ifd_offset = exif_ifd_offset + 2 + 2 * 12 + 4        # 80
    data_offset = gps_ifd_offset + 2 + 5 * 12 + 4            # 146

    dt1_offset = data_offset
    dt2_offset = dt1_offset + len(date_str)
    lat_offset = dt2_offset + len(date_str)
    lon_offset = lat_offset + len(lat_rationals)

    out = bytearray()
    # TIFF header: little-endian ("II"), sihir 42, IFD0 ofseti
    out += b"II" + struct.pack("<HI", 42, ifd0_offset)

    def entry(tag: int, typ: int, count: int, value_field: bytes) -> bytes:
        assert len(value_field) == 4, value_field
        return struct.pack("<HHI", tag, typ, count) + value_field

    def short_inline(v: int) -> bytes:
        return struct.pack("<HH", v, 0)

    def long_inline(v: int) -> bytes:
        return struct.pack("<I", v)

    # IFD0 (tag sırasına göre artan): Orientation, ExifIFDPointer, GPSInfoIFDPointer
    out += struct.pack("<H", 3)
    out += entry(0x0112, 3, 1, short_inline(1))
    out += entry(0x8769, 4, 1, long_inline(exif_ifd_offset))
    out += entry(0x8825, 4, 1, long_inline(gps_ifd_offset))
    out += struct.pack("<I", 0)

    # Exif IFD: DateTimeOriginal (0x9003), DateTimeDigitized (0x9004)
    out += struct.pack("<H", 2)
    out += entry(0x9003, 2, len(date_str), long_inline(dt1_offset))
    out += entry(0x9004, 2, len(date_str), long_inline(dt2_offset))
    out += struct.pack("<I", 0)

    # GPS IFD
    out += struct.pack("<H", 5)
    out += entry(0x0000, 1, 4, bytes([2, 3, 0, 0]))                 # GPSVersionID
    out += entry(0x0001, 2, 2, lat_ref + b"\x00\x00")               # GPSLatitudeRef
    out += entry(0x0002, 5, 3, long_inline(lat_offset))             # GPSLatitude
    out += entry(0x0003, 2, 2, lon_ref + b"\x00\x00")               # GPSLongitudeRef
    out += entry(0x0004, 5, 3, long_inline(lon_offset))             # GPSLongitude
    out += struct.pack("<I", 0)

    assert len(out) == data_offset, (len(out), data_offset)
    out += date_str + date_str + lat_rationals + lon_rationals
    return b"Exif\x00\x00" + bytes(out)


def make_jpeg(lat: float, lon: float, datetime_original: str) -> bytes:
    base = base64.b64decode(TINY_JPEG_B64)
    if base[:2] != b"\xff\xd8" or base[-2:] != b"\xff\xd9":
        raise RuntimeError("gömülü JPEG bozuk")
    payload = build_exif_app1(lat, lon, datetime_original)
    segment_len = len(payload) + 2
    if segment_len > 0xFFFF:
        raise ValueError("APP1 segment çok büyük")
    app1 = b"\xff\xe1" + struct.pack(">H", segment_len) + payload
    # APP1, SOI'den hemen sonra ve diğer segmentlerden (APP0/JFIF) önce eklenir.
    return base[:2] + app1 + base[2:]


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description="GPS + DateTimeOriginal EXIF'li JPEG fixture üret")
    ap.add_argument("--out", default="fixtures", help="çıkış klasörü")
    ap.add_argument("--name", default="s1_gps.jpg", help="dosya adı")
    ap.add_argument("--gps", default="41.0082,28.9784", help="enlem,boylam")
    ap.add_argument("--datetime", default="2024:05:17 14:23:45",
                    help="DateTimeOriginal (YYYY:MM:DD HH:MM:SS)")
    args = ap.parse_args(argv)

    parts = args.gps.split(",")
    if len(parts) != 2:
        ap.error("--gps 'enlem,boylam' biçiminde olmalı")
    lat, lon = float(parts[0]), float(parts[1])

    data = make_jpeg(lat, lon, args.datetime)
    out_dir = pathlib.Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    name = args.name if args.name.lower().endswith((".jpg", ".jpeg")) else args.name + ".jpg"
    path = out_dir / name
    path.write_bytes(data)
    digest = hashlib.sha256(data).hexdigest()
    print(f"yazıldı: {path} ({len(data)} bayt)")
    print(f"sha256:  {digest}")
    print(f"gps:     {lat}, {lon}")
    print(f"exif dt: {args.datetime}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
