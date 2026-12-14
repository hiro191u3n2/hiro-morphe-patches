#!/usr/bin/env python3
"""Measure 10-90% edge widths on known blurred inputs, in source-pixel units.
Run python3 tests/shader/deblur.py [path/to/1.0.507/quality/QualityShader.java].
No sharpening score here is a statement about a user's video or phone.
"""
import sys, json, re
from pathlib import Path
import numpy as np
sys.dont_write_bytecode=True
reference=Path(sys.argv.pop()) if len(sys.argv)>1 else None
import check_shader as g

current=g.programs[g.EXT]
old=None
if reference:
    text=reference.read_text()
    shader=''.join(json.loads(k) for k in re.findall(r'^\s*(".*")\s*[+;]\s*$',text,re.M))
    old=g.program(shader)
H,W=20,56
yy,xx=np.indices((H,W))
contrasts=[44,100,192]
sigmas=[1.25,1.8,2.4]
angles=[0,.625]
configs=[(c,s,a) for c in contrasts for s in sigmas for a in angles]

def source(c,s,a,phase):
    d=(xx-(W-1)*.5+(yy-(H-1)*.5)*a-phase)/np.hypot(1.,a)
    return np.rint(126+.5*c*np.tanh(.835*d/s))

def measure(img,c,a,scale):
    v=img[5*scale:-5*scale]
    widths=[]
    for row in v:
        def crossing(level):
            before=np.flatnonzero(row>=level)[0]-1
            return before+(level-row[before])/(row[before+1]-row[before])
        widths.append((crossing(126+.4*c)-crossing(126-.4*c))/(scale*np.hypot(1.,a)))
    return np.mean(widths),max(0,v.max()-126-c*.5,126-c*.5-v.min()),max(0,-np.diff(v,axis=1).min())

def run(scale,program,boost,tier,phase):
    src=g.rgba(np.vstack([source(c,s,a,phase) for c,s,a in configs]))
    g.programs[g.EXT]=program
    out=(round(src.shape[1]*scale),round(src.shape[0]*scale))
    values=g.draw(src,out,1,g.EXT,unorm=True,boost=boost,ai=True,
                  multi=True,tier=tier,restore=.55 if tier else 1.)[:,:,0]*255
    rows=np.split(values,len(configs))
    return np.array([measure(row,c,a,scale) for row,(c,s,a) in zip(rows,configs)]),values

def aggregate(scale,program,boost,tier):
    result=np.array([run(scale,program,boost,tier,p)[0] for p in (0,.25,.5,.75)])
    widths=result[:,:,0].mean(axis=0)
    print(scale,boost,tier,np.round(widths.reshape(-1,2),2).T.tolist(),'avg',round(widths.mean(),3),'overshoot/reversal',result[:,:,1:].max(axis=(0,1)),flush=True)
    if program==current:
        assert result[:,:,1].max()<=1 and result[:,:,2].max()<=4
    return widths

def line_response(scale,program,boost,tier):
    """Mean horizontal FWHM in decoded pixel units, peak and reverse halo."""
    g.programs[g.EXT]=program
    lines=[]
    for angle in (0,.58):
        for amp in (36,72,142):
            for sigma in (.72,1.,1.38):
                d=(xx-(W-1)*.5+(yy-(H-1)*.5)*angle-.25)/np.hypot(1.,angle)
                lines.append(np.rint(194-amp*np.exp(-.5*(d/sigma)**2)))
    src=g.rgba(np.vstack(lines))
    dst=g.draw(src,(W*scale,len(lines)*H*scale),1,g.EXT,unorm=True,boost=boost,ai=True,
               multi=True,tier=tier,restore=.55 if tier else 1.)[:,:,0]*255
    rows=np.array(np.split(dst,len(lines)))[:,5*scale:-5*scale,:]
    peaks=(194-rows.min(axis=2))
    widths=((194-rows)>=.5*peaks[:,:,None]).sum(axis=2)/scale
    return np.array([widths.mean(),peaks.mean(),rows.max()-194])

def guards(scale,tier):
    """Protect flat, blocky low-contrast fields from extra gain."""
    noise=np.random.default_rng(5331).integers(-2,3,size=xx.shape)
    fields=np.vstack([118+5*((xx//4+yy//4)%2)+noise,88+noise,156-noise])
    src=g.rgba(fields)
    def draw(program,b):
        g.programs[g.EXT]=program
        return 255*g.draw(src,(W*scale,H*3*scale),1,g.EXT,unorm=True,boost=b,ai=True,
                          multi=True,tier=tier,restore=.55 if tier else 1.)[...,0]
    values=draw(current,2)
    if old:
        assert np.array_equal(draw(current,0),draw(old,0))
        # Exclude the two large transitions between stacked fixtures.
        delta=(values-draw(old,2)).reshape(3,H*scale,W*scale)[:,5*scale:-5*scale,:]
        print('Quiet region difference from previous RMS/peak',g.rms(delta),g.maxabs(delta))
        assert g.rms(delta)<.1 and g.maxabs(delta)<=1
    else:
        assert np.isfinite(values).all()

if __name__=='__main__':
    # 3 contrasts x 3 softness levels x 2 angles x 4 phases per magnification.
    for scale in (2,3):
        for tier in (0,1):
            guards(scale,tier)
            if old:
                assert np.array_equal(run(scale,current,0,tier,.25)[1],
                                      run(scale,old,0,tier,.25)[1])
            for b in (1,2):
                if old:
                    before=aggregate(scale,old,b,tier)
                after=aggregate(scale,current,b,tier)
                lines=line_response(scale,current,b,tier)
                print('Thin lines: width, peak, halo', np.round(lines,3))
                assert lines[2]<=6 and lines[1]>65
                if old:
                    prior=line_response(scale,old,b,tier)
                    improvement=1-after.mean()/before.mean()
                    print('Mean edge narrowing %.1f%%'%(100*improvement),
                          'prior lines',np.round(prior,3))
                    assert improvement>(.25 if b==2 else .16)
                    assert lines[0]<prior[0] and lines[1]>prior[1] and lines[2]<=prior[2]
                    # Each angle and contrast group should improve independently.
                    grouped=(after/before).reshape(3,3,2)
                    assert np.all(grouped.mean(axis=1)<1.)
    print('PASS edge width, thin features, bounded halos, compression guards')
