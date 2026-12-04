#!/usr/bin/env python3
"""Run the observed Yahoo 11.39.0 DEX sizing branches. Only display decisions are replayed."""
import argparse
import math
import re
import shutil
import struct
import subprocess
import tempfile
import zipfile
from pathlib import Path

SELECTED = {'wi1.A', 'wi1.r', 'sf4.i', 'y66.invoke', 'x66.invoke', 'ki3.invoke'}
LINE = re.compile(r'^([\da-f]+): (\S+)(?: (.*?))?(?: //.*)?$')

def disassemble(apk, dexdump):
    methods = {}
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as bundle:
        for member in bundle.namelist():
            if not re.fullmatch(r'classes\d*\.dex', member):
                continue
            dst = Path(tmp) / member
            with bundle.open(member) as packed, dst.open('wb') as out:
                shutil.copyfileobj(packed, out)
            proc = subprocess.Popen([dexdump, '-n', '-d', str(dst)], stdout=subprocess.PIPE, text=True, errors='replace')
            current = None
            for line in proc.stdout:
                if '|' not in line:
                    continue
                body = line.split('|', 1)[1].strip()
                if body.startswith('['):
                    name = body.split('] ', 1)[1].split(':', 1)[0]
                    current = methods.setdefault(name,{}) if name in SELECTED else None
                    continue
                if current is not None:
                    ins = LINE.match(body)
                    if ins:
                        current[int(ins[1], 16)] = (ins[2], ins[3] or '')
            if proc.wait():
                raise RuntimeError('dexdump failed')
    assert methods.keys() == SELECTED, methods.keys()
    return methods

def float32(bits):
    return struct.unpack('<f', struct.pack('<I', bits & 0xffffffff))[0]

class VM:
    def __init__(self, code, regs=None):
        self.code = code
        self.regs = regs or {}
        self.last = None

    def execute(self, start=0, stop=lambda pc, op, operand, vm: False):
        pcs = list(self.code)
        i = pcs.index(start)
        while i < len(pcs):
            pc = pcs[i]
            i += 1
            op, operand = self.code[pc]
            if stop(pc, op, operand, self):
                return self.last
            args = operand.split(', ')
            if op.startswith('if-'):
                v = self.regs[args[0]]
                cond = {'if-eqz': lambda:v is None or v == 0, 'if-gtz':lambda:v>0, 'if-lez':lambda:v<=0, 'if-gez':lambda:v>=0, 'if-ltz':lambda:v<0}[op]()
                if cond:
                    i = pcs.index(int(args[-1],16))
            elif op == 'iget-wide':
                self.regs[args[0]] = self.regs[args[1]]
            elif op.startswith('const'):
                raw = int(args[1].split()[1])
                self.regs[args[0]] = float32(raw) if op=='const/high16' else raw
            elif op.startswith('invoke-'):
                vv = re.findall(r'v\d+', operand.split('}',1)[0])
                val = [self.regs.get(r) for r in vv]
                target = operand.split('}, ')[1]
                if target.startswith('Lbu2;.a:'):
                    self.last = val[0][1]
                elif target.startswith('Lbu2;.b:'):
                    self.last = val[0][0]
                elif target.startswith('Lyt2;.a:'):
                    a,b = val
                    self.last = 0 if math.isnan(a) or math.isnan(b) else (a>b)-(a<b)
                elif target.startswith('Lid5;.g:'):
                    value, lower, upper = val
                    self.last = min(max(value,lower), upper)
                else:
                    raise ValueError(target)
            elif op.startswith('move-result'):
                self.regs[args[0]] = self.last
            elif op in ('sub-float/2addr','div-float/2addr'):
                a,b = args
                self.regs[a] = self.regs[a]-self.regs[b] if op=='sub-float/2addr' else self.regs[a]/self.regs[b]
            elif op=='float-to-int':
                self.regs[args[0]]=int(self.regs[args[1]])
            elif op=='sget-object':
                self.regs[args[0]]=None
            elif op=='return':
                return int(self.regs[args[0]])
            else:
                raise ValueError((pc,op,operand))
        raise AssertionError('unexpected method end')

def find(code, match):
    hits = [(pc,op,operand) for pc,(op,operand) in code.items() if match(op,operand)]
    assert len(hits)==1,hits
    return hits[0]

def height_block(code, size, regs=None):
    pc, _, operand=find(code,lambda op,args:'Lbu2;.a:(J)F' in args)
    regs=dict(regs or {})
    regs[re.search(r'v\d+',operand)[0]]=size
    return pc,VM(code,regs)

def render(methods, size, metrics):
    columns = VM(methods['wi1.A'], {'v2':size}).execute()
    pc, vm = height_block(methods['wi1.r'],size,{'v3':1})
    row_clamp, _, _ = find(vm.code, lambda op, arg: 'Lid5;.g:(III)I' in arg)
    rows = vm.execute(pc, lambda n, op, arg, v: n > row_clamp and op == 'move-result')
    pc, vm=height_block(methods['y66.invoke'],size)
    compare = vm.execute(pc, lambda n, op, arg, v: op == 'if-ltz')
    return columns,rows,compare>=0,metrics[:columns*rows]

def text_sizes(methods, name):
    high={}
    sizes=[]
    for op,args in methods[name].values():
        if op=='const/high16':
            reg, raw=args.split(', ')
            high[reg]=float32(int(raw.split()[1]))
        elif op=='invoke-static/range' and 'Ljm1;.i:' in args:
            regs=re.findall(r'v\d+',args.split('}')[0])
            if len(regs)==10 and regs[3] in high:
                sizes.append(high[regs[3]])
    return sizes

def main():
    p=argparse.ArgumentParser()
    p.add_argument('apk');p.add_argument('dexdump')
    p.add_argument('--predicate', choices=('original','strict','skip'), default='original')
    args=p.parse_args()
    code=disassemble(args.apk, args.dexdump)
    metrics=('湿度','風速','降水量','気圧')
    scenarios = {
        (110,160):(1,4,True,metrics),
        (180,90):(1,1,False,metrics[:1]),
        (110,0):(0,1,False,()),
        (0,160):(1,4,True,metrics),
        (0,0):(0,1,False,()),
        (184,160):(2,4,True,metrics),
        (263,160):(2,4,True,metrics),
        (264,160):(3,4,True,metrics),
        (110,84):(0,1,False,()),
        (110,85):(1,1,False,metrics[:1]),
        (110,99):(1,1,False,metrics[:1]),
        (110,100):(1,1,True,metrics[:1]),
        (110,172):(1,5,True,metrics),
    }
    for size,expected in scenarios.items():
        out=render(code,size,metrics)
        assert out==expected,(size,out,expected)
        accepted='skipped'
        if args.predicate != 'skip':
            accepted=VM(code['sf4.i'], {'v3':size}).execute()
            expected_valid = any(axis > 0 for axis in size) if args.predicate == 'original' else all(axis > 0 for axis in size)
            assert accepted == int(expected_valid), (size, accepted)
        print(f'{size[0]}x{size[1]} | size predicate={accepted} | detail columns={out[0]} | per-column limit={out[1]} | city={out[2]} | {",".join(out[3])}')
    assert text_sizes(code,'x66.invoke')==[12,10]
    values=text_sizes(code,'y66.invoke')
    assert values[:2]==[22,14],values
    _,_,size_call=find(code['ki3.invoke'],lambda op,args:'setTextViewTextSize:' in args)
    assert size_call.startswith('{v1, v5, v3, v0}'),size_call
    assert ('const/4','v3, #int 1') in code['ki3.invoke'].values()
    print('Main value/unit 22/14dp; secondary value/unit 12/10dp.')
if __name__=='__main__':main()
