"""Check v459 → v460 on schedule-only and combined outputs from scripts/run_patch.py."""
import argparse
import re
from pathlib import Path
from zipfile import ZipFile

STOCK = {
    "Ls12;->onReceive(Landroid/content/Context;Landroid/content/Intent;)V",
    "Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;->c(Lau1;)Ljava/lang/Object;",
    "Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;",
    "Lpha;->c(Landroid/content/Context;Lxy;Lcu1;)Ljava/lang/Object;",
    "Lxy;->b(Lxy;Landroid/content/Context;La23;Lcu1;)Ljava/lang/Object;",
    "Ljp/co/yahoo/android/weather/feature/widget/ui/setup/WidgetSetupActivity;->onCreateOptionsMenu(Landroid/view/Menu;)Z",
}
EXTENSIONS = {
    "LHiroLiveObservationRetry", "LHiroLiveRefreshWork", "LHiroLiveRenderWork",
    "LHiroLiveSchedule", "LHiroWidgetDelivery", "LHiroWidgetStatus",
}
OFFLINE = "LHiroLiveOfflineDraw;->dispatch(Lq66;[ILcu1;Lx42;)Ljava/lang/Object;"
PROFILES = {"assets/art-profile/baseline.prof", "assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm"}


def methods(directory):
    return dict(line.split("\t") for line in (directory / "methods.tsv").read_text().splitlines())


def check(name, previous, current):
    old, new = methods(previous), methods(current)
    changed = {key: (old.get(key), new.get(key)) for key in old.keys() | new.keys() if old.get(key) != new.get(key)}
    native = {key for key in changed if not key.startswith("LHiro")}
    assert native == STOCK, sorted(native ^ STOCK)
    for key in changed.keys() - STOCK - {OFFLINE}:
        owner = key.partition(";")[0].partition("$")[0]
        assert owner in EXTENSIONS, key
    with ZipFile(previous / "patched.apk") as before, ZipFile(current / "patched.apk") as after:
        entries = set(before.namelist())
        assert entries == set(after.namelist())
        resources = {entry for entry in entries if not re.fullmatch(r"classes\d*\.dex", entry) and entry not in PROFILES}
        for entry in resources:
            assert before.read(entry) == after.read(entry), entry
    same = len(old.keys() | new.keys()) - len(changed)
    print(f"{name}: {len(changed)} changed method/class fingerprints in the permitted set, "
          f"{same} identical, {len(resources)} identical APK entries outside DEX and ART profiles.")
    return changed


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("previous_base", "current_base", "previous_splits", "current_splits"):
        parser.add_argument(key, type=Path, help="directory containing patched.apk and methods.tsv")
    args = parser.parse_args()
    base = check("base", args.previous_base, args.current_base)
    splits = check("combined", args.previous_splits, args.current_splits)
    assert base.keys() == splits.keys()
    for method in base:
        # Another independently selectable patch also touches the data transaction.
        if method != "Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;":
            assert base[method] == splits[method], method
