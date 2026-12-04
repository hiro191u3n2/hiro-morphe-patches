"""Compare unaffected renderer/scroll paths and confirm controls in the compiled resources."""
import os, re, subprocess, sys
from pathlib import Path
from zipfile import ZipFile
from test_home import listing
RESOURCE_FILES={
 'view_day_forecast':('id/index','id/hourly_recycler'),
 'layout_weekly_forecast':(),
 'layout_vertical_long_forecast':(),
 'view_long_forecast':('id/long_forecast',),
 'activity_detail':('id/area_pager','layout/layout_bottom_navigation'),
 'layout_bottom_navigation':('id/headline_text','id/navigation'),
 'fragment_one_area':('id/modules','id/refresh'),
}
def resource_names(apk):
    aapt=os.environ.get('AAPT2','aapt2')
    out=subprocess.check_output([aapt,'dump','resources',apk],text=True)
    mapping={k:v for k,v in re.findall(r'^\s*resource (0x[0-9a-f]+) ([\w/.-]+)',out,re.M)}
    def describe(name):
        raw=subprocess.check_output([aapt,'dump','xmltree','--file',f'res/layout/{name}.xml',apk],text=True)
        return re.sub(r'@?0x[0-9a-f]{8}',lambda m:mapping.get(m[0].lstrip('@'),m[0]),raw)
    return describe
def test(stock,patched):
    parse=resource_names(stock)
    with ZipFile(stock) as old, ZipFile(patched) as new:
        for name,expected in RESOURCE_FILES.items():
            path='res/layout/'+name+'.xml'
            assert old.read(path)==new.read(path),path
            tree=parse(name)
            for witness in expected:assert witness in tree,(name,witness)
    checks={
        # The warning adapter, daily/hourly adapter, weekly adapter, and weekly click/scroll handler.
        'Lklb;':'.*', 'Lx82;':'.*', 'Lof6;':'.*', 'Lrf6;':'.*', 'Luw7;':'invokeSuspend',
        'Lyw7;':'i0','Lj92;':'(u|v|w|x|z)','Ljp/co/yahoo/android/weather/ui/detail/tab/AreaTabView;':'.*',
    }
    for cls,methods in checks.items():
        a=listing(stock,cls,methods);assert a,(cls,methods)
        b=listing(patched,cls,methods);assert a==b,(cls,methods)
    print(f'{len(checks)} preserved renderer/area/scroll bytecode groups, {len(RESOURCE_FILES)} preserved compiled layouts.')
if __name__=='__main__':test(*sys.argv[1:])
