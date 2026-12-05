from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

stage, output = map(Path, argv[1:])
manifest = (
    "Manifest-Version: 1.0\r\n"
    "Name: Copy SMS Code Android 17\r\n"
    "Version: 1.0.0\r\n"
    "Patcher-Version: 2.4.0\r\n\r\n"
)
entries = {
    "META-INF/MANIFEST.MF": manifest.encode(),
    "classes.dex": (stage / "provider-dex/classes.dex").read_bytes(),
    "extensions/copysms.mpe": (stage / "runtime-dex/classes.dex").read_bytes(),
}
for file in sorted((stage / "provider").rglob("*.class")):
    entries[file.relative_to(stage / "provider").as_posix()] = file.read_bytes()
part = output.with_suffix(".part")
with ZipFile(part, "w") as component:
    for name, data in entries.items():
        info = ZipInfo(name)
        info.compress_type = ZIP_DEFLATED
        info.external_attr = 0o100644 << 16
        component.writestr(info, data)
with ZipFile(part) as component:
    assert component.testzip() is None
part.replace(output)
print(output)
