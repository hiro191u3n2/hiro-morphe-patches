"""Verify the card's stock update paths and live integration in the provided signed APK."""
import os
import subprocess
import sys


def listing(owner, method):
    result = subprocess.check_output(
        ["java", "-XX:-UsePerfData", "-Xmx140m", "-cp", os.environ["SCAN_CP"], "Scan",
         sys.argv[1], owner, method], text=True)
    assert result.strip(), (owner, method)
    return result


def ordered(text, *refs):
    previous = -1
    for ref in refs:
        at = text.index(ref, previous + 1)
        assert at > previous, ref
        previous = at


worker = listing("Lq66;", "d")
ordered(worker, "Ll66;->b(", "LHiroSunset;->beginResolution(", "Lq66;->d:Lr99;", "Lr99;->k(", "LHiroSunset;->select(",
        "Lys3;->a(",
        "LHiroSunset;->capture(", "Lj0c;->a(", "Liu0;-><init>(", "Ll66;->f(")
# Read the stock JSON descriptor and mapping, including both independent timestamps.
daily_json = listing("Lbt3;", "<clinit>")
ordered(daily_json, "ForecastResponse.Day", " date", " refTime", " sunrise", " sunset")
mapping = listing("Lc62;", "invokeSuspend")
ordered(mapping, "Lvi;->a:Loi;", "Loi;->a:Ljava/lang/String;", "Loi;->b:Ljava/lang/String;",
        "Lro9;->x(", "Lsh;-><init>(")
ordered(mapping, "Ldt3;->a:Ljava/lang/String;", "Ldt3;->b:Ljava/lang/String;", "Lz72;->i(",
        "Ldt3;->j:Ljava/lang/String;", "Lgu3;->a(", "Lgq3;-><init>(")
resolver = listing("Lr99;", "m")
ordered(resolver, "CHECK_CAST 7 Lb10;", "Lsm0;->getCompletion()", "MOVE_RESULT_OBJECT 1",
        "LHiroSunset;->cachedArea(", "Lb10;->d()Z")
assert "INVOKE_STATIC 3,2,0,0,0 LHiroSunset;->beginResolution" in worker
assert "INVOKE_STATIC 5,2,3,0,0 LHiroSunset;->select" in worker
native = listing("Liu0;", "invokeSuspend")
ordered(native, "LHiroLiveObservations;->begin(", "Lja7;->c:Ljava/lang/String;",
        "Lja7;->h:I", "LHiroLiveObservations;->conditionApplied(",
        "Lja7;->g:Lvh;", "LHiroLiveObservations;->finish(")
assert native.count("LHiroLiveObservations;->") == 3
bridge = listing("LHiroLiveWeatherCard;", "show")
ordered(bridge, "LHiroSunset;->matchesDisplayArea(", "LHiroSunset;->readAt(")
clock = listing("LHiroLiveGlanceClock;", "stateAt")
ordered(clock, "LHiroSunset;->matchesDisplayArea(", "LHiroSunset;->readAt(")
read = listing("LHiroSunset;", "readAt")
ordered(read, "Lja7;->c:Ljava/lang/String;", "LHiroSunset;->matchesCurrent(", "Landroid/content/SharedPreferences;->getString(")
assert "LHiroSunset;->revisionOf(" in read
capture = listing("LHiroSunset;", "captureAt")
assert "Ljava/time/LocalDateTime;->isAfter(" in capture
assert "Lgq3;->b:Li86;" in capture
print("Verified live municipality resolution, both stock data requests, Glance transaction, primary-card binding and forecast revision guards.")
