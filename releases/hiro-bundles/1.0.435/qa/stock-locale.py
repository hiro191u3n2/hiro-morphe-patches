# Mirror the three checked DEX edits on stock Java for Robolectric's JVM.
from pathlib import Path
import subprocess as sp,re,os
b=Path('next/build/testsrc/app/zipper/knot')
t=(Path(os.environ['K'])/'utils/ModuleResources.java').read_text()
t=t.replace("import app.zipper.knot.Knot;", "import app.zipper.knot.Knot;\nimport app.zipper.knot.LocaleSource;")
assert t.count('    warmup();')==1
t=t.replace('    warmup();','    if (!LocaleSource.pin(hostContext)) warmup();')
p=t.index('  public static void invalidate()')
t=t[:p]+t[p:].replace('    }\n  }','    }\n    resources();\n  }',1)
t=t.replace('ApplicationInfo info = applicationInfo(host);','ApplicationInfo info = app.zipper.knot.LocaleSource.info(host);')
(b/'utils/ModuleResources.java').write_text(t)
res=sp.check_output(['deps/aapt2','dump','resources',os.environ['KNOT']],text=True)
names={k:re.search(r'resource (0x[0-9a-f]+) string/'+k+r'\b',res).group(1) for k in ('language_name','common_close')}
(b/'R.java').write_text('package app.zipper.knot; public class R {public static class string {'+''.join('public static final int '+k+'='+v+';' for k,v in names.items())+'}}')
