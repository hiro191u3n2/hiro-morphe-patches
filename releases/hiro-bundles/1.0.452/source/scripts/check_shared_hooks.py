"""Validate complete instructions and jump targets in the two methods shared by independent options."""
import subprocess
import sys

CARD = "LHiroSunset;->"
OLD_SELECT = CARD + "select(Landroid/content/Context;Lb10;)V"
NEW_SELECT = CARD + "select(Landroid/content/Context;Lb10;Ljava/lang/Object;)V"

def trace(apk, owner, method):
    result = subprocess.run(["java", "-XX:-UsePerfData", "-Xmx160m", "-XX:+UseSerialGC", "-cp", sys.argv[1], "Scan",
                             apk, owner, method], text=True, capture_output=True, check=True)
    rows = []
    for line in result.stdout.splitlines():
        address, instruction = line.split(" ", 1)
        op, _, target = instruction.strip().partition(" j=")
        rows.append([int(address), op.rstrip(), int(target) if target else None])
    assert rows
    return rows

def normalized(rows, removed):
    keep = [row for i, row in enumerate(rows) if i not in removed]
    labels = {row[0]: i for i, row in enumerate(keep)}
    # A retained branch must land on the same original instruction. No newly inserted
    # call may be a new landing site: this patch uses stock fall-through anchors.
    return [(op, labels[target] if target is not None else None) for _,op,target in keep]

def unique(rows, suffix):
    hits = [i for i, row in enumerate(rows) if row[1].endswith(suffix)]
    assert len(hits) == 1, (suffix, hits)
    return hits[0]

def compare(before_apk, after_apk):
    for owner, name in (("Lq66;", "d"), ("Lr99;", "m")):
        before = trace(before_apk, owner, name)
        after = trace(after_apk, owner, name)
        if owner == "Lq66;":
            begin = unique(after, CARD + "beginResolution(Ljava/lang/Object;Lja7;)V")
            assert after[begin][1].startswith("INVOKE_STATIC 3,2,0,0,0 ")
            # Executed after the stock write of state and before the schedule option's screen guard.
            area = unique(after, "Lq66;->d:Lr99;")
            native = unique(after, "Lr99;->k(Ld2d;Lcu1;)Ljava/lang/Object;")
            assert abs(area - begin) == 1 and begin < native
            assert all("LHiroLiveSchedule;->interactive" not in row[1] for row in after[area-1:begin+1])
            assert not any(target is not None and after[begin][0] < target <= after[native][0]
                           for _,_,target in after[:begin])
            selected = unique(after, NEW_SELECT)
            assert after[selected][1] == "INVOKE_STATIC 5,2,3,0,0 " + NEW_SELECT
            after[selected][1] = "INVOKE_STATIC 5,2,0,0,0 " + OLD_SELECT
            removed = {begin}
        else:
            cached = unique(after, CARD + "cachedArea(Ljava/lang/Object;Lb10;)V")
            assert after[cached-3][1] == "CHECK_CAST 7 Lb10;"
            assert after[cached-2][1] == "INVOKE_VIRTUAL 0,0,0,0,0 Lsm0;->getCompletion()Lau1;"
            assert after[cached-1][1] == "MOVE_RESULT_OBJECT 1"
            assert after[cached][1].startswith("INVOKE_STATIC 1,7,0,0,0 ")
            assert after[cached+1][1] == "INVOKE_VIRTUAL 7,0,0,0,0 Lb10;->d()Z"
            removed = {cached-2, cached-1, cached}
        assert normalized(before, set()) == normalized(after, removed), (owner, name, after_apk)
        print(f"{owner}.{name} preserves {len(before)} original instructions and their branch targets in {after_apk}")

if __name__ == "__main__":
    compare(sys.argv[2],sys.argv[3])
