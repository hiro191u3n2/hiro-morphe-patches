"""Preserve the released aggregate and update the current-weather selection implementations."""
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
        assert sum(line.startswith("Description: ") for line in lines) == 1
        metadata = {"Version": version, "Timestamp": stamp,
                    "Description": "Yahoo! JAPAN Weather live widget data, display and refresh fixes."}
        text = []
        for line in lines:
            key, separator, value = line.partition(": ")
            text.append(key + separator + metadata.get(key, value))
        changes = {**changes, manifest: ("\r\n".join(text)+"\r\n").encode()}
        updates = {name:data for name,data in changes.items() if name not in old.namelist() or data != old.read(name)}
        assert manifest in updates and catalog not in updates and any(n.startswith("extensions/") for n in updates)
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

def provider_files(pack, prefix, extension):
    provider = out/pack/"provider"
    files = {p.relative_to(provider).as_posix():p.read_bytes() for p in sorted(provider.rglob("*.class"))}
    assert files and all(name.startswith(prefix) for name in files)
    with ZipFile(environ["BASE_MPP"]) as released:
        names = {n for n in released.namelist() if n.startswith(prefix) and n.endswith(".class")}
        assert names <= files.keys()
    files[extension] = (out/pack/"rdex/classes.dex").read_bytes()
    return files

card_files = provider_files("card","app/hiro/yahooweathercard/patches/",card)
schedule_files = provider_files("schedule","app/hiro/yahoorefresh/patches/",schedule)
sizes_files = {"extensions/yahoo_weather.mpe":(out/"sizes/rdex/classes.dex").read_bytes()}
previous = environ.get("BASE_VERSION", "1.0.451")
version = environ.get("RELEASE_VERSION", "1.0.452")
build(environ["BASE_MPP"], out / f"Hiro_Morphe_Patches_v{version}.mpp", previous, version, {
    **card_files, **schedule_files, **sizes_files, "classes.dex": (out / "provider-after.dex").read_bytes(),
})
