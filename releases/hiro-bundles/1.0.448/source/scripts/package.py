"""Package replacement provider bytecode and app extensions while preserving unrelated entries."""
from datetime import datetime, timezone
from hashlib import file_digest
from os import environ, utime
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import shutil
import subprocess

out = Path(environ["OUT"]).resolve()
stamp = environ.get("BUILD_TIMESTAMP") or datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S")
epoch = datetime.fromisoformat(stamp).replace(tzinfo=timezone.utc).timestamp()
(out / "stamp").write_text(stamp)
manifest = "META-INF/MANIFEST.MF"
catalog = "META-INF/hiro-publication/manager-catalog.tsv"
card = "extensions/yahoo_live_weather_card.mpe"
schedule = "extensions/yahoo_screen_refresh.mpe"

def files(pack, extension):
    folder = out / pack / "provider"
    contents = {p.relative_to(folder).as_posix(): p.read_bytes() for p in sorted(folder.rglob("*.class"))}
    assert contents, pack
    contents[extension] = (out / pack / "rdex/classes.dex").read_bytes()
    return contents

def same_entry(left, right, name):
    with left.open(name) as a, right.open(name) as b:
        while True:
            chunk = a.read(1024 * 1024)
            if chunk != b.read(1024 * 1024): return False
            if not chunk: return True

def build(base, destination, old_version, version, changes):
    with ZipFile(base) as old, TemporaryDirectory(dir=out) as temp_root:
        lines = old.read(manifest).decode().splitlines()
        assert lines.count("Version: " + old_version) == 1 and sum(x.startswith("Timestamp: ") for x in lines) == 1
        text = ["Version: "+version if x == "Version: "+old_version else "Timestamp: "+stamp if x.startswith("Timestamp: ") else x for x in lines]
        changes = {**changes, manifest: ("\r\n".join(text)+"\r\n").encode()}
        updates = {name:data for name,data in changes.items() if name not in old.namelist() or data != old.read(name)}
        assert updates and manifest in updates and catalog not in updates
        for name,data in updates.items():
            path = Path(temp_root) / name
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_bytes(data)
            utime(path,(epoch,epoch))
        shutil.copyfile(base,destination)
        subprocess.run(["zip","-q","-X",str(destination),*sorted(updates)],cwd=temp_root,env={**environ,"TZ":"UTC"},check=True)
        with ZipFile(destination) as new:
            new_keys, old_keys = set(new.namelist()), set(old.namelist())
            assert new_keys == old_keys | set(updates) and len(new_keys) == len(new.namelist()) and not new.testzip()
            diff = {n for n in new_keys if n not in old_keys or not same_entry(new, old, n)}
            assert diff == set(updates) and all(new.read(n) == data for n,data in changes.items())
            print(f"{destination.name}: {len(new_keys)-len(diff)} entries retained. Changed {sorted(diff)}")
            (out/(destination.stem+".changes")).write_text("\n".join(sorted(diff))+"\n")
    with destination.open("rb") as f:
        print(destination, destination.stat().st_size, file_digest(f,"sha256").hexdigest())

with ZipFile(environ["BASE_MPP"]) as aggregate:
    for variable, extension in (("BASE_CARD",card), ("BASE_SCHEDULE",schedule), ("BASE_SIZES","extensions/yahoo_weather.mpe")):
        with ZipFile(environ[variable]) as prior:
            assert prior.read(extension) == aggregate.read(extension), "Standalone release must match its current aggregate entry"

card_files=files("card",card)
schedule_files=files("schedule",schedule)
sizes_files=files("sizes","extensions/yahoo_weather.mpe")
build(environ["BASE_MPP"],out/"Hiro_Morphe_Patches_v1.0.448.mpp","1.0.447","1.0.448",{**card_files,**schedule_files,**sizes_files,"classes.dex":(out/"merged.dex").read_bytes()})
build(environ["BASE_CARD"],out/"Yahoo_Weather_Live_Card_11.39.0_v1.0.4.mpp","1.0.3","1.0.4",{**card_files,"classes.dex":(out/"card/pdex/classes.dex").read_bytes()})
build(environ["BASE_SCHEDULE"],out/"Yahoo_Weather_Screen_Refresh_11.39.0_v1.0.1.mpp","1.0.0","1.0.1",{**schedule_files,"classes.dex":(out/"schedule/pdex/classes.dex").read_bytes()})

build(environ["BASE_SIZES"],out/"Yahoo_Weather_Widget_11.39.0_v1.0.1.mpp","1.0.0","1.0.1",{**sizes_files,"classes.dex":(out/"sizes/pdex/classes.dex").read_bytes()})
