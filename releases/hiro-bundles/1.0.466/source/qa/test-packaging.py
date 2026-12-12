"""Apply the radar alone to the base APK and all six Yahoo! Weather patches to the split package."""
import argparse
import json
import os
import re
import subprocess
from pathlib import Path
from zipfile import ZipFile

SOURCE = Path(__file__).resolve().parent
RADAR = "2×1の雨雲レーダーを追加"
EXISTING = ["画面点灯中に現在の天気を10分ごとに更新", "現在の天気ウィジェットの気温を大きく表示",
            "現在の天気ウィジェットの文字崩れを補正", "天気ホームの不要な欄を非表示", "時間別予報と週間予報を開いた状態で表示"]
JAVA = ["java", "-XX:-UsePerfData", "-Xmx500m", "-XX:+UseSerialGC","-XX:ActiveProcessorCount=2"]

def run(*args, **kwargs):
    return subprocess.run([str(x) for x in args], check=True, **kwargs)

def resource_table(aapt, apk):
    dump = run(aapt, "dump", "resources", apk, capture_output=True, text=True).stdout
    entries = re.finditer(r"(?m)^    resource (0x[0-9a-f]+) ([^\n]*(?:\n(?!  (?:  resource|type )|Package ).*)*)", dump)
    return {m[1]:m[2].rstrip() for m in entries}

def check_resource_delta(aapt, reference, patched):
    expected = resource_table(aapt, reference)
    result = resource_table(aapt, patched)
    assert len(expected) >= 8000 and all(result.get(k) == v for k,v in expected.items()), "existing resource changed"
    added = {result[k].splitlines()[0] for k in result.keys() - expected.keys()}
    assert len(added) == 14 and all("/hiro_radar_" in name for name in added), added
    print(f"{len(expected)} pre-existing resources preserved including numeric IDs and all configuration values", flush=True)

def main(args):
    args.work.mkdir(exist_ok=True, parents=True)
    checks = args.work / "checks"
    checks.mkdir(exist_ok=True)
    prior = args.repo / "releases/hiro-bundles/1.0.460/source"
    run(*JAVA,"-m","jdk.compiler/com.sun.tools.javac.Main","-cp",args.cli,"-d",checks,
        prior/"scripts/VerifyExtensionLinks.java",prior/"scripts/VerifyApkSignature.java",prior/"qa/schedule/VerifyLiveSchedule.java",SOURCE/"VerifyRadarDex.java", SOURCE/"VerifyYahooRadarSource.java", SOURCE/(args.delta_verifier + ".java"))
    cp = os.pathsep.join(map(str,[args.cli,checks]))
    run(*JAVA,"-cp",cp,args.delta_verifier,args.prior_mpp,args.mpp)
    modes = {"single":(args.base,[RADAR]),"combined":(args.splits,[RADAR,*EXISTING])}
    for mode in args.mode or modes:
        apk,choices = modes[mode]
        work = args.work/mode
        work.mkdir(exist_ok=True)
        result,patched = work/"result.json",work/"patched.apk"
        flags = [arg for choice in choices for arg in ("-e",choice)]
        with (work/"apply.log").open("w") as log:
            run(*JAVA,"-jar",args.cli,"patch","-p",args.mpp,"--exclusive",*flags,"--validate","-t",work/"tmp","-r",result,"-o",patched,apk,
                stdout=log,stderr=subprocess.STDOUT)
        summary = json.loads(result.read_text())
        assert summary["success"] and not summary["failedPatches"] and sorted(choices) == sorted(summary["appliedPatches"]),summary
        assert {"PATCHING","REBUILDING","SIGNING"} <= {step["step"] for step in summary["stepResults"] if step["success"]}
        assert summary["packageName"] == "jp.co.yahoo.android.weather.type1" and summary["packageVersion"] == "11.39.0"
        with ZipFile(patched) as archive:
            assert archive.testzip() is None
        run(*JAVA,"-cp",cp,"VerifyApkSignature",patched)
        run(*JAVA,"-cp",cp,"VerifyRadarDex",args.base,args.mpp,patched,args.frameworkparents)
        run(*JAVA,"-cp",cp,"VerifyYahooRadarSource",patched)
        run("python3", SOURCE/"check_widget_resources.py",args.aapt,args.base,patched)
        reference = args.base
        if mode == "combined":
            run(*JAVA,"-cp",cp,"VerifyLiveSchedule",args.base,args.mpp,patched)
            reference = work / "prior.apk"
            with (work/"prior.log").open("w") as log:
                before_flags = [arg for name in EXISTING for arg in ("-e",name)]
                run(*JAVA,"-jar",args.cli,"patch","-p",args.prior_mpp,"--exclusive",*before_flags,"--validate","--unsigned",
                    "-t",work/"prior-tmp","-o",reference,args.splits,stdout=log,stderr=subprocess.STDOUT)
        check_resource_delta(args.aapt, reference, patched)
        print(mode,summary["appliedPatches"],flush=True)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for opt in ["mpp","prior-mpp","base","splits","cli","repo","work","aapt","frameworkparents"]: parser.add_argument("--"+opt, required=True, type=Path)
    parser.add_argument("--delta-verifier", default="VerifyRadarDisplayUpdate", choices=["VerifyRadarDisplayUpdate", "VerifyRadarLocationUpdate", "VerifyRadarMarkerUpdate"])
    parser.add_argument("--mode",choices=["single","combined"],action="append")
    main(parser.parse_args())
