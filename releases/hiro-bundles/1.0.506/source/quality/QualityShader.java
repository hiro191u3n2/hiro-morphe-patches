package app.hiro.mxplay;

/**
 * One-pass resampling. OES input requires GL_LINEAR and
 * GL_CLAMP_TO_EDGE. uTexel gives positive source pixel sizes in UV.
 * uRatio gives source pixels per output pixel on the UV axes.
 * uBounds gives the first and last safe source sample centers.
 * uTier 0 uses full reconstruction with optional output history on
 * texture unit 1. Levels 1 and 2 reduce cost and ignore history.
 * uRestore requests additional SDR reconstruction on low-resolution input.
 * It is combined with local gradient, compression and shadow estimates.
 * The restoration reuses the spatial samples and any valid history.
 * uMultiSr registers a valid preceding real frame for subpixel fusion.
 * uAiSr enables the small trained luma residual model. Both operate on
 * enlarged SDR at full quality. The base shader excludes both features.
 * uAnime enables flat-color and line-art tuning. Chroma is refined
 * after external texture sampling in RGB, without access to YUV planes.
 * SDR uses BT.709 weights. The HLG variant stays in BT.2020 R'G'B'
 * throughout and expects the decoder's OES conversion to expand video
 * range. The RGB10_A2 target receives the same HLG transfer function.
 * A zero gain requests the original linear sample for comparison.
 */
public final class QualityShader {
    private QualityShader() {}
    public static String fragment(boolean hlg) {
        return hlg ? FRAGMENT.replace("#version 300 es\n", "#version 300 es\n#define HIRO_HLG\n") : FRAGMENT;
    }

    static String fragment(boolean hlg,boolean enhanced) {
        if (hlg || enhanced) return fragment(hlg);
        return FRAGMENT.replace("#version 300 es\n", "#version 300 es\n#define HIRO_BASE\n");
    }

    public static final String FRAGMENT =
        "#version 300 es\n" +
        "#extension GL_OES_EGL_image_external_essl3 : require\n" +
        "precision highp float;\n" +
        "uniform highp samplerExternalOES uVideo;\n" +
        "uniform highp sampler2D uHistory;\n" +
        "uniform highp int uUseHistory;\n" +
        "uniform highp int uAnime;\n" +
        "uniform highp int uTier;\n" +
        "uniform vec2 uTexel;\n" +
        "uniform vec2 uRatio;\n" +
        "uniform vec4 uBounds;\n" +
        "uniform float uStrength;\n" +
        "uniform float uRestore;\n" +
        "in highp vec2 vUv;\n" +
        "out vec4 fragColor;\n" +
        "#ifdef HIRO_HLG\n" +
        "const vec3 Y = vec3(0.2627, 0.6780, 0.0593);\n" +
        "#else\n" +
        "const vec3 Y = vec3(0.2126, 0.7152, 0.0722);\n" +
        "#endif\n" +
        "vec2 lo, hi;\n" +
        "vec4 readUV(vec2 p) { return texture(uVideo,clamp(p,lo,hi)); }\n" +
        "float lum(vec2 p) { return dot(readUV(p).rgb,Y); }\n" +
        "float magnitude(vec3 v) {\n" +
        "    vec3 d=abs(v);\n" +
        "    return max(d.x,max(d.y,d.z));\n" +
        "}\n" +
        "\n" +
        "// Blend only matching luma and color. Abrupt local motion or cuts reject the\n" +
        "// previous output. Limit its support to the current neighborhood to keep\n" +
        "// disappearing objects from leaving a trail, even on weak transitions.\n" +
        "vec3 temporal(vec3 fresh,vec3 low,vec3 high) {\n" +
        "    if (uTier!=0 || uUseHistory!=1) return fresh;\n" +
        "    vec3 old=texelFetch(uHistory,ivec2(gl_FragCoord.xy),0).rgb;\n" +
        "    vec3 error=old-fresh;\n" +
        "    float luma=dot(error,Y);\n" +
        "    float color=magnitude(error-luma);\n" +
        "    float edge=smoothstep(0.045,0.23,magnitude(high-low));\n" +
        "    float dark=1.0-smoothstep(0.08,0.30,dot(fresh,Y));\n" +
        "    float trust=1.0-smoothstep(0.014,mix(0.052,0.037,edge),magnitude(error));\n" +
        "    trust*=1.0-smoothstep(0.009,0.032,color);\n" +
        "    // Retain more of the last clean value in near-black regions.\n" +
        "    float amount=trust*mix(0.36+0.11*dark,0.29,edge);\n" +
        "    return mix(fresh,clamp(old,low,high),amount);\n" +
        "}\n" +
        "\n" +
        "// Four sinc(x)*sinc(x/2) weights at distances 1+t,t,1-t,2-t.\n" +
        "// Cancel their common sin(pi*t) and scale by t^2*(1-t)^2.\n" +
        "// The middle taps share a sign, so one linear fetch can combine them.\n" +
        "vec4 lanczos(float phase) {\n" +
        "    float t = clamp(phase,0.00001,0.99999), r = 1.0-t;\n" +
        "    float angle=1.570796327*t;\n" +
        "    vec2 k=vec2(sin(angle),cos(angle));\n" +
        "    vec2 q = (t*r)/vec2(1.0+t,1.0+r);\n" +
        "    vec2 outerW = -k.yx*q*q;\n" +
        "    vec2 mid = k*vec2(r*r,t*t);\n" +
        "    float sum = mid.x+mid.y;\n" +
        "    return vec4(vec3(outerW.x,sum,outerW.y)/(sum+outerW.x+outerW.y),mid.y/sum);\n" +
        "}\n" +
        "\n" +
        "float reconstruct(vec2 p,vec2 f) {\n" +
        "    vec4 a=lanczos(f.x), b=lanczos(f.y);\n" +
        "    vec2 m=p+vec2(a.w,b.w)*uTexel;\n" +
        "    vec2 left=p-uTexel, right=p+2.0*uTexel;\n" +
        "    vec3 top=vec3(lum(left),lum(vec2(m.x,left.y)),lum(vec2(right.x,left.y)));\n" +
        "    vec3 center=vec3(lum(vec2(left.x,m.y)),lum(m),lum(vec2(right.x,m.y)));\n" +
        "    vec3 bottom=vec3(lum(vec2(left.x,right.y)),lum(vec2(m.x,right.y)),lum(right));\n" +
        "    return dot(b.xyz,vec3(dot(top,a.xyz),dot(center,a.xyz),dot(bottom,a.xyz)));\n" +
        "}\n" +
        "\n" +
        "// Integrate a 1..3 texel footprint with partial border coverage. Blend\n" +
        "// in a tent to attenuate aliases at non-integral scales. Two positive\n" +
        "// tap pairs on each axis cover a 4x4 neighborhood with four fetches.\n" +
        "vec3 reduceWeights(float t,float scale) {\n" +
        "    float r=clamp(scale,1.0,3.0);\n" +
        "    vec4 d=abs(vec4(-1.0,0.0,1.0,2.0)-t);\n" +
        "    vec4 w=clamp(0.5*(r+1.0)-d,0.0,1.0)/r;\n" +
        "    vec4 tent=max(vec4(0),min(2.0,r)-d);\n" +
        "    w=mix(w,tent/dot(tent,vec4(1)),0.84*smoothstep(1.0,1.5,r));\n" +
        "    vec2 pair=w.xz+w.yw;\n" +
        "    return vec3(vec2(-1.0,1.0)+w.yw/max(pair,vec2(0.00001)),pair.y);\n" +
        "}\n" +
        "\n" +
        "vec3 reduceImage(vec2 p,vec2 f,vec2 uv,vec3 center,float gain) {\n" +
        "    vec3 x=reduceWeights(f.x,uRatio.x), y=reduceWeights(f.y,uRatio.y);\n" +
        "    vec2 xs=p.x+x.xy*uTexel.x, ys=p.y+y.xy*uTexel.y;\n" +
        "    vec3 nw=readUV(vec2(xs.x,ys.x)).rgb, ne=readUV(vec2(xs.y,ys.x)).rgb;\n" +
        "    vec3 sw=readUV(vec2(xs.x,ys.y)).rgb, se=readUV(vec2(xs.y,ys.y)).rgb;\n" +
        "    vec3 image=mix(mix(nw,ne,x.z),mix(sw,se,x.z),y.z);\n" +
        "    vec3 low=min(min(nw,ne),min(sw,se)), high=max(max(nw,ne),max(sw,se));\n" +
        "    if (uTier<2) {\n" +
        "        // Preserve the integrated base. Four axial taps estimate source\n" +
        "        // curvature. Only reinforce slopes supported by both the source\n" +
        "        // and the footprint, keeping the change within the filtered colors.\n" +
        "        // Check agreement at about one output pixel. A reversed or\n" +
        "        // weak gradient at this spacing can indicate aliased fine lines.\n" +
        "        vec2 gap=uTexel*clamp(uRatio,1.0,1.62);\n" +
        "        vec2 dx=vec2(gap.x,0), dy=vec2(0,gap.y);\n" +
        "        float y0=dot(center,Y);\n" +
        "        vec2 a=vec2(lum(uv-dx),lum(uv-dy))-y0;\n" +
        "        vec2 b=vec2(lum(uv+dx),lum(uv+dy))-y0;\n" +
        "        vec2 grad=b-a;\n" +
        "        vec2 footprint=vec2(dot(mix(ne-nw,se-sw,y.z),Y),dot(mix(sw-nw,se-ne,x.z),Y));\n" +
        "        vec2 support=smoothstep(vec2(0.05),vec2(0.23),abs(grad))*step(a*b,vec2(0.0));\n" +
        "        support*=smoothstep(vec2(0.03),vec2(0.12),footprint*sign(grad));\n" +
        "        vec2 limit=0.48*min(abs(a),abs(b));\n" +
        "        vec2 boost=clamp(-0.125*(a+b),-limit,limit);\n" +
        "        float lift=dot(boost,support)/max(1.0,support.x+support.y);\n" +
        "        lift*=min(1.0,2.5*gain)*min(1.0,1.65/max(uRatio.x,uRatio.y))*(uTier==0 ? 1.0 : 0.70);\n" +
        "        vec3 dn=image-low, up=high-image;\n" +
        "        image+=clamp(clamp(lift,-0.030,0.030),-min(dn.r,min(dn.g,dn.b)),min(up.r,min(up.g,up.b)));\n" +
        "    }\n" +
        "    return temporal(image,low,high);\n" +
        "}\n" +
        "\n" +
        "// Interpolate color residuals on the same side of a decoded luma edge.\n" +
        "// Chroma adjustment is luma-neutral before gamut and neighborhood limits.\n" +
        "vec3 refineColor(vec3 c,vec3 w,vec3 e,vec3 n,vec3 s,\n" +
        "                 vec2 a,vec2 b,vec2 span,float soft) {\n" +
        "    vec3 cw=w-c-a.x, ce=e-c-b.x;\n" +
        "    vec3 cn=n-c-a.y, cs=s-c-b.y;\n" +
        "    vec2 t=abs(a)/max(abs(a)+abs(b),vec2(0.00001));\n" +
        "    vec2 edge=smoothstep(vec2(0.035),vec2(0.19),span)\n" +
        "              *(1.0-smoothstep(vec2(0.002),vec2(0.022),min(abs(a),abs(b))*sign(a*b)));\n" +
        "    vec3 guided=mix(cw,ce,t.x)*edge.x+mix(cn,cs,t.y)*edge.y;\n" +
        "    vec3 change=guided*(0.40/max(1.0,edge.x+edge.y));\n" +
        "    // Reject chromatic contours inside nearly flat luma regions.\n" +
        "    vec4 distance=vec4(magnitude(cw),magnitude(ce),magnitude(cn),magnitude(cs));\n" +
        "    vec4 mask=1.0-smoothstep(vec4(0.018),vec4(0.043),distance);\n" +
        "    change+=soft*0.125*(cw*mask.x+ce*mask.y+cn*mask.z+cs*mask.w);\n" +
        "    change-=dot(change,Y);\n" +
        "    return change*min(1.0,0.018/max(magnitude(change),0.00001));\n" +
        "}\n" +
        "\n" +
        "// Deblock weak discontinuities only near a four-texel block boundary.\n" +
        "// Require flat material on the inside and in the transverse direction.\n" +
        "float deblock(vec2 uv,vec2 a,vec2 b,vec2 peak) {\n" +
        "    vec2 phase=mod((uv-lo)/uTexel+2.5,4.0)-2.0;\n" +
        "    vec2 side=step(phase,vec2(0.0));\n" +
        "    vec2 across=mix(a,b,side), inside=mix(b,a,side);\n" +
        "    vec2 weight=(1.0-smoothstep(vec2(0.52),vec2(0.98),abs(phase)))\n" +
        "               *smoothstep(vec2(0.014),vec2(0.023),abs(across))\n" +
        "               *(1.0-smoothstep(vec2(0.040),vec2(0.048),abs(across)))\n" +
        "               *(1.0-smoothstep(vec2(0.003),vec2(0.012),max(abs(inside),peak.yx)));\n" +
        "    return 0.21*dot(weight,across);\n" +
        "}\n" +
        "\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        "uniform highp int uAiSr;\n" +
        "uniform highp int uMultiSr;\n" +
        "// 12 phase-aware inputs, 16 learned nonlinear units, one luma residual.\n" +
        "// The bias-free model is odd under contrast reversal. Four cell samples\n" +
        "// estimate the slope relative to the existing axial differences.\n" +
        "float hiroAi(vec2 base,vec2 f,vec2 a,vec2 b,float y,vec3 color) {\n" +
        "    vec2 p=4.0*f*(1.0-f), lap=a+b, grad=b-a;\n" +
        "    float tl=lum(base), tr=lum(base+vec2(uTexel.x,0.0));\n" +
        "    float bl=lum(base+vec2(0.0,uTexel.y)), br=lum(base+uTexel);\n" +
        "    vec2 jump=vec2(tr-tl,bl-tl)+(br-bl-tr+tl)*f.yx-0.5*grad;\n" +
        "    vec2 t=p*jump, d=2.0*f-1.0;\n" +
        "    vec4 x0=vec4(4.0*lap,3.0*grad);\n" +
        "    vec4 x1=vec4(4.0*lap*p,6.0*t);\n" +
        "    vec4 x2=vec4(6.0*t*d,8.0*t*d*d);\n" +
        "    float prediction=-0.125*dot(p,lap);\n" +
        "    vec4 h;\n" +
        "    h=mat4(0.0373480,-0.7406437,-1.0322899,-0.0914380,0.4238801,0.3403413,-0.7369204,-0.6039951,0.8269389,-1.0566549,-0.4923435,0.2223367,0.2888573,-0.2429295,0.5854034,-0.1228951)*x0;\n" +
        "    h+=mat4(0.2886705,1.1903210,-0.4140883,-0.2843164,0.7618348,0.9045574,-0.2745971,-0.1840894,1.9247603,-2.0009329,-2.0376599,-0.6649548,0.3928500,-0.3435758,1.4991001,0.2382570)*x1;\n" +
        "    h+=mat4(1.3736382,1.3389339,-1.5576662,0.1334762,0.9523134,1.4145873,-1.4920787,-1.3987437,-1.0014187,1.0643989,1.0114683,0.3007519,0.0681561,-0.1647330,-1.3515553,-0.8218787)*x2;\n" +
        "    prediction+=dot(h*inversesqrt(1.0+h*h),vec4(0.0306945,0.0211707,-0.0254733,0.0246919));\n" +
        "    h=mat4(-0.5830847,-0.6856906,-0.1161288,-0.3370576,0.4140961,-0.9815748,0.2242671,-0.2597494,-0.2238010,-0.0882181,0.1577635,-0.0456880,-0.9597018,0.1042060,-0.0254885,0.0455792)*x0;\n" +
        "    h+=mat4(-1.2346267,-1.5343739,0.6666246,-0.2128787,-0.9387067,-1.5659546,0.2726815,-0.5204210,-0.4464536,0.3695283,-1.1132923,0.0187223,-2.1337378,-0.1932174,0.1616084,-0.1434002)*x1;\n" +
        "    h+=mat4(-2.1584055,-2.8048053,0.2198597,-0.8004790,-1.0584239,-3.0191038,0.6986433,-1.1190567,-0.7149578,0.5698774,1.0565128,-0.4511790,0.5518609,-0.2242737,-0.7137231,0.4339629)*x2;\n" +
        "    prediction+=dot(h*inversesqrt(1.0+h*h),vec4(-0.0241508,0.0139361,-0.0387588,0.0380814));\n" +
        "    h=mat4(0.7973664,-1.8466526,0.2460477,0.0833249,0.8200043,-1.6786121,-0.2742995,-0.0610935,-0.5297278,0.0899924,0.0345592,-0.0048983,0.5794177,-0.0862262,0.0423180,0.0374231)*x0;\n" +
        "    h+=mat4(0.4541555,-3.1251295,-1.1530751,0.4422198,0.2999227,-2.7273238,-0.2042241,0.7777620,-1.8221202,-0.1441852,-1.8837230,0.0219747,1.5875981,0.0490160,-0.1174304,-0.0851164)*x1;\n" +
        "    h+=mat4(1.1048180,-6.3181567,-2.0954609,0.5359929,1.5319436,-2.9120543,0.2591705,0.5286528,1.6040803,-1.2119038,1.5150433,0.2294918,-1.5560690,1.4263943,0.9679042,0.6684370)*x2;\n" +
        "    prediction+=dot(h*inversesqrt(1.0+h*h),vec4(0.0239025,0.0130427,0.0246810,-0.0392378));\n" +
        "    h=mat4(0.2300331,0.1882149,0.3290324,0.2522971,-0.3218744,-0.0854853,-1.2650375,0.1702246,-0.2312263,-0.0714895,0.1043239,0.0380063,-0.9813048,-0.0905582,0.0123732,0.1006708)*x0;\n" +
        "    h+=mat4(1.3008771,0.1923480,-0.4044744,0.2352821,1.0039438,0.7702785,-1.8183198,0.2833615,-0.9005505,0.0449030,-0.0878949,0.0081529,-1.9411390,1.4894089,-0.2449528,-1.3106812)*x1;\n" +
        "    h+=mat4(1.3063774,0.9414427,-0.8309575,1.0598023,1.0294384,0.3645135,-0.7165461,0.7963341,0.2153918,-0.2479748,0.2549649,-0.1900608,0.1329157,-1.3510711,1.0088979,1.3189844)*x2;\n" +
        "    prediction+=dot(h*inversesqrt(1.0+h*h),vec4(0.0247705,-0.0378459,-0.0220597,-0.0388975));\n" +
        "    float contrast=max(max(abs(a.x),abs(a.y)),max(abs(b.x),abs(b.y)));\n" +
        "    float gate=smoothstep(0.035,0.105,contrast);\n" +
        "    return clamp((prediction-dot(color,Y)+y)*0.80*gate,-0.035,0.035);\n" +
        "}\n" +
        "// Two-frame reconstruction along the dominant local source axis. History is\n" +
        "// the preceding corrected real image, stored in *output* orientation. uvX/Y\n" +
        "// are source-pixel derivatives taken outside non-uniform control flow.\n" +
        "float hiroMulti(vec3 current,vec2 f,vec3 raw,vec2 a,vec2 b,vec2 uvX,vec2 uvY) {\n" +
        "    ivec2 p=ivec2(gl_FragCoord.xy), sz=textureSize(uHistory,0);\n" +
        "    if (any(lessThan(p,ivec2(4))) || any(greaterThanEqual(p,sz-4))) return 0.0;\n" +
        "    vec2 axis=mix(vec2(1.0,0.0),vec2(0.0,1.0),step(abs(a.x)+abs(b.x),abs(a.y)+abs(b.y)));\n" +
        "    float activity=dot(axis,abs(a)+abs(b));\n" +
        "    if (activity<0.06) return 0.0;\n" +
        "    vec3 prev=texelFetch(uHistory,p,0).rgb;\n" +
        "    vec3 diff=prev-current;\n" +
        "    float dc=dot(diff,Y);\n" +
        "    if (abs(dc)<.004 || abs(dc)>.24 || magnitude(diff-dc)>.055) return 0.0;\n" +
        "\n" +
        "    // Project decoded axes onto the feedback image, including rotation\n" +
        "    // and mirrors. Reject ambiguous projections. Never sample off screen.\n" +
        "    vec2 dir=vec2(dot(axis,uvX),dot(axis,uvY));\n" +
        "    float ratio=dot(uRatio,axis);\n" +
        "    if (ratio<.32 || ratio>.95) return 0.0;\n" +
        "    ivec2 stepPx=ivec2(clamp(round(dir/ratio),-1.0,1.0));\n" +
        "    if (abs(stepPx.x)+abs(stepPx.y)!=1) return 0.0;\n" +
        "    int n=int(clamp(round(1.0/ratio),1.0,3.0));\n" +
        "    float pl=dot(texelFetch(uHistory,p-n*stepPx,0).rgb,Y);\n" +
        "    float pr=dot(texelFetch(uHistory,p+n*stepPx,0).rgb,Y);\n" +
        "    float yl=dot(a,axis),yr=dot(b,axis),pc=dot(prev,Y);\n" +
        "    float gc=.5*(yr-yl),gh=.5*(pr-pl);\n" +
        "    float hc=yr+yl,hh=pl+pr-2.0*pc;\n" +
        "    float g=.5*(gc+gh),h=.5*(hc+hh);\n" +
        "\n" +
        "    // Least-squares displacement in source pixels. Fit both brightness\n" +
        "    // and slope constancy so curvature constrains motion near an extremum.\n" +
        "    float d=-(dc*g+.6*(gh-gc)*h)/(g*g+.6*h*h+.00015);\n" +
        "    float disagreement=abs(dc+d*g)+abs(gh-gc+d*h);\n" +
        "    float valid=(1.0-smoothstep(.022,.058,disagreement))*smoothstep(.06,.16,activity);\n" +
        "    valid*=smoothstep(.095,.19,abs(h))*(1.0-smoothstep(.10,.24,abs(hc-hh)));\n" +
        "    valid*=smoothstep(.004,.025,abs(dc));\n" +
        "    valid*=smoothstep(.06,.30,abs(d))*(1.0-smoothstep(.62,.95,abs(d)));\n" +
        "\n" +
        "    // Prefer samples for which the reprojected prior image has its\n" +
        "    // original sampling lattice closer to this output pixel.\n" +
        "    float phase=dot(axis,f);\n" +
        "    float center=abs(fract(phase+d)-.5);\n" +
        "    float toPrior=valid*smoothstep(-.25,.17,center-abs(phase-.5));\n" +
        "    if (toPrior<=0.0) return 0.0;\n" +
        "\n" +
        "    // Reject disocclusions and unrelated texture on the tangent axis.\n" +
        "    vec2 side=axis.yx;\n" +
        "    vec2 along=vec2(dot(side,uvX),dot(side,uvY));\n" +
        "    ivec2 delta=ivec2(clamp(round(along*float(n)/ratio),-3.0,3.0));\n" +
        "    float top=dot(texelFetch(uHistory,p-delta,0).rgb,Y)-pc;\n" +
        "    float bottom=dot(texelFetch(uHistory,p+delta,0).rgb,Y)-pc;\n" +
        "    float mismatch=max(abs(top-dot(a,side)),abs(bottom-dot(b,side)));\n" +
        "    toPrior*=1.0-smoothstep(.030,.078,mismatch);\n" +
        "    if (toPrior<=0.0) return 0.0;\n" +
        "\n" +
        "    // Fractional reprojection works for either NEAREST or LINEAR history.\n" +
        "    // Bound the luma update after compensating for interpolation blur.\n" +
        "    float shift=clamp(d/ratio,-3.0,3.0);\n" +
        "    int q=int(floor(shift));\n" +
        "    float v0=dot(texelFetch(uHistory,p+q*stepPx,0).rgb,Y);\n" +
        "    float v1=dot(texelFetch(uHistory,p+(q+1)*stepPx,0).rgb,Y);\n" +
        "    float aligned=mix(v0,v1,fract(shift));\n" +
        "    toPrior*=1.0-smoothstep(.035,.085,abs(aligned-dot(raw,Y)));\n" +
        "    float residual=aligned-dot(current,Y)-.11*mix(hc,hh,.35);\n" +
        "    return .80*toPrior*clamp(residual,-.037,.037);\n" +
        "}\n" +
        "#endif\n" +
        "void main() {\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        "    // Evaluate derivatives before any branch, on both axes of the producer.\n" +
        "    vec2 hiroDx=dFdx(vUv)/uTexel, hiroDy=dFdy(vUv)/uTexel;\n" +
        "#endif\n" +
        "    lo=0.5*uTexel; hi=vec2(1.0)-lo;\n" +
        "    if (all(greaterThan(uBounds.zw,uBounds.xy))) {\n" +
        "        lo=max(lo,uBounds.xy); hi=max(lo,min(hi,uBounds.zw));\n" +
        "    }\n" +
        "    vec2 uv=clamp(vUv,lo,hi);\n" +
        "    vec4 c=readUV(uv);\n" +
        "    float gain=clamp(uStrength,0.0,1.0);\n" +
        "    if (gain==0.0) { fragColor=c; return; }\n" +
        "    vec2 f=fract((uv-lo)/uTexel), base=uv-f*uTexel;\n" +
        "    if (max(uRatio.x,uRatio.y)>1.001) {\n" +
        "        fragColor=vec4(reduceImage(base,f,uv,c.rgb,gain),c.a);\n" +
        "        return;\n" +
        "    }\n" +
        "    vec2 dx=vec2(uTexel.x,0.0), dy=vec2(0.0,uTexel.y);\n" +
        "    vec3 w=readUV(vUv-dx).rgb,e=readUV(vUv+dx).rgb;\n" +
        "    vec3 n=readUV(vUv-dy).rgb,s=readUV(vUv+dy).rgb;\n" +
        "    float y=dot(c.rgb,Y);\n" +
        "    vec2 a=vec2(dot(w,Y),dot(n,Y))-y;\n" +
        "    vec2 b=vec2(dot(e,Y),dot(s,Y))-y;\n" +
        "    vec2 grad=b-a, span=abs(grad);\n" +
        "    vec2 valley=min(abs(a),abs(b));\n" +
        "    vec2 peak=max(abs(a),abs(b));\n" +
        "    float contrast=max(peak.x,peak.y);\n" +
        "    vec3 low=min(c.rgb,min(min(w,e),min(n,s)));\n" +
        "    vec3 high=max(c.rgb,max(max(w,e),max(n,s)));\n" +
        "    float anime=uAnime==1 ? 1.0 : 0.0;\n" +
        "    float dark=1.0-smoothstep(0.10,0.30,y);\n" +
        "    float protection=1.0-smoothstep(0.021,0.043,contrast);\n" +
        "    float soft=protection*max(dark,anime);\n" +
        "#ifdef HIRO_HLG\n" +
        "    const float restore=0.0;\n" +
        "#else\n" +
        "    float restore=clamp(uRestore,0.0,1.0);\n" +
        "#endif\n" +
        "    float delta=0.0;\n" +
        "    if (uTier==0 && min(uRatio.x,uRatio.y)<0.9999) {\n" +
        "        float target=reconstruct(base,f);\n" +
        "        // Trace the smoother diagonal in the central cell. Its endpoints\n" +
        "        // must agree in luminance and the edge must cross both axes.\n" +
        "        float flip=step(0.0,grad.x*grad.y);\n" +
        "        vec2 p=vec2(f.x,mix(f.y,1.0-f.y,flip));\n" +
        "        float d0=lum(base+flip*dy), d1=lum(base+dx+(1.0-flip)*dy);\n" +
        "        float support=max(0.0,1.0-abs(p.x-p.y));\n" +
        "        float along=mix(d0,d1,0.5*(p.x+p.y));\n" +
        "        float line=smoothstep(0.04,0.22,min(span.x,span.y))\n" +
        "                  *(1.0-smoothstep(0.01,0.11,abs(d0-d1)))\n" +
        "                  *smoothstep(0.0,0.22,min(min(f.x,f.y),min(1.0-f.x,1.0-f.y)));\n" +
        "        target=mix(target,along,(0.15-0.02*anime)*line*support*support);\n" +
        "        delta=(target-y)*smoothstep(0.035,0.095,contrast);\n" +
        "    }\n" +
        "\n" +
        "    // Apply a bounded high boost only on sloped transitions.\n" +
        "    vec2 detail=clamp(-0.065*(a+b),-0.44*valley,0.44*valley);\n" +
        "    vec2 weight=span*smoothstep(vec2(0.025),vec2(0.14),span)*step(a*b,vec2(0.0));\n" +
        "    float boost=dot(detail,weight)/(span.x+span.y+0.0001);\n" +
        "    // Avoid stacking a second strong boost on high-contrast Lanczos detail.\n" +
        "    float boostScale=uTier==0 ? 1.0-0.18*smoothstep(0.10,0.30,contrast) : 1.0;\n" +
        "    // Give mid-contrast detail more definition at native size. Back off\n" +
        "    // where Lanczos already sharpens the image, or near a hard transition.\n" +
        "    float textureGate=smoothstep(0.030,0.10,contrast)*(1.0-smoothstep(0.21,0.32,contrast));\n" +
        "    float extra=mix(0.60,4.0,smoothstep(0.48,0.96,min(uRatio.x,uRatio.y)));\n" +
        "    extra*=smoothstep(0.014,0.090,max(valley.x,valley.y));\n" +
        "    extra*=1.0-0.78*smoothstep(0.045,0.145,min(peak.x,peak.y));\n" +
        "    boost*=boostScale+0.54*anime+(uTier==1 ? 0.32 : 0.0)\n" +
        "           +extra*textureGate*(1.0-0.52*dark)*(uTier>=2 ? 0.28 : 1.0);\n" +
        "#ifdef HIRO_HLG\n" +
        "    // Use the same code difference for all channels to preserve Cb/Cr.\n" +
        "    // Back off in dark regions and on the steep highlight branch.\n" +
        "    float peakCode=max(c.r,max(c.g,c.b));\n" +
        "    float guard=mix(0.25,1.0,smoothstep(0.04,0.23,y))\n" +
        "               *(1.0-0.78*smoothstep(0.63,0.96,peakCode));\n" +
        "    float lift=(delta+gain*boost)*0.82;\n" +
        "    if (uTier==0 && uUseHistory==1) {\n" +
        "        float change=dot(temporal(c.rgb,low,high)-c.rgb,Y);\n" +
        "        lift+=clamp(change,-2.0/1023.0,2.0/1023.0);\n" +
        "    }\n" +
        "    lift=guard*clamp(lift,-12.0/1023.0,12.0/1023.0);\n" +
        "    vec3 down=c.rgb-low,up=high-c.rgb;\n" +
        "    lift=clamp(lift,-min(down.r,min(down.g,down.b)),min(up.r,min(up.g,up.b)));\n" +
        "    fragColor=vec4(c.rgb+lift,c.a);\n" +
        "#else\n" +
        "    delta=clamp(delta+gain*boost,-0.044,0.044);\n" +
        "    if (uTier>=2) {\n" +
        "        // Emergency path keeps the four axial samples and bounded detail.\n" +
        "        vec3 lower=c.rgb-low, upper=high-c.rgb;\n" +
        "        delta=clamp(delta,-min(lower.x,min(lower.y,lower.z)),min(upper.x,min(upper.y,upper.z)));\n" +
        "        fragColor=vec4(c.rgb+vec3(delta),c.a);\n" +
        "        return;\n" +
        "    }\n" +
        "\n" +
        "    // Small oscillations adjacent to a large discontinuity are blended\n" +
        "    // toward the quieter side, never across the strong edge.\n" +
        "    vec2 quiet=mix(a,b,step(abs(b),abs(a)));\n" +
        "    vec2 ripple=smoothstep(vec2(0.09),vec2(0.22),peak)\n" +
        "               *(1.0-smoothstep(vec2(0.022),vec2(0.043),valley))\n" +
        "               *smoothstep(vec2(0.003),vec2(0.012),valley);\n" +
        "    float correction=0.465*dot(quiet,ripple)/max(1.0,ripple.x+ripple.y);\n" +
        "    delta*=1.0-max(ripple.x,ripple.y);\n" +
        "    vec2 smallExtrema=smoothstep(vec2(0.001),vec2(0.010),valley)\n" +
        "                      *(1.0-smoothstep(vec2(0.032),vec2(0.045),peak))\n" +
        "                      *step(vec2(0.0),a*b);\n" +
        "    correction+=0.17*dot(smallExtrema,a+b)/max(1.0,smallExtrema.x+smallExtrema.y);\n" +
        "\n" +
        "    // At the crossing itself, compare to a phase-correct ideal step.\n" +
        "    // A high confidence edge must have a smooth orthogonal direction.\n" +
        "    vec2 residual=mix(a,b,f);\n" +
        "    vec2 crossing=smoothstep(vec2(0.18),vec2(0.40),span)*step(a*b,vec2(0))\n" +
        "                 *(1.0-smoothstep(vec2(0.04),vec2(0.09),peak.yx))\n" +
        "                 *(1.0-smoothstep(vec2(0.021),vec2(0.038),abs(residual)));\n" +
        "    crossing*=smoothstep(vec2(0.01),vec2(0.09),min(f,1.0-f));\n" +
        "    correction+=0.52*dot(crossing,residual);\n" +
        "\n" +
        "    // Attenuate weak oscillations parallel to a strong edge as well.\n" +
        "    vec2 parallel=smoothstep(vec2(0.10),vec2(0.25),peak.yx)\n" +
        "                 *(1.0-smoothstep(vec2(0.033),vec2(0.060),peak));\n" +
        "    correction+=0.13*dot(parallel,a+b);\n" +
        "    vec2 lap=a+b;\n" +
        "    // Light chroma and luma smoothing in shadows or flat animation fills.\n" +
        "    float flatGate=soft*step(0.0,max(a.x*b.x,a.y*b.y))*(1.0-smoothstep(0.013,0.032,max(span.x,span.y)))*min(1.0,max(uRatio.x,uRatio.y));\n" +
        "    correction=mix(correction,0.18*(lap.x+lap.y),0.66*flatGate);\n" +
        "    correction+=deblock(uv,a,b,peak)*(1.0-smoothstep(0.0001,0.001,min(peak.x,peak.y)));\n" +
        "\n" +
        "    // Only soften tiny, mostly one-dimensional steps. Add fixed\n" +
        "    // screen-space dither below half a code to retain fractional changes\n" +
        "    // in an 8-bit buffer. Flats and strong edges receive no dither.\n" +
        "    float band=smoothstep(0.001,0.0035,contrast)*(1.0-smoothstep(0.012,0.021,contrast));\n" +
        "    float drift=mix(lap.y,lap.x,step(peak.y,peak.x));\n" +
        "    float change=clamp(0.305*drift,-0.00365,0.00365);\n" +
        "    correction*=1.0-band*(1.0-smoothstep(0.001,0.005,max(valley.x,valley.y)));\n" +
        "    // Paired, static screen-space thresholds retain sub-code changes without\n" +
        "    // introducing a new random value (or visible frame-to-frame grain).\n" +
        "    vec2 cell=floor(gl_FragCoord.xy*0.5);\n" +
        "    float phase=mod(dot(floor(gl_FragCoord.xy),vec2(1.0)),2.0)-0.5;\n" +
        "    float noise=phase*fract(52.982*fract(dot(cell,vec2(0.06711056,0.00583715))));\n" +
        "    correction+=band*(change+noise*(0.96/255.0)*smoothstep(0.0002,0.001,abs(change)));\n" +
        "\n" +
        "    // Emphasize ink transitions. Saturate at the extrema of nearby paint.\n" +
        "    float aInk=dot(c.rgb-0.5*(low+high),Y);\n" +
        "    delta+=anime*0.12*aInk*smoothstep(0.06,0.23,contrast)*gain;\n" +
        "    float amount=min(1.0,gain*3.0);\n" +
        "    vec3 chroma=refineColor(c.rgb,w,e,n,s,a,b,span,soft);\n" +
        "    if (restore>0.0) {\n" +
        "        // Flat-field error and weak speckles. Isolated extrema receive a\n" +
        "        // stronger correction than coherent gradients or thin fine detail.\n" +
        "        float extent=max(span.x,span.y);\n" +
        "        float flatArea=1.0-smoothstep(0.021,0.064,contrast);\n" +
        "        float grain=flatArea*(1.0-smoothstep(0.028,0.072,extent));\n" +
        "        float randomPeak=smoothstep(0.002,0.017,min(peak.x,peak.y));\n" +
        "        float smoothing=grain*randomPeak*step(0.0,max(a.x*b.x,a.y*b.y));\n" +
        "        float residualY=lap.x+lap.y;\n" +
        "        correction=mix(correction,0.185*residualY,restore*smoothing);\n" +
        "        delta*=1.0-restore*smoothing;\n" +
        "\n" +
        "        // At block boundaries blend toward the local average, never across\n" +
        "        // a high-contrast object or a highly textured crossing. Source\n" +
        "        // positions follow the coded axes, including rotated presentation.\n" +
        "        vec2 dist=abs(mod((uv-lo)/uTexel+2.5,4.0)-2.0);\n" +
        "        vec2 seam=(1.0-smoothstep(vec2(0.48),vec2(1.48),dist))\n" +
        "                 *(1.0-smoothstep(vec2(0.004),vec2(0.013),peak.yx))\n" +
        "                 *smoothstep(vec2(0.009),vec2(0.022),span)\n" +
        "                 *(1.0-smoothstep(vec2(0.054),vec2(0.085),span));\n" +
        "        seam*=1.0-smoothstep(vec2(0.003),vec2(0.012),abs(residual));\n" +
        "        float atSeam=max(seam.x,seam.y);\n" +
        "        float smoothStepY=dot(seam,lap)/max(0.01,seam.x+seam.y);\n" +
        "        correction=mix(correction,0.335*smoothStepY,restore*atSeam);\n" +
        "        delta*=1.0-restore*atSeam;\n" +
        "\n" +
        "        // Remove low-amplitude alternating lobes of a compression halo.\n" +
        "        // The larger discontinuity still picks the quiet-side neighbor.\n" +
        "        float ring=dot(quiet,ripple)/max(1.0,ripple.x+ripple.y);\n" +
        "        vec2 oscillation=step(vec2(0.0),a*b)*smoothstep(vec2(0.011),vec2(0.025),valley)\n" +
        "            *(1.0-smoothstep(vec2(0.037),vec2(0.057),peak));\n" +
        "        correction+=restore*(0.21*ring+0.10*dot(oscillation,lap)*(1.0-smoothing));\n" +
        "\n" +
        "        // Reconstruct the transition of a shallow quantized ramp. Threshold\n" +
        "        // dither is fixed to output pixels and vanishes on true flats.\n" +
        "        float banding=smoothstep(0.008,0.014,contrast)*(1.0-smoothstep(0.022,0.035,contrast))\n" +
        "            *(1.0-smoothstep(0.003,0.009,min(peak.x,peak.y)));\n" +
        "        correction=mix(correction,0.29*drift+noise*(0.86/255.0),restore*banding*(1.0-atSeam));\n" +
        "\n" +
        "        // Local contrast follows slopes of consistent sign. Lift their\n" +
        "        // darker details a little more, leaving black, flats and peaks alone.\n" +
        "        vec2 slope=step(a*b,vec2(0))*smoothstep(vec2(0.004),vec2(0.018),valley)\n" +
        "                  *smoothstep(vec2(0.024),vec2(0.054),span)\n" +
        "                  *(1.0-smoothstep(vec2(0.24),vec2(0.42),span));\n" +
        "        float axis=1.0-smoothstep(0.012,0.045,min(peak.x,peak.y));\n" +
        "        float supported=restore*axis*(1.0-atSeam)*(1.0-smoothing);\n" +
        "        vec2 bound=0.45*valley;\n" +
        "        float local=dot(slope,clamp(-lap,-bound,bound))/max(1.0,slope.x+slope.y);\n" +
        "        float shadow=dark*smoothstep(0.016,0.081,y);\n" +
        "        // Undo the phase-dependent bilinear blur along both axes of a\n" +
        "        // coherent slope. Do not stack this with the sinc or detail boost.\n" +
        "        float diagonal=smoothstep(0.005,0.03,min(span.x,span.y))*step(max(a.x*b.x,a.y*b.y),0.0);\n" +
        "        float bias=dot(lap,f*(1.0-f))*(0.35+0.75*smoothstep(0.20,0.49,extent));\n" +
        "        delta=mix(delta,-bias,restore*diagonal);\n" +
        "        correction*=1.0-restore*diagonal;\n" +
        "        float detailY=local*(0.32+0.56*shadow)+shadow*0.004*max(slope.x,slope.y);\n" +
        "        delta=clamp(delta+supported*detailY*gain*(1.0-diagonal),-0.044,0.044);\n" +
        "\n" +
        "        // Restore same-side color on luma boundaries and suppress small\n" +
        "        // chroma errors in smooth regions without blurring color-only edges.\n" +
        "        vec3 uvError=(w+e+n+s-4.0*c.rgb)*0.25;\n" +
        "        uvError-=dot(uvError,Y);\n" +
        "        float chromaTrust=1.0-smoothstep(0.020,0.048,magnitude(uvError));\n" +
        "        vec3 clean=uvError*0.67*chromaTrust;\n" +
        "        chroma=mix(chroma,clean,restore*grain);\n" +
        "        chroma*=1.0+restore*0.72*smoothstep(0.05,0.18,extent);\n" +
        "    }\n" +
        "    vec3 color=c.rgb+amount*chroma;\n" +
        "    // Limit both temporal and spatial changes, including chroma and alpha.\n" +
        "    low=max(low,c.rgb-0.044);\n" +
        "    high=min(high,c.rgb+0.044);\n" +
        "    color=clamp(color,low,high);\n" +
        "    vec3 down=color-low, up=high-color;\n" +
        "    color+=clamp(delta+amount*correction,-min(down.r,min(down.g,down.b)),min(up.r,min(up.g,up.b)));\n" +
        "    // Reject a moving corner even when center luminance happens to match.\n" +
        "    // Along a currently flat tangent both old neighbors must agree as well.\n" +
        "    if (uTier==0 && uUseHistory==1 && min(peak.x,peak.y)<0.035) {\n" +
        "        bool stable=true;\n" +
        "        if (contrast>0.032) {\n" +
        "            ivec2 pos=ivec2(gl_FragCoord.xy);\n" +
        "            ivec2 lastPixel=textureSize(uHistory,0)-ivec2(1);\n" +
        "            ivec2 stepPx=ivec2(clamp(floor(1.0/uRatio+0.5),1.0,3.0));\n" +
        "            ivec2 tangent=peak.x>peak.y ? ivec2(0,stepPx.y) : ivec2(stepPx.x,0);\n" +
        "            vec3 priorA=texelFetch(uHistory,max(pos-tangent,ivec2(0)),0).rgb;\n" +
        "            vec3 priorB=texelFetch(uHistory,min(pos+tangent,lastPixel),0).rgb;\n" +
        "            stable=max(magnitude(priorA-color),magnitude(priorB-color))<0.063;\n" +
        "        }\n" +
        "        if (stable) color=temporal(color,low,high);\n" +
        "    }\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        "    if (uTier==0 && restore>0.0 && max(uRatio.x,uRatio.y)<=0.800001) {\n" +
        "        float extra=0.0;\n" +
        "        if (uAiSr==1) extra=hiroAi(base,f,a,b,y,color);\n" +
        "        if (uMultiSr==1 && uUseHistory==1) {\n" +
        "            float residual=hiroMulti(color,f,c.rgb,a,b,hiroDx,hiroDy);\n" +
        "            extra+=(uAiSr==1 ? 0.50 : 1.0)*residual;\n" +
        "        }\n" +
        "        // Both estimators see the same spatial result. Bound their joint\n" +
        "        // contribution to a common RGB interval to avoid changing hue.\n" +
        "        vec3 roomLo=color-low, roomHi=high-color;\n" +
        "        float minStep=-max(0.0,min(roomLo.x,min(roomLo.y,roomLo.z)));\n" +
        "        float maxStep=max(0.0,min(roomHi.x,min(roomHi.y,roomHi.z)));\n" +
        "        color+=clamp(clamp(extra,-0.035,0.035),minStep,maxStep);\n" +
        "    }\n" +
        "#endif\n" +
        "    fragColor=vec4(color,c.a);\n" +
        "#endif\n" +
        "}\n";
}
