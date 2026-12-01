from pathlib import Path
import re, json
versions = {'line':'26.19.1','line190':'26.19.0','line182':'26.18.2','line171':'26.17.1','line170':'26.17.0','line160':'26.16.0','line151':'26.15.1','line150':'26.15.0','line140':'26.14.0','line131':'26.13.1','line130':'26.13.0'}
fields='flowOwner flowField connected serviceField freeCall settings key locator locate keyType read write impl emptyType emptyField unitType unitField'.split()
lines=Path('build/bindings.tsv').read_text().splitlines()
assert len(lines)==len(versions)
d={}
for line in lines:
    key,*v=line.split('\t')
    assert len(v)==len(fields) and all(x and x!='null' for x in v)
    d.setdefault(tuple(v),[]).append(versions[key])
out=['package app.zipper.knot;', '', 'final class CallBindings {','    final String '+', '.join(fields)+';', '    private CallBindings('+', '.join('String '+x for x in fields)+') {']
out.extend('        this.'+x+' = '+x+';' for x in fields)
out+=['    }','    static CallBindings forVersion(String version) {','        switch (version) {']
for values,vs in d.items():
    out += ['            case '+json.dumps(v)+':' for v in vs]
    out += ['                return new CallBindings('+', '.join(json.dumps(x) for x in values)+');']
out+=['            default: return null;','        }','    }','}']
Path('src/runtime/CallBindings.java').write_text('\n'.join(out)+'\n')
