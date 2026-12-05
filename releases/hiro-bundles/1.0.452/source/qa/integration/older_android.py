"""Run the widget regression cases on the supported API 32–35 framework jars.

Set ROBO_CLASSPATH, ROBO_SDK_DIR, ANDROID_ALL and WEATHER_APK as for qa/run-platform.sh.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

CASES = {
    'sizes': ('qa/sizes/HostSizesTest.java', 'qa/sizes/run-sizes.sh'),
    'area': ('qa/schedule/area/AreaRecoveryTest.java', 'qa/schedule/test-area.sh'),
    'schedule': ('qa/schedule/ScreenRefreshTest.java', 'qa/schedule/test-schedule.sh'),
    'offline': ('qa/offline/OfflineDrawTest.java', 'qa/offline/run-offline.sh'),
    'resolution': ('qa/data/ResolutionOrderTest.java', 'qa/data/run-resolution.sh'),
}


def run(source, logs, case, api):
    test, script = CASES[case]
    with tempfile.TemporaryDirectory() as directory:
        root = Path(directory)
        shutil.copytree(source/'qa', root/'qa')
        (root/'src').symlink_to(source/'src', target_is_directory=True)
        suite = root/test
        # Keep all fixtures and assertions. Only the selected framework version changes.
        content, count = re.subn(r'sdk\s*=\s*\{\s*36\s*,\s*37\s*\}', f'sdk={{{api}}}', suite.read_text())
        if count != 1:
            raise ValueError(f'Expected exactly one platform selection in {test}')
        suite.write_text(content)
        proc = subprocess.run(['bash', str(root/script)], cwd=root, text=True,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (logs/f'{case}-{api}.log').write_text(proc.stdout)
        result = re.search(r'OK \((\d+) tests?\)', proc.stdout)
        passed = proc.returncode == 0 and result is not None
        print(f'{case} API {api}: {result.group(0) if passed else "FAILED"}', flush=True)
        return passed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('logs', type=Path)
    parser.add_argument('groups', nargs='+', choices=list(CASES))
    args = parser.parse_args()
    source = args.source.resolve()
    logs = args.logs.resolve()
    logs.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=2) as executor:
        jobs = [executor.submit(run, source, logs, case, api)
                for case in args.groups for api in range(32, 36)]
        results = [job.result() for job in jobs]
    if not all(results):
        raise SystemExit(1)


if __name__ == '__main__':
    main()
