from pathlib import Path
group = {}
for line in Path('build/bindings.tsv').read_text().splitlines():
    apk, *names = line.split()
    digits = apk[4:] or '191'
    version = '26.' + digits[:2] + '.' + digits[2:]
    group.setdefault(tuple(names), []).append(version)
assert sum(map(len, group.values())) == 11
cases = []
for names, versions in group.items():
    cases.extend('            case "' + version + '":' for version in versions)
    cases.append('                return new String[] {' + ', '.join('"'+n+'"' for n in names) + '};')
Path('src/runtime/TalkOrderBindings.java').write_text('''package app.zipper.knot;

final class TalkOrderBindings {
    static String[] forVersion(String version) {
        if (version == null) return null;
        switch (version) {
''' + '\n'.join(cases) + '''
            default: return null;
        }
    }
}
''')
