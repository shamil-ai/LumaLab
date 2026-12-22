#!/usr/bin/env python3
"""
Byte-exact ZIP-aware Smart Delta Patch generator (LPD1 format, gzip compressed).

Binary format (inside gzip stream):
  Header:
    4s  magic      = b"LPD1"
    32s old_sha256 = raw digest of old APK
    32s new_sha256 = raw digest of new APK
    >Q  new_size   = uint64 byte length of new APK
  Operations:
    1: COPY from old_apk  -> >QI (old_offset: uint64, length: uint32)
    2: INSERT raw bytes   -> >I  (length: uint32) + raw_bytes[length]
    0: EOF
"""

from __future__ import annotations

import gzip
import hashlib
import json
import mmap
import os
import struct
import sys
import tempfile
import zipfile
from collections import defaultdict

MAGIC = b"LPD1"
OP_EOF = 0
OP_COPY = 1
OP_INSERT = 2
CHUNK_SIZE = 256 * 1024
MAX_INSERT_CHUNK = 8 * 1024 * 1024


def sha256_file(path: str) -> tuple[bytes, str, int]:
    h = hashlib.sha256()
    size = 0
    with open(path, "rb") as f:
        while True:
            buf = f.read(CHUNK_SIZE)
            if not buf:
                break
            h.update(buf)
            size += len(buf)
    digest = h.digest()
    return digest, digest.hex(), size


def index_zip_entries(path: str, mm: mmap.mmap) -> list[tuple[int, int, int, str]]:
    """
    Returns sorted list of (data_offset, compress_size, crc, filename)
    for every entry payload present in the ZIP.
    """
    entries: list[tuple[int, int, int, str]] = []
    file_len = len(mm)
    with zipfile.ZipFile(path, "r") as zf:
        for info in zf.infolist():
            if info.compress_size <= 0:
                continue
            hdr_off = info.header_offset
            if hdr_off + 30 > file_len:
                continue
            if mm[hdr_off : hdr_off + 4] != b"PK\x03\x04":
                continue
            name_len, extra_len = struct.unpack_from("<HH", mm, hdr_off + 26)
            data_off = hdr_off + 30 + name_len + extra_len
            comp_size = info.compress_size
            if data_off + comp_size > file_len:
                continue
            entries.append((data_off, comp_size, info.CRC, info.filename))
    entries.sort(key=lambda item: item[0])
    return entries


def flush_insert(gz_out, new_mm: mmap.mmap, start: int, end: int) -> None:
    pos = start
    mv = memoryview(new_mm)
    try:
        while pos < end:
            chunk_end = min(end, pos + MAX_INSERT_CHUNK)
            length = chunk_end - pos
            gz_out.write(bytes([OP_INSERT]))
            gz_out.write(struct.pack(">I", length))
            gz_out.write(mv[pos:chunk_end])
            pos = chunk_end
    finally:
        mv.release()


def verify_patch_exact(
    old_path: str,
    patch_path: str,
    expected_old_digest: bytes,
    expected_new_digest: bytes,
    expected_new_size: int,
) -> tuple[str, int]:
    tmp_fd, tmp_path = tempfile.mkstemp(prefix="lpd1_verify_", suffix=".apk")
    os.close(tmp_fd)
    try:
        reconstructed_hasher = hashlib.sha256()
        written = 0
        with open(old_path, "rb") as old_f, gzip.open(patch_path, "rb") as gz_in, open(tmp_path, "wb") as out_f:
            magic = gz_in.read(4)
            if magic != MAGIC:
                raise RuntimeError(f"Bad patch magic: {magic!r}")
            old_sha = gz_in.read(32)
            new_sha = gz_in.read(32)
            (target_size,) = struct.unpack(">Q", gz_in.read(8))
            if old_sha != expected_old_digest:
                raise RuntimeError("Header old_sha256 mismatch")
            if new_sha != expected_new_digest or target_size != expected_new_size:
                raise RuntimeError("Header new metadata mismatch")

            while True:
                op_raw = gz_in.read(1)
                if not op_raw:
                    raise RuntimeError("Unexpected EOF in patch stream")
                op = op_raw[0]
                if op == OP_EOF:
                    break
                elif op == OP_COPY:
                    old_off, length = struct.unpack(">QI", gz_in.read(12))
                    old_f.seek(old_off)
                    rem = length
                    while rem > 0:
                        buf = old_f.read(min(CHUNK_SIZE, rem))
                        if not buf:
                            raise RuntimeError("Unexpected EOF in old APK during COPY")
                        out_f.write(buf)
                        reconstructed_hasher.update(buf)
                        written += len(buf)
                        rem -= len(buf)
                elif op == OP_INSERT:
                    (length,) = struct.unpack(">I", gz_in.read(4))
                    rem = length
                    while rem > 0:
                        buf = gz_in.read(min(CHUNK_SIZE, rem))
                        if not buf:
                            raise RuntimeError("Unexpected EOF in patch stream during INSERT")
                        out_f.write(buf)
                        reconstructed_hasher.update(buf)
                        written += len(buf)
                        rem -= len(buf)
                else:
                    raise RuntimeError(f"Unknown patch opcode: {op}")

        rec_hex = reconstructed_hasher.hexdigest()
        if written != expected_new_size:
            raise RuntimeError(f"Size mismatch: expected {expected_new_size}, got {written}")
        if rec_hex != expected_new_digest.hex():
            raise RuntimeError(f"SHA-256 mismatch: expected {expected_new_digest.hex()}, got {rec_hex}")
        return rec_hex, written
    finally:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)


def make_delta_patch(old_apk: str, new_apk: str, out_lpatch: str) -> dict:
    old_digest, old_hex, old_size = sha256_file(old_apk)
    new_digest, new_hex, new_size = sha256_file(new_apk)

    out_dir = os.path.dirname(os.path.abspath(out_lpatch))
    if out_dir:
        os.makedirs(out_dir, exist_ok=True)
    tmp_patch = out_lpatch + ".tmp"

    with open(old_apk, "rb") as f_old, open(new_apk, "rb") as f_new:
        mm_old = mmap.mmap(f_old.fileno(), 0, access=mmap.ACCESS_READ)
        mm_new = mmap.mmap(f_new.fileno(), 0, access=mmap.ACCESS_READ)
        try:
            old_entries = index_zip_entries(old_apk, mm_old)
            old_lookup: dict[tuple[int, int], list[int]] = defaultdict(list)
            for data_off, comp_size, crc, _name in old_entries:
                old_lookup[(crc, comp_size)].append(data_off)

            new_entries = index_zip_entries(new_apk, mm_new)

            with gzip.open(tmp_patch, "wb", compresslevel=6) as gz_out:
                gz_out.write(MAGIC)
                gz_out.write(old_digest)
                gz_out.write(new_digest)
                gz_out.write(struct.pack(">Q", new_size))

                cursor = 0
                pending_insert_start = 0

                for new_off, comp_size, crc, _name in new_entries:
                    if new_off < cursor:
                        continue
                    candidates = old_lookup.get((crc, comp_size))
                    matched_old_off = None
                    if candidates:
                        with memoryview(mm_new) as mv_new, memoryview(mm_old) as mv_old:
                            new_slice = mv_new[new_off : new_off + comp_size]
                            try:
                                for cand_off in candidates:
                                    cand_slice = mv_old[cand_off : cand_off + comp_size]
                                    try:
                                        if cand_slice == new_slice:
                                            matched_old_off = cand_off
                                            break
                                    finally:
                                        cand_slice.release()
                            finally:
                                new_slice.release()

                    if matched_old_off is not None:
                        if new_off > pending_insert_start:
                            flush_insert(gz_out, mm_new, pending_insert_start, new_off)
                        gz_out.write(bytes([OP_COPY]))
                        gz_out.write(struct.pack(">QI", matched_old_off, comp_size))
                        cursor = new_off + comp_size
                        pending_insert_start = cursor

                if pending_insert_start < new_size:
                    flush_insert(gz_out, mm_new, pending_insert_start, new_size)

                gz_out.write(bytes([OP_EOF]))
        finally:
            mm_old.close()
            mm_new.close()

    os.replace(tmp_patch, out_lpatch)

    # Mandatory byte-exact reconstruction self-verification
    verify_patch_exact(old_apk, out_lpatch, old_digest, new_digest, new_size)

    _, patch_hex, patch_size = sha256_file(out_lpatch)
    saved_pct = round(((new_size - patch_size) / max(1, new_size)) * 100.0, 2)
    return {
        "old_sha256": old_hex,
        "new_sha256": new_hex,
        "old_size": old_size,
        "new_size": new_size,
        "patch_size": patch_size,
        "patch_sha256": patch_hex,
        "saved_percent": saved_pct,
        "verified": True,
    }


def main() -> int:
    if len(sys.argv) != 4:
        print(f"Usage: {sys.argv[0]} <old_apk> <new_apk> <out_lpatch>", file=sys.stderr)
        return 2
    old_apk, new_apk, out_lpatch = sys.argv[1], sys.argv[2], sys.argv[3]
    summary = make_delta_patch(old_apk, new_apk, out_lpatch)
    print(json.dumps(summary))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
