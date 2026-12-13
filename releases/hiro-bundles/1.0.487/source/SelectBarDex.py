"""Extract local test inputs only. DEX inputs stay out of the release."""
import sys, re, zipfile
from pathlib import Path
application = Path(sys.argv[1])
out = Path(sys.argv[2])
out.mkdir(exist_ok=True)
if any(out.glob("classes*.dex")):
    raise SystemExit("Choose a fresh test output directory")
with zipfile.ZipFile(application) as apk:
    for name in apk.namelist():
        if not re.fullmatch(r'classes[0-9]*\.dex',name): continue
        raw=apk.read(name)
        if b'WIDGETS_LIFTED' in raw or b'Lapp/morphe/extension/tiktok/feed/SeeThroughBottomBar;' in raw or b'Lapp/hiro/tiktokfeed/runtime/FeedPosition;' in raw:
            print(out/name)
            (out/name).write_bytes(raw)
