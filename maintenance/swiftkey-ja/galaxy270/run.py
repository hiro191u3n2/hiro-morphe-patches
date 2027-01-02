"""Adb harness for a temporary, synthetic-input-only instrumentation APK. Python 3.9+."""
import argparse
import math
import os
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
import zipfile

BASE = Path(__file__).resolve().parent
APP = "org.hirotests.galaxy270"
IME = "com.touchtype.swiftkey.beta"
PREFIX = "INSTRUMENTATION_STATUS: GALAXY270="
NAME = r"[A-Za-z0-9_]{1,80}"


def need(ok, reason):
    if not ok:
        raise ValueError(reason)


def command(*args, timeout=120):
    p = subprocess.run([str(a) for a in args], capture_output=True, timeout=timeout)
    need(p.returncode == 0, "command failed: " + Path(args[0]).name)
    return p.stdout.decode("utf-8", "replace").strip()


def sdk():
    root = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    tools = max((p for p in (root/"build-tools").glob("*") if re.fullmatch(r"\d+\.\d+\.\d+",p.name)),
                key=lambda p: tuple(map(int,p.name.split("."))))
    jar = max((p for p in (root/"platforms").glob("android-*/android.jar")
               if re.fullmatch(r"android-\d+", p.parent.name)),
              key=lambda p: int(p.parent.name[8:]))
    need(int(jar.parent.name[8:]) >= 35, "install Android SDK Platform 35 or later")
    return root/"platform-tools"/"adb", tools, jar


def build(tmp, tools, jar):
    out = tmp/"classes"
    out.mkdir()
    command("javac", "--release", "8", "-encoding", "UTF-8",
            "-cp", jar, "-d", out, BASE/"Field.java", BASE/"Probe.java")
    command(tools/"d8", "--lib", jar, "--min-api", "30", "--output", tmp, *out.rglob("*.class"))
    apk = tmp/"raw.apk"
    command(tools/"aapt2", "link", "-I", jar, "--manifest", BASE/"AndroidManifest.xml", "-o", apk)
    with zipfile.ZipFile(apk,"a",zipfile.ZIP_DEFLATED) as z:
        z.write(tmp/"classes.dex", "classes.dex")
    signed = tmp/"test.apk"
    command(tools/"zipalign", "-f", "4", apk, signed)
    password = secrets.token_hex(14)
    ks = tmp/"temporary.p12"
    command("keytool","-genkeypair","-keystore",ks,"-alias","temporary","-storepass",password,
            "-keypass",password,"-keyalg","RSA","-keysize","2048","-validity","2","-dname","CN=Local Test")
    command(tools/"apksigner","sign","--ks",ks,"--ks-pass","pass:"+password,signed)
    command(tools/"apksigner","verify",signed)
    return signed


def metrics(raw, order, count):
    rows, names = [], set()
    done = False
    for line in raw.splitlines():
        if not line.startswith(PREFIX):
            continue
        value = line[len(PREFIX):]
        if re.fullmatch("ID "+NAME,value):
            names.add(value[3:])
        elif value.startswith("STOP "):
            if not order:
                print("IME resource IDs:", " ".join(sorted(names)))
            code = value.split()[-1]
            raise ValueError("UI not recognized, stage "+(code if code in list("12345") else "?"))
        elif not order:
            done = done or value == "DISCOVERED"
        elif value.startswith("KEY "):
            fields = value.split()[1:]
            need(len(fields)==7,"invalid sample")
            case, n, size, slot, drop, first, settled = map(int, fields)
            previous = rows[-1] if rows else None
            start = previous is None or previous[1] == previous[2]
            need(0 <= case < count and 1 <= n <= size <= 100 and 0 <= slot <= 3
                 and -1 <= first <= settled < 2000 and settled >= 300, "invalid counters")
            if start:
                need(case == (previous[0]+1 if previous else 0) and n==1, "missing case")
            else:
                need(case==previous[0] and n==previous[1]+1 and size==previous[2],"missing key")
            need(drop==int(not start and previous[3]!=0 and slot==0),"drop mismatch")
            rank = order.index(str(slot))+1 if slot else 0
            rows.append((case,n,size,slot,rank,drop,first,settled))
        elif value == "DONE "+str(count):
            done = True
    need(done and "INSTRUMENTATION_CODE: -1" in raw, "incomplete test")
    if not order:
        print("IME resource IDs:", " ".join(sorted(names)))
        return []
    need(rows and rows[-1][0]==count-1 and rows[-1][1]==rows[-1][2],"truncated samples")
    return rows


def summarize(rows):
    print("case,key,length,left_to_right_slot,rank,disappeared,first_change_ms,observed_ms")
    for row in rows:
        print(*row,sep=",")
    for remain in range(4):
        group = [r for r in rows if r[2]-r[1]==remain]
        print("# remaining",remain,"n",len(group),"top1",sum(r[4]==1 for r in group),
              "visible",sum(r[4]>0 for r in group))
    times = sorted(r[6] for r in rows if r[6]!=-1)
    print("# disappeared", sum(r[5] for r in rows), "changed", len(times), "keys",len(rows))
    if times:
        print("# observed change p50/p95 ms", *(times[math.ceil(len(times)*p)-1] for p in (.5,.95)))


def self_test():
    labels = ["KEY 0 1 2 2 0 44 320","KEY 0 2 2 0 1 62 330",
              "KEY 1 1 1 3 0 -1 610","DONE 2"]
    sample = "".join(PREFIX+x+"\n" for x in labels)+"INSTRUMENTATION_CODE: -1\n"
    out = metrics(sample,"213",2)
    need([r[4:7] for r in out]==[(1,0,44),(0,1,62),(3,0,-1)],"self-test")
    for bad in ("",sample.replace("DONE","STOP"),sample.replace("KEY 0 1", "KEY 0 2"),
                sample.replace("0 1 62","0 0 62"),sample.replace("CODE: -1","CODE: 0")):
        try:
            metrics(bad,"213",2)
        except ValueError:
            continue
        raise ValueError("accepted invalid sample")
    print("Galaxy parser self-test OK")


def main():
    ap = argparse.ArgumentParser()
    action = ap.add_mutually_exclusive_group(required=True)
    for flag in ("self-test","build-only","probe"):
        action.add_argument("--"+flag,action="store_true")
    action.add_argument("--slot")
    ap.add_argument("--order",choices=("123","132","213","231","312","321"))
    ap.add_argument("--serial")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    if args.slot is not None:
        need(args.order and re.fullmatch(NAME,args.slot),"specify --slot ID and --order")
    else:
        need(not args.order,"--order requires --slot")
    adb, tools, jar = sdk()
    with tempfile.TemporaryDirectory() as folder:
        apk = build(Path(folder),tools,jar)
        if args.build_only:
            print("Synthetic-only APK verified")
            return
        need(args.serial, "select test device with --serial")
        def phone(*a,timeout=90):
            return command(adb,"-s",args.serial,*a,timeout=timeout)
        need(phone("shell","am","get-current-user")=="0","only test owner profiles supported")
        need(phone("shell","settings","get","secure","default_input_method").startswith(IME+"/"),
             "select SwiftKey Beta before testing")
        need(("package:"+APP) not in phone("shell","pm","list","packages",APP),"test package already exists")
        need("Success" in phone("install","-R","--user","0","-t",apk),"install failed")
        try:
            extra = ["-e","slot",args.slot] if args.slot else []
            raw = phone("shell","am","instrument","-w","-r",*extra,APP+"/.Probe",timeout=360)
            rows = metrics(raw, args.order, 11)
            if rows:
                summarize(rows)
        finally:
            need("Success" in phone("uninstall","--user","0",APP),"test package removal failed")


if __name__=="__main__":
    try:
        main()
    except (KeyError,ValueError,OSError,subprocess.TimeoutExpired) as e:
        raise SystemExit(str(e) if isinstance(e,ValueError) else "SDK, device or command unavailable")
