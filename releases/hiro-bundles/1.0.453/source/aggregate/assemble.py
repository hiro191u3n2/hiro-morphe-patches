"""Add a new Morphe patch to a released aggregate; preserve every unrelated ZIP member."""
import argparse, os, subprocess, tempfile, shutil
from datetime import datetime, timezone
from hashlib import file_digest
from pathlib import Path
from zipfile import ZipFile

parser = argparse.ArgumentParser()
for name in ('base', 'component', 'out', 'morphe', 'catalog_java'):
    parser.add_argument(name, type=Path)
parser.add_argument('version')
parser.add_argument('stamp', help='release timestamp in UTC, YYYY-MM-DDTHH:MM:SS')
a = parser.parse_args()
base, component, out, jar, catalog_source = [p.resolve() for p in (a.base, a.component, a.out, a.morphe, a.catalog_java)]
assert out.name == 'Hiro_Morphe_Patches_v'+a.version+'.mpp' and out not in (base, component)
stamp = datetime.strptime(a.stamp,'%Y-%m-%dT%H:%M:%S').replace(tzinfo=timezone.utc)
environment = {**os.environ, 'TZ':'UTC'}
catalog = 'META-INF/hiro-publication/manager-catalog.tsv'
manifest = 'META-INF/MANIFEST.MF'
java = ['java', '-Xmx320m', '-XX:ActiveProcessorCount=2', '-XX:+UseSerialGC']
def run(args, **options):
    return subprocess.run(args, env=environment, check=True, **options)
def check(ok, message):
    if not ok: raise ValueError(message)
with tempfile.TemporaryDirectory(dir=out.parent) as root:
    tmp = Path(root)
    candidate = tmp/out.name
    tree = tmp/'members'
    tree.mkdir()
    def entry(name, data):
        file = tree/name
        file.parent.mkdir(exist_ok=True, parents=True)
        file.write_bytes(data)
        os.utime(file, times=(stamp.timestamp(), stamp.timestamp()))
    def update(names):
        run(['zip','-q','-X',candidate,*names], cwd=tree)
    run([*java,'-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-cp',jar,'-d',tmp,catalog_source])
    def rows(apk):
        return run([*java,'-cp',str(tmp)+os.pathsep+str(jar),'BundleCatalog',apk],capture_output=True).stdout
    added_rows = rows(component).splitlines()
    pkg = b'io.github.jd1378.otphelper'
    check(added_rows and all(line.split(b'\t')[:2]==[pkg, b'Copy SMS Code'] for line in added_rows), 'Unexpected added catalog rows: '+repr(added_rows))
    with ZipFile(base) as old, ZipFile(component) as new:
        original_catalog = old.read(catalog).splitlines()
        check(not any(line.split(b'\t')[0]==pkg for line in original_catalog), 'Base already contains this app')
        lines = old.read(manifest).decode().splitlines()
        def use_manifest(field, value):
            idx = [i for i, l in enumerate(lines) if l.startswith(field+': ')]
            check(len(idx)==1, 'Missing manifest field '+field)
            lines[idx[0]] = field+': '+value
        use_manifest('Version', a.version)
        use_manifest('Timestamp', a.stamp)
        use_manifest('Description', 'Copy SMS Code compatibility fixes.')
        entry(manifest, ('\r\n'.join(lines)+'\r\n').encode())
        names = []
        for info in new.infolist():
            n = info.filename
            if info.is_dir() or n in {manifest,'classes.dex',catalog} or n.startswith('META-INF/') and n.endswith('.kotlin_module'): continue
            check((n.endswith('.class') or n.startswith('extensions/') and n.endswith('.mpe')) and not n.startswith('/') and '..' not in Path(n).parts, 'Unexpected component member '+n)
            check(n not in names and n not in old.namelist(), 'Duplicate existing member '+n)
            names.append(n)
            entry(n, new.read(n))
        check(any(n.endswith('.class') for n in names), 'Missing backend provider')
        (tmp/'old.dex').write_bytes(old.read('classes.dex')); (tmp/'added.dex').write_bytes(new.read('classes.dex'))
        run([*java,'-cp',jar,Path(__file__).resolve().with_name('AddProviders.java'),tmp/'old.dex',tmp/'added.dex',tree/'classes.dex'])
        os.utime(tree/'classes.dex',times=(stamp.timestamp(),stamp.timestamp()))
        shutil.copyfile(base, candidate)
        update(sorted(names+[manifest,'classes.dex']))
        result = rows(candidate)
        check(set(result.splitlines())==set(original_catalog+added_rows),'Aggregate catalog does not match released selections + new component')
        entry(catalog,result)
        update([catalog])
        with ZipFile(candidate) as full:
            check(full.testzip() is None and len(full.namelist())==len(set(full.namelist())), 'Invalid aggregate ZIP')
            check(set(full.namelist())==set(old.namelist())|set(names),'Unintended added or removed members')
            for n in old.namelist():
                if n not in {catalog,manifest,'classes.dex'}: check(full.read(n)==old.read(n), 'Unintended modification to '+n)
            check(full.read(catalog)==result,'Catalog mismatch')
    candidate.replace(out)
with out.open('rb') as f: print(out, file_digest(f,'sha256').hexdigest())
for row in added_rows: print(row.decode())
