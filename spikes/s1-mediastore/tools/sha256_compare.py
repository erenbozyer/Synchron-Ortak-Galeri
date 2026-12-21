#!/usr/bin/env python3
"""S1 spike SHA-256 yardımcısı.

Kullanım:
  python3 sha256_compare.py dosya1 dosya2 ...
  python3 sha256_compare.py --ref 0123abcd... dosya1 dosya2 ...

Tüm dosyalar aynı SHA-256'ya sahipse (ve --ref verildiyse ona eşitse) 0, değilse 1 döner.
"""
from __future__ import annotations

import argparse
import hashlib
import pathlib
import sys


def sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description="Dosya SHA-256 karşılaştırıcı")
    ap.add_argument("--ref", help="beklenen SHA-256 (hex)")
    ap.add_argument("files", nargs="+")
    args = ap.parse_args(argv)

    hashes: list[tuple[pathlib.Path, str]] = []
    for f in args.files:
        p = pathlib.Path(f)
        if not p.is_file():
            print(f"YOK: {p}", file=sys.stderr)
            return 2
        h = sha256_file(p)
        hashes.append((p, h))
        print(f"{h}  {p}  ({p.stat().st_size} bayt)")

    ok = True
    if args.ref:
        ref = args.ref.lower()
        ok = all(h == ref for _, h in hashes)
        print("ref ile eşit:", "EVET" if ok else "HAYIR")

    if len(hashes) > 1:
        same = len({h for _, h in hashes}) == 1
        ok = ok and same
        print("dosyalar birbiriyle eşit:", "EVET" if same else "HAYIR")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
