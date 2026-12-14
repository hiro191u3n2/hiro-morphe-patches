"""Restore the verified 1.0.515 executable members, changing only release metadata."""
import copy
import hashlib
import re
import sys
import zipfile
from pathlib import Path

target, previous, output = map(Path, sys.argv[1:4])
assert hashlib.sha256(target.read_bytes()).hexdigest() == "3dec003610123262440535dd586088ee77f6e88adfa219b60f58abcf7b565c20"
assert hashlib.sha256(previous.read_bytes()).hexdigest() == "ff66ebbc1c17b11ed8de98c458e52aa5b84dd7fc7289402a1327a53e0b7a496f"
stamp = Path(__file__).with_name("stamp.txt").read_text().strip()
assert re.fullmatch(r"2026-12-14T\d{2}:\d{2}:\d{2}", stamp)
manifest = "META-INF/MANIFEST.MF"
mx = "app/hiro/mxplay/patches/"
changed = {manifest, "classes.dex", mx + "MxPlaybackPatch.class", mx + "Payload.class"}
with zipfile.ZipFile(target) as old, zipfile.ZipFile(previous) as prior:
    names = old.namelist()
    assert len(names) == len(set(names)) == 570 and prior.namelist() == names
    assert {n for n in names if old.read(n) != prior.read(n)} == changed
    header = old.read(manifest).decode()
    for key, value in (("Version", "1.0.517"), ("Timestamp", stamp),
                       ("Description", "MX Player Pro restore v1.0.515 picture and motion processing.")):
        header, count = re.subn(r"(?m)^" + key + r": [^\r\n]*", key + ": " + value, header)
        assert count == 1
    with zipfile.ZipFile(output, "x") as new:
        entries = old.infolist()
        for item, end in zip(entries, [e.header_offset for e in entries[1:]] + [old.start_dir]):
            clone = copy.copy(item)
            if item.filename == manifest:
                new.writestr(clone, header.encode(), compresslevel=9)
                continue
            old.fp.seek(item.header_offset)
            block = old.fp.read(end - item.header_offset)
            assert block.startswith(b"PK\x03\x04") and len(block) == end - item.header_offset
            clone.header_offset = new.fp.tell()
            new.fp.write(block)
            new.filelist.append(clone)
            new.NameToInfo[clone.filename] = clone
            new.start_dir = new.fp.tell()
    with zipfile.ZipFile(output) as result:
        assert result.namelist() == names and result.testzip() is None
        assert result.read(manifest) == header.encode()
        assert {n for n in names if old.read(n) != result.read(n)} == {manifest}
        assert {n for n in names if prior.read(n) != result.read(n)} == changed
        print(len(names) - 1, "members identical to v1.0.515, excluding the manifest")
print(hashlib.sha256(output.read_bytes()).hexdigest(), output.stat().st_size)
