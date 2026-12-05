"""Check actual Glance transfer, cold-worker construction, native observation and menu operands.
Usage: SCAN_CP=classes:morphe.jar python verify-status-dex.py path/to/patched.apk
"""
import os
import re
import subprocess
import sys

apk = sys.argv[1]
ctx = "Landroid/content/Context;"
manager = "Landroid/appwidget/AppWidgetManager;"
views = "Landroid/widget/RemoteViews;"
status = "LHiroWidgetStatus;"
setup = "Ljp/co/yahoo/android/weather/feature/widget/ui/setup/WidgetSetupActivity;"
report = "LHiroWidgetDelivery;"


def scan(owner, method):
    lines = subprocess.check_output(
        ["java", "-XX:-UsePerfData", "-XX:+UseSerialGC", "-Xmx145m", "-cp", os.environ["SCAN_CP"],
         "Scan", apk, owner, method], text=True)
    rows = [m.groups() for line in lines.splitlines()
            if (m := re.fullmatch(r"(\d+) (\S+) (\S*)\s*(.*)", line))]
    assert rows, (owner, method)
    return rows


def point(rows, ref):
    points = [i for i, row in enumerate(rows) if row[3] == ref]
    assert len(points) == 1, (ref, points)
    return points[0]


setup_menu = scan(setup, "onCreateOptionsMenu")
assert [r[1] for r in setup_menu] == ["INVOKE_SUPER", "MOVE_RESULT", "INVOKE_STATIC", "MOVE_RESULT", "RETURN"]
assert setup_menu[0][2:] == ("1,2,0,0,0", "Lzt;->onCreateOptionsMenu(Landroid/view/Menu;)Z")
assert setup_menu[2][2:] == ("1,2,0,0,0", status + "->menu(Landroid/app/Activity;Landroid/view/Menu;Z)Z")
assert all(setup_menu[i][2] == "0" for i in [1, 3, 4])

received = scan("Lq66;", "d")
response = point(received, report + "->response(" + ctx + "Ljava/lang/Object;Lny;)V")
assert received[response][2] == "5,0,7,0,0"
assert received[response+1][2:] == ("0,7,3,0,0", "LHiroLiveObservationRetry;->observe(Ljava/lang/Object;Lny;Lcu1;)V")
assert received[response-1][3] == "Lp66;->e:Ljava/lang/Object;"
assert response < point(received, "Ll66;->f(" + ctx + "Lny;Ls14;Lcu1;)Ljava/lang/Object;")

session = scan("Lxy;", "b")
delivery = point(session, report + "->send(" + manager + "I" + views + ctx + "Lxy;)V")
assert session[delivery][2] == "1,4,0,14,2"
assert session[delivery-3][2:] == ("4,2", "Lxy;->i:Z")
assert session[delivery-2][1:] == ("IF_EQZ", "4", "j=" + session[delivery+1][0])
assert session[delivery-1][2:] == ("4,10", "Lny;->a:I")
handoff = scan(report, "send")
assert handoff[0][1:] == ("INVOKE_VIRTUAL", "0,1,2,0,0", manager + "->updateAppWidget(I" + views + ")V")
assert handoff[1][2:] == ("0,4", "Lxy;->e:Lz75;") and handoff[2][3] == "Lt66;"
assert handoff[3][1:] == ("IF_EQZ", "0", "j=" + handoff[5][0])
assert handoff[4][2:] == ("3,1,0,0,0", status + "->sent(" + ctx + "I)V")

start = scan("Lpha;", "c")
prepare = point(start, "LHiroLiveRenderWork;->prepare(Lma6;Lxy;" + ctx + ")V")
assert start[prepare-1][1:3] == ("MOVE_OBJECT_FROM16", "2,26")
assert start[prepare][2] == "0,1,2,0,0"
builder = "Lma6;->b()Lw8d;"
assert start[prepare+1][3] == builder
assert len([r for r in start if r[3] == builder]) == 2
assert prepare+1 < next(i for i,r in enumerate(start) if i > prepare+1 and r[3] == builder) < point(start, "sessionWorkerKeepEnabled")
priority = scan("LHiroLiveRenderWork;", "prepare")
refs = [r[3] for r in priority]
fields = ["Lxy;->i:Z", "Lxy;->e:Lz75;", "Lt66;", "LHiroLiveSchedule;->interactive(" + ctx + ")Z",
          "La9d;->r:Lc18;", "Lc18;->a:Lc18;", "La9d;->q:Z"]
assert [refs.index(f) for f in fields] == sorted(refs.index(f) for f in fields)
assert priority[point(priority, "La9d;->q:Z")][1] == "IPUT_BOOLEAN"
print("Verified original menu delegation, native response registers, host delivery and independent live-only cold session in signed DEX.")
