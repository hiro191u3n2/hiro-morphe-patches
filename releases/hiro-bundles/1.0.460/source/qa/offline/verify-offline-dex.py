"""Audit the offline Glance and stock suspension paths in a combined or standalone signed APK.

Compile the shared qa/Scan.java with dexlib2, then supply its classpath:
  SCAN_CP=classes:morphe.jar python verify-offline-dex.py path/to/patched.apk
"""
import os
import re
import subprocess
import sys


def scan(owner, method):
    command = ["java", "-XX:-UsePerfData", "-Xmx160m", "-cp", os.environ["SCAN_CP"], "Scan",
               sys.argv[1], owner, method]
    lines = subprocess.check_output(command, text=True).splitlines()
    entries = []
    for line in lines:
        match = re.fullmatch(r"(\d+) (\S+) (\S*)\s*(.*)", line)
        if match:
            entries.append((int(match[1]), match[2], match[3], match[4]))
    assert entries, (owner, method)
    return entries


def find(entries, reference):
    indices = [i for i, entry in enumerate(entries) if entry[3] == reference]
    assert len(indices) == 1, (reference, indices)
    return indices[0]


def refs(entries):
    return [entry[3] for entry in entries]


def direct_result(entries, i, dest):
    assert entries[i+1][1:3] == ("MOVE_RESULT_OBJECT", dest)
    assert entries[i+2][1:3] == ("RETURN_OBJECT", dest)


local = "LHiroLiveOfflineDraw;"
worker = "Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;"
w = scan(worker, "c")
decode = find(w, "Lx42;->e()[I")
assert w[decode-1][1:3] == ("MOVE_OBJECT", "3,5")
assert w[decode][2] == "5,0,0,0,0"
assert w[decode+1][1:3] == ("MOVE_RESULT_OBJECT", "5")
call = find(w, local + "->dispatch(Lq66;[ILcu1;Lx42;)Ljava/lang/Object;")
ok = find(w, "Lc56;->a()Lb56;")
assert w[call-2][1:] == ("IPUT", "2,0", "La76;->c:I")
assert w[call-1][3] == worker + "->g:Lq66;"
assert w[call][1:3] == ("INVOKE_STATIC", "4,5,0,3,0")
assert w[call+1][1:3] == ("MOVE_RESULT_OBJECT", "4")
assert w[call+2][1:] == ("SGET_OBJECT", "5", "Lcw1;->a:Lcw1;")
success = "j=" + str(w[ok][0])
assert w[call+3][1:] == ("IF_NE", "4,5", success)
assert w[call+4][1:3] == ("RETURN_OBJECT", "5")
assert w[call+5] == w[ok]
assert w[ok+1][1:3] == ("MOVE_RESULT_OBJECT", "4")
assert w[ok+2][1:] == ("INVOKE_STATIC", "0,0,0,0,0", "LHiroLiveObservationRetry;->finish(Lcu1;)V")
assert w[ok+3][1:3] == ("RETURN_OBJECT", "4")
assert any(w[i-1][3] == "Lxmd;->B(Ljava/lang/Object;)V" and
           entry[1] == "GOTO" and entry[3] == success for i, entry in enumerate(w))
# Only the ordinary stock request reaches the repository/area updater. A marked request
# returns the original suspend marker from Glance. Both paths preserve the incoming v4.
d = scan(local, "dispatch")
marker = find(d, "hiro.live.redraw-only")
online = find(d, "Lq66;->c([ILcu1;)Ljava/lang/Object;")
glance = find(d, "Lhu1;->n(Lz75;Landroid/content/Context;Lny;Lau1;)Ljava/lang/Object;")
assert d[marker+1][3] == "Lx42;->a(Ljava/lang/String;)Z"
assert d[marker+3][1:] == ("IF_NEZ", "5", "j=" + str(d[online+3][0]))
started = find(d, "LHiroWidgetStatus;->started(Landroid/content/Context;[I)V")
assert marker+3 < started < online and d[started][2] == "5,3,0,0,0"
assert d[online][2] == "2,3,4,0,0"
direct_result(d, online, "2")
assert d[glance][2] == "0,2,1,4,0"
direct_result(d, glance, "2")
assert find(d[online+3:], "LHiroLiveSchedule;->interactive(Landroid/content/Context;)Z") < glance - online - 3
assert find(d, local + "->validated(Landroid/content/Context;)Z") < glance
assert find(d, local + "->placed(Landroid/content/Context;I)Z") < glance
assert find(d, "Lny;-><init>(I)V") < glance
assert find(d, "Lq66;->e:Lt66;") < glance
guarded = d[online+3:]
assert all("Lq66;->" not in row[3] or row[1] == "IGET_OBJECT" for row in guarded)
enqueue = scan(local, "enqueueIfNeeded")
cancel = scan(local, "cancel")
private_work = "hiro.live-weather.offline.redraw"
assert {private_work, "hiro.live.redraw-only", "KEY_APP_WIDGET_IDS", worker} <= set(refs(enqueue))
assert {"Lv93;->a:Lv93;", "Lv93;->b:Lv93;"} <= set(refs(enqueue))  # REPLACE and KEEP
scheduler = scan("LHiroLiveSchedule;", "reconcile")
assert local + "->enqueueIfNeeded(Landroid/content/Context;[IZ)V" in refs(scheduler)
assert private_work in refs(cancel)
assert "Ll8d;->b(Ljava/lang/String;)Le08;" in refs(cancel)
assert not any("interactive.update" in ref or "hiro.live.scheduled" in ref or "Lwr1;" in ref
               for ref in refs(enqueue) + refs(cancel))
placed = scan(local, "placed")
assert "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver" in refs(placed)
assert "Landroid/appwidget/AppWidgetManager;->getAppWidgetIds(Landroid/content/ComponentName;)[I" in refs(placed)
network = scan(local, "validated")
assert refs(network).count("Landroid/net/NetworkCapabilities;->hasCapability(I)Z") == 2
assert ("12" in refs(network)) and ("16" in refs(network))  # INTERNET + VALIDATED
invalidate = scan("Lhu1;", "n")
options = "Landroid/appwidget/AppWidgetManager;->getAppWidgetOptions(I)Landroid/os/Bundle;"
assert options in refs(invalidate)
for method in ["F", "G", "A"]:
    bridge = scan("Lz75;", method)
    assert any(ref.startswith("Lz75;->" + method + "(") for ref in refs(invalidate))
    callee = "G" if method == "F" else "m"
    assert any(ref.startswith("Lz75;->" + callee + "(") for ref in refs(bridge))
    assert "Lcw1;->a:Lcw1;" in refs(bridge)
    for ref in refs(bridge) + refs(invalidate) + refs(guarded):
        assert not any(ref.startswith(target) for target in
                       ["Lq66;->a(", "Lq66;->c(", "Lq66;->d(", "Lr99;->k(", "Lys3;->a(", "Lj0c;->a("]), ref
print("Verified independent unconstrained work, current provider membership, network validation, "
      "cached Glance invalidation, immediate/suspended completion and stock resume-to-success in signed DEX.")
