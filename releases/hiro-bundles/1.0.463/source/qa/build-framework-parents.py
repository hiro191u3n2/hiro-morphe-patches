"""Create DEX definitions for the small subset of platform ancestor classes used in the bytecode link audit."""
import argparse
import subprocess
from pathlib import Path
from zipfile import ZipFile

p=argparse.ArgumentParser(description=__doc__)
p.add_argument("tools",type=Path)
p.add_argument("out",type=Path)
a=p.parse_args()
a.out.mkdir(exist_ok=True, parents=True)
included = ["android/content/ContentProvider","android/appwidget/AppWidgetProvider","android/content/BroadcastReceiver",
            "android/content/BroadcastReceiver$PendingResult","java/lang/Object","java/lang/Enum","java/lang/Thread",
            "java/lang/Throwable","java/lang/Exception","java/lang/RuntimeException"]
jar = a.out/"platform-parents.jar"
with ZipFile(a.tools/"android.jar") as android, ZipFile(a.tools/"java-base.jar") as jvm, ZipFile(jar,"w") as out:
    for name in included:
        key = name+".class"
        out.writestr(key,(android if key in android.namelist() else jvm).read(key))
subprocess.run(["java","-Xmx240m","-cp",a.tools/"r8-8.7.18.jar","com.android.tools.r8.D8","--no-desugaring","--min-api","32",
               "--lib",a.tools/"android.jar","--lib",a.tools/"java-base.jar","--output",a.out,jar],check=True)
