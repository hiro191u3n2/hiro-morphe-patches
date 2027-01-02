"""Offline SwiftKey 2.1.68 -> 2.1.69 repack. Does not update the channel."""
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED
import zlib

BASE = Path("base.mpp")
DEX = Path("result.dex")
RESULT = Path("result.mpp")
DELTA = Path("delta.zst")
PIN = "5e32cfa00bd3ad60f3f2c58b3abfd950a14bf81e824c9124fc6cac9aeb3a2288"
MF = "META-INF/MANIFEST.MF"
EXT = "extensions/swiftkey_japanese.mpe"


def check(condition, detail):
    if not condition:
        raise ValueError(detail)


def digest(stream):
    h = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(block)
    return h.hexdigest()


def sha(path):
    with path.open("rb") as f:
        return digest(f)


def entry_hashes(archive):
    result = {}
    for name in archive.namelist():
        check(name not in result, "Repeated entry " + name)
        with archive.open(name) as fp:
            result[name] = digest(fp)
    return result


def uint(buf, pos):
    return struct.unpack_from("<I", buf, pos)[0]


def copy_n(src, dst, n):
    check(n >= 0, "Overlapping records")
    while n:
        part = src.read(min(n, 1024 * 1024))
        check(part, "Unexpected EOF")
        dst.write(part)
        n -= len(part)


def replace_record(src, dst, info, limit, data):
    # Retain the base timestamp, flags, name, extra data and descriptor style.
    header = bytearray(src.read(30))
    check(header[:4] == b"PK\x03\x04", "Bad local header")
    name_len, extra_len = struct.unpack_from("<HH", header, 26)
    header.extend(src.read(name_len + extra_len))
    check(not info.flag_bits & 1, "Encrypted entry")
    check(header[30:30 + name_len] == info.filename.encode("ascii"), "Unexpected filename")
    if info.compress_type == ZIP_DEFLATED:
        enc = zlib.compressobj(9, zlib.DEFLATED, -15)
        packed = enc.compress(data) + enc.flush()
    else:
        check(info.compress_type == ZIP_STORED, "Unexpected compression method")
        packed = data
    fields = (zlib.crc32(data), len(packed), len(data))
    src.seek(info.compress_size, 1)
    use64 = uint(header, 18) == 0xffffffff
    if use64:
        at = 30 + name_len
        while at + 4 <= len(header):
            kind, size = struct.unpack_from("<HH", header, at)
            if kind == 1:
                check(size >= 16, "Unexpected ZIP64 size field")
                struct.pack_into("<QQ", header, at + 4, len(data), len(packed))
                break
            at += 4 + size
        else:
            raise ValueError("Missing ZIP64 local field")
    if not info.flag_bits & 8:
        struct.pack_into("<I", header, 14, fields[0])
        if not use64:
            struct.pack_into("<II", header, 18, *fields[1:])
    dst.write(header)
    dst.write(packed)
    if info.flag_bits & 8:
        if src.read(4) == b"PK\x07\x08":
            dst.write(b"PK\x07\x08")
        else:
            src.seek(-4, 1)
        fmt = "<IQQ" if use64 else "<III"
        old = struct.unpack(fmt, src.read(struct.calcsize(fmt)))
        check(old == (info.CRC, info.compress_size, info.file_size), "Bad descriptor")
        dst.write(struct.pack(fmt, *fields))
    copy_n(src, dst, limit - src.tell())
    return fields


def repack(archive, updates, target):
    # The pinned MPP uses a single ZIP32 central directory. Do not recompress
    # untouched resources or reorder any local or central-directory records.
    infos = archive.infolist()
    ordered = sorted(infos, key=lambda i: i.header_offset)
    offsets, fields = {}, {}
    with BASE.open("rb") as src, target.open("xb") as dst:
        copy_n(src, dst, ordered[0].header_offset)
        for i, z in enumerate(ordered):
            end = ordered[i + 1].header_offset if i + 1 < len(ordered) else archive.start_dir
            check(src.tell() == z.header_offset, "Local offset mismatch")
            offsets[z.filename] = dst.tell()
            if z.filename in updates:
                fields[z.filename] = replace_record(src, dst, z, end, updates[z.filename])
            else:
                copy_n(src, dst, end - src.tell())
        new_cd = dst.tell()
        for z in infos:
            central = bytearray(src.read(46))
            check(central[:4] == b"PK\x01\x02" and uint(central, 42) == z.header_offset,
                  "Unsupported directory entry")
            if z.filename in updates:
                struct.pack_into("<III", central, 16, *fields[z.filename])
            struct.pack_into("<I", central, 42, offsets[z.filename])
            dst.write(central)
            copy_n(src, dst, sum(struct.unpack_from("<HHH", central, 28)))
        end = bytearray(src.read())
        check(end[:4] == b"PK\x05\x06" and uint(end, 16) == archive.start_dir
              and uint(end, 12) == dst.tell() - new_cd and len(end) == 22 + len(archive.comment),
              "Unexpected end of directory")
        struct.pack_into("<I", end, 16, new_cd)
        dst.write(end)


def main():
    check(sha(BASE) == PIN, "Unexpected base.mpp - expected published 2.1.68")
    dex = DEX.read_bytes()
    check(len(dex) > 1_000_000 and dex.startswith(b"dex\n0") and uint(dex, 32) == len(dex),
          "Invalid extension DEX")
    check(zlib.adler32(dex[12:]) == uint(dex, 8)
          and hashlib.sha1(dex[32:]).digest() == dex[12:32], "Bad DEX integrity fields")
    with tempfile.TemporaryDirectory(dir=".") as scratch:
        work = Path(scratch)
        out, delta, replay = work / RESULT, work / DELTA, work / "replay.mpp"
        with ZipFile(BASE) as old:
            before = entry_hashes(old)
            mf = old.read(MF)
            updated, count = re.subn(rb"(?m)^Version: 2\.1\.68(?=\r?$)", b"Version: 2.1.69", mf)
            check(count == 1 and EXT in before, "Unexpected SwiftKey manifest or extension")
            updates = {MF: updated, EXT: dex}
            repack(old, updates, out)
            with ZipFile(out) as new:
                check(new.namelist() == old.namelist() and new.comment == old.comment, "ZIP order changed")
                after = entry_hashes(new)
                check({n for n in before if before[n] != after[n]} == set(updates), "Wrong change set")
                for n, raw in updates.items():
                    check(after[n] == hashlib.sha256(raw).hexdigest(), "Content differs for " + n)
        h = sha(out)
        subprocess.run(["zstd", "-q", "-T1", "-5", "--long=30", "--patch-from=base.mpp",
                        str(out), "-o", str(delta)], check=True)
        subprocess.run(["zstd", "-q", "-d", "--long=30", "--patch-from=base.mpp",
                        str(delta), "-o", str(replay)], check=True)
        check(sha(replay) == h, "Delta reconstruction failed")
        summary = dict(version="2.1.69", base="2.1.68", base_sha256=PIN, sha256=h,
                       upload_bytes=out.stat().st_size, delta_sha256=sha(delta),
                       delta_bytes=delta.stat().st_size, entries_checked=len(before),
                       changed={n: after[n] for n in updates}, replay_verified=True)
        out.replace(RESULT)
        delta.replace(DELTA)
        print(json.dumps(summary, sort_keys=True))


if __name__ == "__main__":
    main()
