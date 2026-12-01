from pathlib import Path
import re,json,collections
versions=re.findall('case "(.*?)"',Path('src/runtime/SearchBindings.java').read_text())
t=lambda s:s[1:-1].replace('/','.')
name=lambda s:re.split('[( :]',s.split('->')[1])[0]
keys='assist header bindButton slot action helper getButton input bindInput state icon record'.split()
data=collections.defaultdict(list)
lines=(Path('next/mapping.tsv').read_text()+Path('next/oldmap.tsv').read_text()).splitlines()
assert len(lines)==len(versions)==11
for line,ver in zip(lines,versions):
 code,row,cal,h,g,m,i,r,send=line.split('\t')
 slot,action=re.findall(r'L[^;]*;',cal.split('(')[1]);state=m.split('(')[1].split(')')[0]
 args=(t(row) if row!='-' else None,t(cal.split('->')[0]),name(cal),t(slot),t(action),name(h),name(g),t(m.split('->')[0]),name(m),t(state),name(i),t(r))
 data[args].append(ver)
text='package app.zipper.knot;\n\n/** Extracted from LINE release DEX files. Older chat search headers have no assist row. */\nfinal class RoomBindings {\n'
text+=''.join(f'    final String {k};\n' for k in keys)
text+='    RoomBindings('+', '.join('String '+k for k in keys)+') {\n'+''.join('        this.'+k+' = '+k+';\n' for k in keys)+'    }\n    static RoomBindings forVersion(String version) {\n        switch (version) {\n'
for args,vs in data.items():
 text+=''.join(f'            case "{v}":\n' for v in vs)
 text+='                return new RoomBindings('+', '.join(json.dumps(a) for a in args[:6])+',\n                        '+', '.join(json.dumps(a) for a in args[6:])+');\n'
Path('next/src/runtime/RoomBindings.java').write_text(text+'            default: return null;\n        }\n    }\n}\n')
