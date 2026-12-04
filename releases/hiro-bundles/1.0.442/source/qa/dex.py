"""Read instructions from the supplied APK. Static analysis uses instruction addresses from that APK."""
import os,re,subprocess
from dataclasses import dataclass
from functools import cache
@dataclass
class Insn:
    pc:int
    op:str
    args:list
    arg:str
def decode(line):
    m=re.fullmatch(r'(\d+) (\S+)\s*(.*)',line)
    if not m:return None
    pc,op,tail=m.groups()
    rr=re.match(r'^(\d+(?:,\d+)*)(?:\s|$)',tail)
    if rr:return Insn(int(pc),op,list(map(int,rr[1].split(','))),tail[rr.end():].strip())
    return Insn(int(pc),op,[],tail)
@cache
def read(apk,cl,method):
    cp=os.pathsep.join([os.environ['QA_CLASSES'],os.environ['MORPHE_CLI']])
    lines=subprocess.check_output(['java','-XX:+UseSerialGC','-XX:ActiveProcessorCount=2','-Xmx220m','-XX:-UsePerfData','-cp',cp,'Scan',apk,cl,method],text=True).splitlines()
    ins=[r for line in lines if (r:=decode(line))]
    if not ins:raise AssertionError((cl,method,'empty'))
    return ins
