package app.hiro.mxplay;

/**
 * One-pass BT.709 SDR resampling. OES input requires GL_LINEAR and
 * GL_CLAMP_TO_EDGE. uTexel gives positive source pixel sizes in UV.
 * uRatio gives source pixels per output pixel on the UV axes.
 * uBounds gives the first and last safe source sample centers.
 * A zero gain requests the original linear sample for comparison.
 */
public final class QualityShader {
    private QualityShader() {}
    public static final String FRAGMENT =
        "#version 300 es\n" +
        "#extension GL_OES_EGL_image_external_essl3 : require\n" +
        "precision highp float;\n" +
        "uniform highp samplerExternalOES uVideo;\n" +
        "uniform vec2 uTexel;\n" +
        "uniform vec2 uRatio;\n" +
        "uniform vec4 uBounds;\n" +
        "uniform float uStrength;\n" +
        "in highp vec2 vUv;\n" +
        "out vec4 fragColor;\n" +
        "const vec3 Y = vec3(0.2126, 0.7152, 0.0722);\n" +
        "vec2 lo, hi;\n" +
        "vec4 readUV(vec2 p) { return texture(uVideo,clamp(p,lo,hi)); }\n" +
        "float lum(vec2 p) { return dot(readUV(p).rgb,Y); }\n" +
        "float room(vec3 x) { return max(0.0,min(x.x,min(x.y,x.z))); }\n" +
        "\n" +
        "// Four sinc(x)*sinc(x/2) weights at distances 1+t,t,1-t,2-t.\n" +
        "// Cancel their common sin(pi*t) and scale by t^2*(1-t)^2.\n" +
        "// The middle taps share a sign, so one linear fetch can combine them.\n" +
        "vec4 lanczos(float phase) {\n" +
        "    float t = clamp(phase,0.00001,0.99999), r = 1.0-t;\n" +
        "    vec2 k = sin(1.570796327*vec2(t,r));\n" +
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
        "    w=mix(w,tent/dot(tent,vec4(1)),0.75*smoothstep(1.0,1.5,r));\n" +
        "    vec2 pair=w.xz+w.yw;\n" +
        "    return vec3(vec2(-1.0,1.0)+w.yw/max(pair,vec2(0.00001)),pair.y);\n" +
        "}\n" +
        "\n" +
        "vec3 reduceImage(vec2 p,vec2 f) {\n" +
        "    vec3 x=reduceWeights(f.x,uRatio.x), y=reduceWeights(f.y,uRatio.y);\n" +
        "    vec2 xs=p.x+x.xy*uTexel.x, ys=p.y+y.xy*uTexel.y;\n" +
        "    vec3 a=mix(readUV(vec2(xs.x,ys.x)).rgb,readUV(vec2(xs.y,ys.x)).rgb,x.z);\n" +
        "    vec3 b=mix(readUV(vec2(xs.x,ys.y)).rgb,readUV(vec2(xs.y,ys.y)).rgb,x.z);\n" +
        "    return mix(a,b,y.z);\n" +
        "}\n" +
        "\n" +
        "void main() {\n" +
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
        "        fragColor=vec4(reduceImage(base,f),c.a);\n" +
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
        "    float delta=0.0;\n" +
        "    if (min(uRatio.x,uRatio.y)<0.9999) {\n" +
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
        "        target=mix(target,along,0.25*line*support*support);\n" +
        "        delta=(target-y)*smoothstep(0.035,0.095,contrast);\n" +
        "    }\n" +
        "\n" +
        "    // Apply a bounded high boost only on sloped transitions.\n" +
        "    vec2 detail=clamp(-0.065*(a+b),-0.44*valley,0.44*valley);\n" +
        "    vec2 weight=span*smoothstep(vec2(0.025),vec2(0.14),span)*step(a*b,vec2(0.0));\n" +
        "    float boost=dot(detail,weight)/(span.x+span.y+0.0001);\n" +
        "    delta=clamp(delta+gain*boost,-0.044,0.044);\n" +
        "\n" +
        "    // Small oscillations adjacent to a large discontinuity are blended\n" +
        "    // toward the quieter side, never across the strong edge.\n" +
        "    vec2 quiet=mix(a,b,step(abs(b),abs(a)));\n" +
        "    vec2 ripple=smoothstep(vec2(0.09),vec2(0.22),peak)\n" +
        "               *(1.0-smoothstep(vec2(0.022),vec2(0.043),valley))\n" +
        "               *smoothstep(vec2(0.003),vec2(0.012),valley);\n" +
        "    float correction=0.45*dot(quiet,ripple)/max(1.0,ripple.x+ripple.y);\n" +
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
        "\n" +
        "    // Only soften tiny, mostly one-dimensional steps. Add fixed\n" +
        "    // screen-space dither below half a code to retain fractional changes\n" +
        "    // in an 8-bit buffer. Flats and strong edges receive no dither.\n" +
        "    float band=smoothstep(0.001,0.0035,contrast)*(1.0-smoothstep(0.012,0.021,contrast));\n" +
        "    vec2 lap=a+b;\n" +
        "    float drift=mix(lap.y,lap.x,step(peak.y,peak.x));\n" +
        "    float change=clamp(0.29*drift,-0.004,0.004);\n" +
        "    float noise=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))))-0.5;\n" +
        "    correction+=band*(change+noise*(0.96/255.0)*smoothstep(0.0002,0.001,abs(change)));\n" +
        "\n" +
        "    // Preserve chroma and alpha. No RGB channel can exceed its local\n" +
        "    // extrema. Additional limited-range tags never cause a second remap.\n" +
        "    float down=room(c.rgb-min(min(w,e),min(n,s)));\n" +
        "    float up=room(max(max(w,e),max(n,s))-c.rgb);\n" +
        "    delta=clamp(delta+min(1.0,gain*3.0)*correction,-min(down,0.044),min(up,0.044));\n" +
        "    fragColor=vec4(c.rgb+vec3(delta),c.a);\n" +
        "}\n";
}
