"""Replace the Copy SMS Code component while preserving the released Hiro aggregate."""
import argparse, os, subprocess, tempfile, shutil
from datetime import datetime, timezone
from hashlib import file_digest
from pathlib import Path
from zipfile import ZipFile

parser=argparse.ArgumentParser()
for arg in ('base','component','out','morphe','catalog_java'): parser.add_argument(arg,type=Path)
parser.add_argument('version');parser.add_argument('stamp')
a=parser.parse_args();base,component,out,jar,catalog_source=map(Path.resolve,(a.base,a.component,a.out,a.morphe,a.catalog_java))
assert out.name==f'Hiro_Morphe_Patches_v{a.version}.mpp' and out not in (base,component)
stamp=datetime.strptime(a.stamp,'%Y-%m-%dT%H:%M:%S').replace(tzinfo=timezone.utc)
manifest='META-INF/MANIFEST.MF';catalog='META-INF/hiro-publication/manager-catalog.tsv';ext='extensions/copysms.mpe';prefix='app/hiro/copysms/'
expected='io.github.jd1378.otphelper\tCopy SMS Code\tAndroid 17のコード受信・コピーを修正'
java=['java','-Xmx240m','-XX:ActiveProcessorCount=2','-XX:+UseSerialGC']; env={**os.environ,'TZ':'UTC'}
def run(*args,**opt): return subprocess.run(list(args),env=env,check=True,**opt)
def check(value,msg):
    if not value: raise ValueError(msg)
def scoped(n):return n.startswith(prefix) and n.endswith('.class')
with tempfile.TemporaryDirectory(dir=out.parent) as w:
    tmp=Path(w);members=tmp/'members';members.mkdir();candidate=tmp/out.name
    def write(n,data):
        p=members/n;p.parent.mkdir(exist_ok=True,parents=True);p.write_bytes(data);os.utime(p,times=(stamp.timestamp(),stamp.timestamp()))
    run(*java,'-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-cp',jar,'-d',tmp,catalog_source)
    def rows(archive):return run(*java,'-cp',str(tmp)+os.pathsep+str(jar),'BundleCatalog',archive,capture_output=True).stdout
    check(rows(component).decode().splitlines()==[expected],'Standalone selectable patch does not match')
    with ZipFile(base) as old, ZipFile(component) as new:
        original=set(old.namelist());jvm_catalog=old.read(catalog)
        check(expected in jvm_catalog.decode().splitlines(),'Previous selectable patch not in bundle')
        names=set()
        for info in new.infolist():
            n=info.filename
            if info.is_dir() or n in {manifest,'classes.dex',catalog} or n.startswith('META-INF/') and n.endswith('.kotlin_module'):continue
            check((scoped(n) or n==ext) and '..' not in Path(n).parts and n not in names, 'Unexpected component entry '+n);names.add(n)
            if n not in original or new.read(n)!=old.read(n):write(n,new.read(n))
        check(ext in names and any(scoped(n) for n in names),'Incomplete component')
        obsolete=sorted(n for n in original if scoped(n) and n not in names)
        (tmp/'old.dex').write_bytes(old.read('classes.dex'));(tmp/'new.dex').write_bytes(new.read('classes.dex'))
        run(*java,'-cp',jar,Path(__file__).resolve().with_name('ReplaceProviders.java'),tmp/'old.dex',tmp/'new.dex',tmp/'combined.dex')
        combined=(tmp/'combined.dex').read_bytes()
        if combined!=old.read('classes.dex'):write('classes.dex',combined)
        check(obsolete or any(p.is_file() and p.name!='classes.dex' for p in members.rglob('*')), 'No implementation or extension change')
        lines=old.read(manifest).decode().splitlines(); values={'Version':a.version,'Timestamp':a.stamp,'Description':'Copy SMS Code compatibility fixes.'}
        check(all(sum(l.startswith(k+': ') for l in lines)==1 for k in values), 'Existing manifest malformed')
        text=[l.split(': ',1)[0]+': '+values[l.split(': ',1)[0]] if l.split(': ',1)[0] in values else l for l in lines]
        write(manifest,('\r\n'.join(text)+'\r\n').encode());shutil.copyfile(base,candidate)
        if obsolete:run('zip','-q','-d',candidate,*obsolete)
        changed=sorted(p.relative_to(members).as_posix() for p in members.rglob('*') if p.is_file())
        run('zip','-q','-X',candidate,*changed,cwd=members)
        check(rows(candidate)==jvm_catalog,'Changed Manager catalog')
        with ZipFile(candidate) as z:
            check(z.testzip() is None and len(z.namelist())==len(set(z.namelist())),'Aggregate ZIP error')
            check(set(z.namelist())==(original|names)-set(obsolete),'Unintended member inventory changes')
            for n in z.namelist():
                check(z.read(n)==((members/n).read_bytes() if n in changed else old.read(n)), 'Unintended member contents '+n)
            check(z.read(ext)==new.read(ext) and z.read(catalog)==jvm_catalog,'Aggregate extension or catalog mismatch')
    candidate.replace(out)
with out.open('rb') as fp:print(out, file_digest(fp,'sha256').hexdigest())
