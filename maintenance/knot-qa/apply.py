import json,sys
from pathlib import Path
for rel, pairs in json.loads((Path(__file__).with_name("fix.json")).read_text()).items():
 p=Path(rel)
 assert not p.is_absolute() and '..' not in p.parts
 t=p.read_text()
 for prev,repl in pairs:
  assert t.count(prev)==1,(rel,prev[:60])
  t=t.replace(prev,repl,1)
 p.write_text(t)
Path('version').write_text('1.0.594\n')
Path('stamp').write_text('2026-12-27T06:18:15\n')
