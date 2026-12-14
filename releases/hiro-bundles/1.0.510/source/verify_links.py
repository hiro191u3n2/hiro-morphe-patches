#!/usr/bin/env python3
"""Inspect binary AndroidManifest.xml and check Instagram link intent filters, without loading APK code."""
from zipfile import ZipFile
from xml.etree import ElementTree as ET
from struct import unpack_from
import sys

RECEIVER = 'com.instagram.url.UrlHandlerActivity'
LAUNCHER = 'com.instagram.url.UrlHandlerLauncherActivity'
ANDROID = 'http://schemas.android.com/apk/res/android'

# Framework resource IDs ensure Android reads the injected attributes even if their
# string names look valid when the manifest is decoded to text.
ATTR_IDS = dict(allow=16844430, autoVerify=16844014, host=16842792,
                name=16842755, path=16842794, pathPattern=16842796,
                pathPrefix=16842795, scheme=16842791)

def manifest(path):
    with ZipFile(path) as z:
        b = z.read('AndroidManifest.xml')
    def u16(at):
        return unpack_from('<H', b, at)[0]
    def u32(at):
        return unpack_from('<I', b, at)[0]
    def readstr(pos):
        if flags & 0x100:
            pos += 2 if b[pos] & 0x80 else 1
            n = b[pos]
            pos += 1
            if n & 0x80:
                n = ((n & 0x7f) << 8) | b[pos]
                pos += 1
            return b[pos:pos+n].decode('utf-8','replace')
        n = u16(pos)
        pos += 2
        if n & 0x8000:
            n = ((n & 0x7fff) << 16) | u16(pos)
            pos += 2
        return b[pos:pos+2*n].decode('utf-16le')
    assert u16(0) == 3
    strings = []
    ids = []
    xml = ET.TreeBuilder()
    i = u16(2)
    while i < u32(4):
        tag, h, size = unpack_from('<HHI', b, i)
        assert 8 <= h <= size <= len(b)-i
        if tag == 1:
            flags = u32(i+16)
            offset = i+u32(i+20)
            strings = [readstr(offset+u32(i+h+j*4)) for j in range(u32(i+8))]
        elif tag == 0x180:
            ids = [u32(j) for j in range(i+h, i+size, 4)]
        elif tag == 0x102:
            name = strings[u32(i+h+4)]
            attributes = {}
            off, stride, count = unpack_from('<HHH', b, i+h+8)
            for j in range(count):
                a = i+h+off+j*stride
                ns, idx, raw, _, _, typ, val = unpack_from('<IIIHBBI', b, a)
                key = strings[idx]
                if key in ATTR_IDS and name in ('intent-filter', 'uri-relative-filter-group', 'data', 'action', 'category'):
                    assert ns != 0xffffffff and strings[ns] == ANDROID, (name, key, ns)
                    assert idx < len(ids) and ids[idx] == ATTR_IDS[key], (name, key, idx)
                    if key == "allow" or key == "autoVerify":
                        assert typ == 18, (key, typ)
                if ns != 0xffffffff:
                    if strings[ns] != ANDROID:
                        key = '{' + strings[ns] + '}' + key
                if typ == 3:
                    val = strings[val]
                elif typ == 18:
                    val = 'true' if val else 'false'
                elif raw != 0xffffffff:
                    val = strings[raw]
                else:
                    val = str(val)
                attributes[key] = val
            xml.start(name, attributes)
        elif tag == 0x103:
            xml.end(strings[u32(i+h+4)])
        i += size
    return xml.close()

def activity(root, name):
    found = [a for a in root.findall('application/activity') if a.get('name') == name]
    assert len(found) == 1, (name, len(found))
    return found[0]

SITES = {'www.instagram.com','instagram.com'}
OTHER = {'applink.instagram.com','familycenter.instagram.com','aistudio.instagram.com'}
ALL = SITES | OTHER
PREFIXES = ('/p/', '/reel/')

def signature(node):
    return node.tag, tuple(sorted(node.attrib.items())), tuple(map(signature,node))

def data_values(node, attr):
    return {d.get(attr) for d in node.findall('data') if d.get(attr) is not None}

def check_filter(f, schemes, hosts, path=None, groups=()):
    assert f.attrib == {'autoVerify':'true'}, f.attrib
    assert [a.get('name') for a in f.findall('action')] == ['android.intent.action.VIEW']
    assert {c.get('name') for c in f.findall('category')} == {
        'android.intent.category.DEFAULT', 'android.intent.category.BROWSABLE'}
    expected = [('scheme', s) for s in schemes] + [('host', h) for h in hosts]
    if path is not None:
        expected.append(('path', path))
    assert all(len(d.attrib) == 1 for d in f.findall('data'))
    assert sorted(a for d in f.findall('data') for a in d.attrib.items()) == sorted(expected)
    parsed = []
    for g in f.findall('uri-relative-filter-group'):
        assert len(g) == 1 and g[0].tag == 'data' and len(g[0].attrib) == 1
        parsed.append((g.get('allow'), *next(iter(g[0].attrib.items()))))
    assert parsed == list(groups), parsed

def verify(before, after):
    for m in (before, after):
        assert m.get('package') == 'com.instagram.android'
        assert m.get('versionName') == '458.0.0.58.163'
        assert m.get('versionCode') == '386421780'
        for n in (LAUNCHER,RECEIVER):
            a=activity(m,n)
            assert a.get('exported') == 'true' and a.get('permission') is None
            assert a.get('enabled') == activity(before,n).get('enabled')
    old_launcher = activity(before,LAUNCHER)
    old_receiver = activity(before,RECEIVER)
    assert not old_receiver.findall('intent-filter')
    original = [f for f in old_launcher.findall('intent-filter') if data_values(f,'host') & ALL]
    assert len(original) == 1
    check_filter(original[0], {'http','https'}, ALL)
    old_launcher.remove(original[0])
    launcher = activity(after,LAUNCHER)
    receiver = activity(after,RECEIVER)
    assert len(receiver.findall('intent-filter')) == 1
    check_filter(receiver.find('intent-filter'), {'https'}, SITES,
                 'unreachable-relative-path', [('true','pathPrefix',p) for p in PREFIXES])
    expected = (({'http'}, ALL, []), ({'https'}, OTHER, []),
                ({'https'}, SITES, [('false','pathPrefix',p) for p in PREFIXES] + [('true','pathPattern','.*')]))
    for schemes,hosts,groups in expected:
        fs = [f for f in launcher.findall('intent-filter')
              if data_values(f,'scheme') == schemes and data_values(f,'host') == hosts]
        assert len(fs) == 1
        check_filter(fs[0], schemes, hosts, groups=groups)
        launcher.remove(fs[0])
    assert [signature(f) for f in launcher.findall('intent-filter')] == [signature(f) for f in old_launcher.findall('intent-filter')]
    print('PASS Instagram 458.0.0.58.163 (386421780) manifest. HTTPS post/Reel rules and exclusions, profile fallback, '
          'HTTP, all 5 hosts, original non-target launcher filters, Android attribute IDs, export and enablement flags.')

if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('Run Python without -O to enable checks.')
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python3 verify_links.py original-base.apk patched.apk')
    verify(manifest(sys.argv[1]), manifest(sys.argv[2]))
