set -euo pipefail
cd candidate
d=$(find "$ANDROID_HOME/build-tools" -name dexdump -type f |sort -V|tail -1)
python3 - "$d" <<'PY'
import zipfile,re,subprocess,sys,pathlib
def scan(z,pat,methods):
 for n in z.namelist():
  if not n.endswith(('.dex','.mpe')) or not re.search(pat,n):continue
  blob=z.read(n)
  pathlib.Path("look.dex").write_bytes(blob)
  code=subprocess.check_output([sys.argv[1],'-d','look.dex']).decode("utf8","replace")
  for cls in code.split('Class descriptor  : '):
   c=cls.split('\n')[0]
   for key,pattern in methods.items():
    if not re.search(key,c):continue
    for part in re.split(r'(?m)^    #[0-9]+\s+:',cls):
     m=re.search(r"name\s+: '([^']+)'",part)
     if not m or not re.search(pattern,m[1]) or 'insns size' not in part:continue
     print(c,m[1],re.search(r'type\s+: (.+)',part)[1],re.search(r'registers\s+: (.+)',part)[1])
     lines=[s.split('|',1)[1].rsplit(' // ',1)[0] for s in part.splitlines() if '|' in s and re.search(r'\|[\da-f]+:',s)]
     for i,s in enumerate(lines):
      if key=='ColdStart' and not re.search('const-string|if-|[Vv]ersion|\.size|mapping|const/16',s):continue
      print(i,s.replace('Lapp/zipper/knot/','@').replace('Ljava/lang/String;','S'))
scan(zipfile.ZipFile("original.apk"),r'^classes',{'UnsendProtector;':'handleViewHolderBinding|applyUnsendIndicator','MessageReadSheet;':'^show$','TimestampBadges;':'^set$|clear'})
scan(zipfile.ZipFile("old.mpp"),'knot_.*(recall|cold|startup)',{'RecallRows;':'^show$|^reset$','ColdStart':'^(install|init|valid|supports|apply|load|check|accept|start)$'})
PY
javap -c -p raw/app/hiro/knot/patches/ColdStartPatch.class |grep -E 'String 3\.|String .*(ersion|arget|ield|ap|old|onfig)|sipush ' |head -60 || :
