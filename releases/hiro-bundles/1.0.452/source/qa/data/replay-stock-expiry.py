"""Replay the two original live-worker failure branches from the Scan.java DEX listing."""
import re
import sys
from pathlib import Path

lines = Path(sys.argv[1]).read_text().splitlines()
instructions = {}
for line in lines:
    match = re.match(r'^(\d+) (\S+) ([^ ]*)\s*(.*)$',line)
    if match:
        instructions[int(match[1])] = (match[2], match[3], match[4])
addresses = sorted(instructions)
limit_key = next(a for a in addresses if instructions[a][:2] == ('CONST_WIDE_16','7') and instructions[a][2] == '30000')
age_limit = int(instructions[limit_key][2])
starts = [a for a in addresses if 'Ljava/lang/System;->currentTimeMillis()J' == instructions[a][2] and a<207]
assert len(starts)==2 and age_limit == 30000

def replay(start, sample_age, source):
    now = 1_000_000
    data = {'j': now-sample_age, 'g': {'a':now-sample_age}, 'h':10, 'i':'晴れ'}
    regs = {0:data, 7:age_limit, 3:0, 2:None}
    next_result = None
    index = addresses.index(start)
    while True:
        address = addresses[index]
        op, operands, reference = instructions[address]
        r = list(map(int,operands.split(','))) if operands else []
        if address >= (146 if source=='forecast' else 207):
            return data['h'] != 0 if source=='forecast' else data['g'] != 'EMPTY'
        if op == 'INVOKE_STATIC': next_result = now
        elif op == 'MOVE_RESULT_WIDE': regs[r[0]]=next_result
        elif op in ('IGET_WIDE','IGET_OBJECT'):
            regs[r[0]]=regs[r[1]][reference.split('->')[1].split(':')[0]]
        elif op == 'SUB_LONG_2ADDR': regs[r[0]]-=regs[r[1]]
        elif op == 'CMP_LONG': regs[r[0]]=(regs[r[1]]>regs[r[2]])-(regs[r[1]]<regs[r[2]])
        elif op == 'IF_LTZ' and regs[r[0]]<0:
            index=addresses.index(int(reference.split('=')[1]));continue
        elif op in ('IF_LTZ','INVOKE_VIRTUAL'): pass
        elif op == 'CONST_4': regs[r[0]]=int(reference)
        elif op == 'CONST_STRING': regs[r[0]]=reference
        elif op == 'SGET_OBJECT': regs[r[0]]='EMPTY'
        elif op in ('IPUT_OBJECT','IPUT','IPUT_WIDE'):
            regs[r[1]][reference.split('->')[1].split(':')[0]]=regs[r[0]]
        else: raise AssertionError((address,op))
        index+=1

for age in (29000,30000,5*60*1000):
    report = [replay(starts[n],age,kind) for n,kind in enumerate(('forecast','observation'))]
    print(f'age {age} ms: forecast retained {report[0]}, observation retained {report[1]}')
    assert report == ([True,True] if age < 30000 else [False,False])
