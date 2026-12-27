from pathlib import Path as P
import datetime,hashlib,zipfile,copy,sys,re
stamp=P('stamp').read_text().strip()
version=P('version').read_text().strip()
mpp=P('Hiro_Morphe_Patches_v'+version+'.mpp')
catalog='META-INF/hiro-publication/manager-catalog.tsv'
head='META-INF/MANIFEST.MF'
row='app.zipper.knot\tKnot\tKnotの設定・検索・通知処理を軽量化'
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp,'w') as new:
 updates={'classes.dex':P('android340.dex').read_bytes()}
 for f in sorted(P('migrated').rglob('*.class')):updates[str(f.relative_to('migrated'))]=f.read_bytes()
 for part in ('chat_rows','chat_dots','contact_marks'):
  key='extensions/knot_'+part+'.mpe'
  updates[key]=P('runtimeDex',part,'classes.dex').read_bytes()
  assert updates[key]!=old.read(key),key
 header=old.read(head).decode()
 for name,value in [('Version',version),('Timestamp',stamp),('Description','Knot 3.4.0-beta1 support and chat list clipping.')]:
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
   new.filelist.append(out);new.NameToInfo[out.filename]=out
 for name in sorted(set(updates)-set(old.namelist())):
  out=zipfile.ZipInfo(name,datetime.datetime.fromisoformat(stamp).timetuple()[:6])
  new.writestr(out,updates[name],compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
with zipfile.ZipFile('old.mpp') as old,zipfile.ZipFile(mpp) as new:
 assert len(new.namelist())==len(set(new.namelist()))==len(set(old.namelist())|set(updates)) and new.testzip() is None
 for k in new.namelist():
  assert new.read(k)==(updates[k] if k in updates else old.read(k)),k
 print('All zip entries checked:',len(new.namelist()))
 print(hashlib.sha256(mpp.read_bytes()).hexdigest(),mpp.stat().st_size)
