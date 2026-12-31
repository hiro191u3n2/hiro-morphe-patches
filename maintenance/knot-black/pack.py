from pathlib import Path as P
import datetime,hashlib,zipfile,copy,re
stamp=P('stamp').read_text().strip()
version=P('version').read_text().strip()
mpp=P('Hiro_Morphe_Patches_v'+version+'.mpp')
catalog='META-INF/hiro-publication/manager-catalog.tsv'
head='META-INF/MANIFEST.MF'
row='app.zipper.knot\tKnot\t'+P("name").read_text().strip()
android=P("base-android.tsv").read_text().splitlines()
def addrow(rows):
 assert len(set(rows))==len(rows) and row not in rows
 return ('\n'.join(sorted([*rows,row]))+'\n').encode()
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp,'w') as new:
 base=old.read(catalog).decode().splitlines()
 assert set(base)<=set(android)
 updates={catalog:addrow(base),'classes.dex':P('merged.dex').read_bytes(),'extensions/knot_pure_black.mpe':P('runtimeDex/classes.dex').read_bytes()}
 assert 'extensions/knot_pure_black.mpe' not in old.namelist()
 for c in P("hostClasses").rglob('*.class'):
  name=c.relative_to('hostClasses').as_posix()
  assert name=='app/hiro/knot/patches/PureBlackPatch.class' and name not in old.namelist()
  updates[name]=c.read_bytes()
 assert len(updates)==4
 header=old.read(head).decode()
 for name,value in [('Version',version),('Timestamp',stamp),('Description','Knot 3.4.0-beta4: restore pure black LINE backgrounds.')]:
  header,n=re.subn('(?m)^'+name+': [^\r\n]+',name+': '+value,header)
  assert n==1
 updates[head]=header.encode()
 for orig in sorted(old.infolist(),key=lambda i:i.header_offset):
  out=copy.copy(orig)
  if orig.filename in updates:
   out.date_time=datetime.datetime.fromisoformat(stamp).timetuple()[:6]
   new.writestr(out,updates[orig.filename],compresslevel=9)
  else:
   old.fp.seek(orig.header_offset)
   out.header_offset=new.fp.tell()
   new.fp.write(old.fp.read(orig._end_offset-orig.header_offset))
   new.start_dir=new.fp.tell()
   new.filelist.append(out)
   new.NameToInfo[out.filename]=out
 for name in sorted(set(updates)-set(old.namelist())):
  out=zipfile.ZipInfo(name,datetime.datetime.fromisoformat(stamp).timetuple()[:6])
  new.writestr(out,updates[name],compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp) as new:
 assert len(new.namelist())==len(set(new.namelist()))==len(set(old.namelist())|set(updates)) and new.testzip() is None
 for k in new.namelist():
  assert new.read(k)==(updates[k] if k in updates else old.read(k)),k
 print('Zip entries verified:',len(new.namelist()), 'added: 2, changed: 3, preserved:', len(new.namelist())-len(updates))
 print(hashlib.sha256(mpp.read_bytes()).hexdigest(),mpp.stat().st_size)
P("outgoing").mkdir(exist_ok=True)
P("outgoing/manager-android-catalog.tsv").write_bytes(addrow(android))
P("outgoing/manager-changes.tsv").write_text("added\tapp.zipper.knot\t"+P("name").read_text().strip()+"\n")
