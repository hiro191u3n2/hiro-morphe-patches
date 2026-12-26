"""Compare both real Morphe catalogs and run the Manager parser on the standalone release."""
import subprocess
from pathlib import Path
from zipfile import ZipFile
from bundle_badges import CATALOG, catalog, check, read_changes, ALIASES
from verify_manager import DESKTOP, SOURCE, HERE, fetch

def verify_swiftkey(mpp, original, current, entry, tmp):
    pkg="com.touchtype.swiftkey.beta"
    with ZipFile(mpp) as archive, ZipFile(original) as base:
        expected=b"".join(r for r in base.read(CATALOG).splitlines(keepends=True) if r.startswith(pkg.encode()+b"\t"))
        assert archive.read(CATALOG)==expected
        assert {n for n in archive.namelist() if n.startswith('swiftkey/')}=={n for n in base.namelist() if n.startswith('swiftkey/')}
        assert len(archive.read('extensions/swiftkey_japanese.mpe'))>1000000
        assert archive.testzip() is None
    folder=entry.parent
    changes=read_changes(folder/"manager-changes.tsv")
    actual=catalog((folder/"manager-android-catalog.tsv").read_text())
    assert len(actual)==3 and all(r[0]==pkg for r in actual)
    assert sorted(map(tuple,actual))==sorted(map(tuple,catalog(expected.decode())))
    check(actual,changes,current,entry.read_text())
    jar=tmp/"desktop.jar"
    fetch(DESKTOP,"2f95d8784a21139abd574b9ca3f17c255e465fce74e0c1e30632671efeb749ce",jar)
    subprocess.run(["javac","-proc:none","-encoding","UTF-8","-cp",jar,"-d",tmp,HERE/"BundleCatalog.java"],check=True)
    loaded=subprocess.check_output(["java","-Xverify:all","-cp",f"{tmp}:{jar}","BundleCatalog",mpp])
    assert loaded==expected
    for name, digest in {
        "ChangelogParser.kt":"dcc92d623e0cf9bb2acabfafdf5bfde1f459f7a8e8a8e363699fafe58c6adc11",
        "VersionUtils.kt":"5e4f363ec1285e57d131ded2f3e2ebcac938af5a7ef3e9816f267cc00c6dc3b7",
    }.items():
        fetch(SOURCE + name, digest, tmp/name)
    out = tmp/"check.jar"
    subprocess.run(["kotlinc", tmp/"ChangelogParser.kt", tmp/"VersionUtils.kt", HERE/"ManagerBadges.kt",
                    HERE/"HostConfig.kt", HERE/"BuildConfig.kt", "-include-runtime", "-d", out], check=True)

    before="1.8.33"
    matrix=tmp/"catalog.tsv"
    matrix.write_text((Path("releases/hiro-bundles/1.0.586/manager-android-catalog.tsv")).read_text()+"".join(pkg+"\t"+label+"\t"+actual[0][2]+"\n" for label in ALIASES[pkg]))
    hist=tmp/"history.tsv"
    hist.write_text("".join("\t".join([current,*c])+"\n" for c in changes))
    aliases=tmp/"exceptions.tsv"
    aliases.write_text("")
    subprocess.run(["java","-jar",out,matrix,entry,hist,before,current,aliases],check=True)
    print("Verified standalone SwiftKey package labels, changelog and Manager catalog")
