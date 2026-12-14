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
 * uBoost 1/2 selects the strong/maximum joint reconstruction path:
 * independent registration of up to four prior real frames, larger AI,
 * multiscale detail and optional subject focus. A positive uCompareX
 * leaves the original linear sample to the left of the divider.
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
        // Blend only matching luma and color. Abrupt local motion or cuts reject the
        // previous output. Limit its support to the current neighborhood to keep
        // disappearing objects from leaving a trail, even on weak transitions.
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
        // Retain more of the last clean value in near-black regions.
        "    float amount=trust*mix(0.36+0.11*dark,0.29,edge);\n" +
        "    return mix(fresh,clamp(old,low,high),amount);\n" +
        "}\n" +
        "\n" +
        // Four sinc(x)*sinc(x/2) weights at distances 1+t,t,1-t,2-t.
        // Cancel their common sin(pi*t) and scale by t^2*(1-t)^2.
        // The middle taps share a sign, so one linear fetch can combine them.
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
        // Integrate a 1..3 texel footprint with partial border coverage. Blend
        // in a tent to attenuate aliases at non-integral scales. Two positive
        // tap pairs on each axis cover a 4x4 neighborhood with four fetches.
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
        // Preserve the integrated base. Four axial taps estimate source
        // curvature. Only reinforce slopes supported by both the source
        // and the footprint, keeping the change within the filtered colors.
        // Check agreement at about one output pixel. A reversed or
        // weak gradient at this spacing can indicate aliased fine lines.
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
        // Interpolate color residuals on the same side of a decoded luma edge.
        // Chroma adjustment is luma-neutral before gamut and neighborhood limits.
        "vec3 refineColor(vec3 c,vec3 w,vec3 e,vec3 n,vec3 s,\n" +
        "                 vec2 a,vec2 b,vec2 span,float soft) {\n" +
        "    vec3 cw=w-c-a.x, ce=e-c-b.x;\n" +
        "    vec3 cn=n-c-a.y, cs=s-c-b.y;\n" +
        "    vec2 t=abs(a)/max(abs(a)+abs(b),vec2(0.00001));\n" +
        "    vec2 edge=smoothstep(vec2(0.035),vec2(0.19),span)\n" +
        "              *(1.0-smoothstep(vec2(0.002),vec2(0.022),min(abs(a),abs(b))*sign(a*b)));\n" +
        "    vec3 guided=mix(cw,ce,t.x)*edge.x+mix(cn,cs,t.y)*edge.y;\n" +
        "    vec3 change=guided*(0.40/max(1.0,edge.x+edge.y));\n" +
        // Reject chromatic contours inside nearly flat luma regions.
        "    vec4 distance=vec4(magnitude(cw),magnitude(ce),magnitude(cn),magnitude(cs));\n" +
        "    vec4 mask=1.0-smoothstep(vec4(0.018),vec4(0.043),distance);\n" +
        "    change+=soft*0.125*(cw*mask.x+ce*mask.y+cn*mask.z+cs*mask.w);\n" +
        "    change-=dot(change,Y);\n" +
        "    return change*min(1.0,0.018/max(magnitude(change),0.00001));\n" +
        "}\n" +
        "\n" +
        // Deblock weak discontinuities only near a four-texel block boundary.
        // Require flat material on the inside and in the transverse direction.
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
        "#ifndef HIRO_HLG\n" +
        "uniform highp int uBoost;\n" +
        "uniform highp float uCompareX;\n" +
        // Fit the slope on both coded axes. A compressed step has its dynamic range
        // concentrated within one pixel. A defocused edge still gains contrast out
        // to the second and third radii. Narrow only the latter, then fade to zero
        // near the local plateaus. Each result is a signed displacement from raw Y,
        // with confidence in the second component.
        "vec2 edgeProfile(vec2 a,vec2 b,vec2 m,vec2 n,vec2 r,vec2 s,float k) {\n" +
        "    vec2 side=sign(s-r), span=abs(s-r), inner=(b-a)*side;\n" +
        "    vec2 nearWrong=max(a*side,-b*side);\n" +
        "    vec2 midWrong=max((m-a)*side,(b-n)*side);\n" +
        "    vec2 farWrong=max((r-m)*side,(n-s)*side);\n" +
        "    vec2 reversal=max(nearWrong,max(midWrong,farWrong));\n" +
        "    vec2 confidence=(1.0-smoothstep(vec2(.002),vec2(.014),reversal))*\n" +
        "                    smoothstep(vec2(.045),vec2(.128),span)*\n" +
        "                    smoothstep(vec2(.008),vec2(.030),inner);\n" +
        "    vec2 width=span/max(inner,vec2(.006));\n" +
        "    confidence*=smoothstep(vec2(1.12),vec2(1.66),width);\n" +
        // Local symmetric sigmoid. The width estimate tunes the inverse blur.
        // Fix both endpoints, preserving the direction and position of the edge.
        "    vec2 z=clamp(-(r+s)/max(span,vec2(.0001)),-1.0,1.0);\n" +
        "    vec2 power=1.0+(k-1.0)*(.86+.14*smoothstep(vec2(1.5),vec2(2.7),width));\n" +
        "    vec2 contracted=z*power*inversesqrt(1.0+(power*power-1.0)*z*z);\n" +
        "    vec2 delta=(contracted-z)*(.50*span);\n" +
        "    vec2 weight=inner*inner*confidence;\n" +
        "    return vec2(dot(delta,weight)/max(.000001,weight.x+weight.y),\n" +
        "                max(confidence.x,confidence.y));\n" +
        "}\n" +
        "\n" +
        // Preserve narrow features such as a strand or line whose two opposite
        // slopes agree with the larger-scale extremum. A lone impulse without wider
        // support is not eligible. This condition is independent of edge polarity.
        "float strokeLift(vec2 a,vec2 b,vec2 m,vec2 n,float level) {\n" +
        "    vec2 side=sign(a+b);\n" +
        "    vec2 weak=min(a*side,b*side), extent=min(m*side,n*side);\n" +
        "    vec2 confidence=smoothstep(vec2(.007),vec2(.045),weak)*\n" +
        "                    smoothstep(vec2(.015),vec2(.060),extent-weak)*\n" +
        "                    smoothstep(vec2(.048),vec2(.115),extent);\n" +
        "    float value=dot(-side*confidence,min(extent*.32,vec2(.064)));\n" +
        "    return value*mix(.58,1.0,level)/max(1.0,confidence.x+confidence.y);\n" +
        "}\n" +
        "\n" +
        "float lightClarity(vec2 uv,vec2 pixel,vec3 raw,vec3 color,float y,vec2 a,vec2 b) {\n" +
        "    vec2 dx=vec2(3.5*uTexel.x,0.0),dy=vec2(0.0,3.5*uTexel.y);\n" +
        "    vec2 m=vec2(lum(uv-dx),lum(uv-dy))-y;\n" +
        "    vec2 n=vec2(lum(uv+dx),lum(uv+dy))-y;\n" +
        "    float level=uBoost==2 ? 1.0 : 0.0;\n" +
        "    vec2 edge=edgeProfile(a,b,m,n,m,n,mix(2.0,3.0,level));\n" +
        "    vec3 delta=color-raw;\n" +
        "    float v=(edge.x-dot(delta,Y))*(.86*edge.y);\n" +
        "    v+=strokeLift(a,b,m,n,level)*.72;\n" +
        "    vec2 inner=max(abs(a),abs(b)), outer=max(abs(m),abs(n));\n" +
        "    float gate=smoothstep(.016,.062,max(inner.x,inner.y))*(1.0-edge.y);\n" +
        "    gate*=smoothstep(.036,.089,max(outer.x,outer.y));\n" +
        "    gate*=1.0-smoothstep(.18,.40,max(inner.x,inner.y));\n" +
        "    gate*=smoothstep(.006,.042,max(min(abs(a.x),abs(b.x)),min(abs(a.y),abs(b.y))));\n" +
        "    float value=-.25*dot(1.35*(a+b)+.38*(m+n),vec2(1.0));\n" +
        "    vec2 low=min(min(m,n),min(a,b)),high=max(max(m,n),max(a,b));\n" +
        "    float center=v+dot(delta,Y);\n" +
        "    gate*=smoothstep(.020,.071,length(m-n));\n" +
        "    v+=clamp(gate*clamp(value,-.065,.065)*mix(.65,.96,level),\n" +
        "             min(0.0,min(low.x,low.y)-center),max(0.0,max(high.x,high.y)-center));\n" +
        // Opposite slopes over two distances distinguish a line from a
        // low-amplitude block step without additional texture reads.
        "    vec2 signY=sign(a+b), lat=min(signY*a,signY*b);\n" +
        "    vec2 extent=min(signY*m,signY*n);\n" +
        "    vec2 ridge=smoothstep(vec2(.012),vec2(.046),lat)*\n" +
        "               smoothstep(vec2(.02),vec2(.065),extent-lat);\n" +
        "    vec2 response=clamp(-(a+b)*.28,vec2(-.040),vec2(.040));\n" +
        "    v+=dot(ridge,response)*mix(.59,.92,level)/max(1.0,ridge.x+ridge.y);\n" +
        // A narrow feature has two flanks and consistent curvature. Fit its
        // direction from the local slopes and curvature together, so the
        // response varies less as the peak moves between sample centers.
        "    vec2 lap=a+b, strength=abs(lap);\n" +
        "    vec2 support=signY*(m+n);\n" +
        "    float rangeY=max(high.x,high.y)-min(low.x,low.y);\n" +
        "    vec2 grad=b-a;\n" +
        "    vec2 power=grad*grad+lap*lap;\n" +
        "    float total=power.x+power.y;\n" +
        "    float aniso=abs(power.x-power.y)/(total+.00022);\n" +
        "    float stable=smoothstep(.032,.048,rangeY)*(1.0-smoothstep(.074,.132,rangeY));\n" +
        "    float taper=1.0-smoothstep(.042,.091,max(inner.x,inner.y));\n" +
        "    float balance=stable*taper*(1.0-edge.y);\n" +
        "    vec2 strong=smoothstep(vec2(.002),vec2(.015),strength);\n" +
        "    vec2 sides=smoothstep(vec2(.001),vec2(.009),max(lat,extent));\n" +
        "    vec2 matched=strong*sides*smoothstep(vec2(.0001),vec2(.010),support);\n" +
        "    vec2 region=clamp(power/(total+.0002),vec2(0.),vec2(1.));\n" +
        "    vec2 peak=matched*(.40+.60*region);\n" +
        // Linear interpolation blurs detail most halfway between samples.
        // Compensate where the line has support and smooth scattered noise.
        "    float fine=dot(lap*peak,.52+pixel*(1.0-pixel)*.72);\n" +
        "    v-=clamp(fine,-.042,.042)*balance*mix(.74,1.00,level);\n" +
        "    float quiet=1.-aniso*.69;\n" +
        "    float speck=dot(lap,vec2(1.0));\n" +
        "    v+=.162*quiet*taper*(1.0-edge.y)*smoothstep(.035,.047,rangeY)*clamp(speck,-.07,.07);\n" +
        "    float cap=mix(.087,.131,level);\n" +
        "    vec3 lo=max(-color,-cap-delta), hi=min(1.0-color,cap-delta);\n" +
        "    return clamp(v,max(lo.r,max(lo.g,lo.b)),min(hi.r,min(hi.g,hi.b)));\n" +
        "}\n" +
        "\n" +
        "#endif\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        "uniform highp int uAiSr;\n" +
        "uniform highp int uMultiSr;\n" +
        "uniform highp int uPastCount;\n" +
        "uniform highp sampler2D uPast2;\n" +
        "uniform highp sampler2D uPast3;\n" +
        "uniform highp sampler2D uPast4;\n" +
        // Bottom-left framebuffer space, center plus radii. A zero radius disables tracking.
        "uniform highp vec4 uFace;\n" +
        // 12 phase-aware inputs, 16 learned nonlinear units, one luma residual.
        // The bias-free model is odd under contrast reversal. Four cell samples
        // estimate the slope relative to the existing axial differences.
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
        // Two-frame reconstruction along the dominant local source axis. History is
        // the preceding corrected real image, stored in *output* orientation. uvX/Y
        // are source-pixel derivatives taken outside non-uniform control flow.
        "float hiroMulti(highp sampler2D priorTex,vec3 current,vec2 f,vec3 raw,vec2 a,vec2 b,vec2 uvX,vec2 uvY) {\n" +
        "    ivec2 p=ivec2(gl_FragCoord.xy), sz=textureSize(priorTex,0);\n" +
        "    if (any(lessThan(p,ivec2(4))) || any(greaterThanEqual(p,sz-4))) return 0.0;\n" +
        "    vec2 axis=mix(vec2(1.0,0.0),vec2(0.0,1.0),step(abs(a.x)+abs(b.x),abs(a.y)+abs(b.y)));\n" +
        "    float activity=dot(axis,abs(a)+abs(b));\n" +
        "    if (uBoost>0 && activity<.085) {\n" +
        // Quiet texture has too little curvature for reliable displacement.
        // Keep the unregistered part weak to avoid dragging older samples
        // through a change of direction. The registered pass below does
        // most of the work when a local contrast profile can be matched.
        "        vec3 err=texelFetch(priorTex,p,0).rgb-current;\n" +
        "        float trust=1.0-smoothstep(.011,.032,magnitude(err));\n" +
        "        trust*=smoothstep(.004,.016,activity)*(1.0-smoothstep(.043,.085,activity));\n" +
        "        return .19*trust*dot(err,Y);\n" +
        "    }\n" +
        "    if (activity<0.06) return 0.0;\n" +
        "    vec3 prev=texelFetch(priorTex,p,0).rgb;\n" +
        "    vec3 diff=prev-current;\n" +
        "    float dc=dot(diff,Y);\n" +
        "    if (abs(dc)<.004 || abs(dc)>.24 || magnitude(diff-dc)>.055) return 0.0;\n" +
        "\n" +
        // Project decoded axes onto the feedback image, including rotation
        // and mirrors. Reject ambiguous projections. Never sample off screen.
        "    vec2 dir=vec2(dot(axis,uvX),dot(axis,uvY));\n" +
        "    float ratio=dot(uRatio,axis);\n" +
        "    if (ratio<.32 || ratio>.95) return 0.0;\n" +
        "    ivec2 stepPx=ivec2(clamp(round(dir/ratio),-1.0,1.0));\n" +
        "    if (abs(stepPx.x)+abs(stepPx.y)!=1) return 0.0;\n" +
        "    int n=int(clamp(round(1.0/ratio),1.0,3.0));\n" +
        "    float pl=dot(texelFetch(priorTex,p-n*stepPx,0).rgb,Y);\n" +
        "    float pr=dot(texelFetch(priorTex,p+n*stepPx,0).rgb,Y);\n" +
        "    float yl=dot(a,axis),yr=dot(b,axis),pc=dot(prev,Y);\n" +
        "    float gc=.5*(yr-yl),gh=.5*(pr-pl);\n" +
        "    float hc=yr+yl,hh=pl+pr-2.0*pc;\n" +
        "    float g=.5*(gc+gh),h=.5*(hc+hh);\n" +
        "\n" +
        // Least-squares displacement in source pixels. Fit both brightness
        // and slope constancy so curvature constrains motion near an extremum.
        "    float d=-(dc*g+.6*(gh-gc)*h)/(g*g+.6*h*h+.00015);\n" +
        "    float disagreement=abs(dc+d*g)+abs(gh-gc+d*h);\n" +
        "    float valid=(1.0-smoothstep(.022,.058,disagreement))*smoothstep(.06,.16,activity);\n" +
        "    valid*=smoothstep(.095,.19,abs(h))*(1.0-smoothstep(.10,.24,abs(hc-hh)));\n" +
        "    valid*=smoothstep(.004,.025,abs(dc));\n" +
        "    valid*=smoothstep(.06,.30,abs(d))*(1.0-smoothstep(.62,.95,abs(d)));\n" +
        "\n" +
        // Prefer samples for which the reprojected prior image has its
        // original sampling lattice closer to this output pixel.
        "    float phase=dot(axis,f);\n" +
        "    float center=abs(fract(phase+d)-.5);\n" +
        "    float toPrior=valid*smoothstep(-.25,.17,center-abs(phase-.5));\n" +
        "    if (toPrior<=0.0) return 0.0;\n" +
        "\n" +
        // Reject disocclusions and unrelated texture on the tangent axis.
        "    vec2 side=axis.yx;\n" +
        "    vec2 along=vec2(dot(side,uvX),dot(side,uvY));\n" +
        "    ivec2 delta=ivec2(clamp(round(along*float(n)/ratio),-3.0,3.0));\n" +
        "    float top=dot(texelFetch(priorTex,p-delta,0).rgb,Y)-pc;\n" +
        "    float bottom=dot(texelFetch(priorTex,p+delta,0).rgb,Y)-pc;\n" +
        "    float mismatch=max(abs(top-dot(a,side)),abs(bottom-dot(b,side)));\n" +
        "    toPrior*=1.0-smoothstep(.030,.078,mismatch);\n" +
        "    if (toPrior<=0.0) return 0.0;\n" +
        "\n" +
        // Fractional reprojection works for either NEAREST or LINEAR history.
        // Bound the luma update after compensating for interpolation blur.
        "    float shift=clamp(d/ratio,-3.0,3.0);\n" +
        "    int q=int(floor(shift));\n" +
        "    float v0=dot(texelFetch(priorTex,p+q*stepPx,0).rgb,Y);\n" +
        "    float v1=dot(texelFetch(priorTex,p+(q+1)*stepPx,0).rgb,Y);\n" +
        "    float aligned=mix(v0,v1,fract(shift));\n" +
        "    toPrior*=1.0-smoothstep(.035,.085,abs(aligned-dot(raw,Y)));\n" +
        "    float residual=aligned-dot(current,Y)-.11*mix(hc,hh,.35);\n" +
        "    return .80*toPrior*clamp(residual,-.037,.037);\n" +
        "}\n" +
        // Stabilize the final, enhanced luma at rest or on a short local pan.
        // Check both axial and diagonal offsets in the preceding real output.
        // Match color first, then require agreement of both signed slopes around
        // the candidate. Never pull a new outline from history onto a flat area.
        "float settle(vec3 now,vec2 a,vec2 b,vec2 ux,vec2 uy) {\n" +
        "    ivec2 p=ivec2(gl_FragCoord.xy), size=textureSize(uHistory,0);\n" +
        "    vec2 activity=abs(a)+abs(b);\n" +
        "    float edge=max(activity.x,activity.y);\n" +
        "    if (edge<.012 || any(lessThan(p,ivec2(6))) || any(greaterThanEqual(p,size-6)) ||\n" +
        "        (uCompareX>0.0 && gl_FragCoord.x-uCompareX<6.0)) return 0.0;\n" +
        // Map the two coded axes to the history orientation, including rotations.
        "    vec2 xDir=vec2(ux.x,uy.x),yDir=vec2(ux.y,uy.y);\n" +
        "    vec2 norm=vec2(dot(xDir,xDir),dot(yDir,yDir));\n" +
        "    if (min(norm.x,norm.y)<.090 || max(norm.x,norm.y)>.69) return 0.0;\n" +
        "    ivec2 x=ivec2(round(xDir/norm.x)),y=ivec2(round(yDir/norm.y));\n" +
        "    if (x.x*y.y==x.y*y.x || any(greaterThan(abs(x)+abs(y),ivec2(3)))) return 0.0;\n" +
        "    ivec2 pos=p;\n" +
        "    vec3 delta=texelFetch(uHistory,p,0).rgb-now;\n" +
        "    float best=.70*magnitude(delta)+.30*abs(dot(delta,Y));\n" +
        // Four axial samples one decoded pixel away estimate the better
        // direction along each axis. At 2x, the next four taps cover two
        // half-pixel axial moves and two diagonal moves. Reverse the less
        // certain component for the second diagonal. If both stages fail
        // to find a close match, try the two remaining diagonals or, for
        // a large initial mismatch, two longer oblique displacements.
        // Each offset is at most two output pixels per component, leaving
        // room for the signed profile check inside the six-pixel border.
        "    if (best>.004) {\n" +
        "        vec4 sides;\n" +
        "        for (int k=0;k<4;++k) {\n" +
        "            ivec2 q=p+((k<2)?x:y)*((k%2==0)?1:-1);\n" +
        "            vec3 test=texelFetch(uHistory,q,0).rgb-now;\n" +
        "            float score=.70*magnitude(test)+.30*abs(dot(test,Y))+.0002;\n" +
        "            sides[k]=score;\n" +
        "            if (score<best) {best=score;delta=test;pos=q;}\n" +
        "        }\n" +
        "        if (best>.007) {\n" +
        "            bool refine=all(greaterThan(abs(x)+abs(y),ivec2(1)));\n" +
        "            ivec2 xx=ivec2(sign(vec2(x)))*(sides.x<sides.y?1:-1);\n" +
        "            ivec2 yy=ivec2(sign(vec2(y)))*(sides.z<sides.w?1:-1);\n" +
        "            ivec2 across=abs(sides.x-sides.y)>abs(sides.z-sides.w)?xx-yy:yy-xx;\n" +
        "            bool oblique=best>.045;\n" +
        "            for (int k=0;k<6;++k) {\n" +
        "                if (k==4 && (!refine || best<.007)) break;\n" +
        "                ivec2 stepPx=refine?(k==0?xx:k==1?yy:k==2?xx+yy:k==3?across:\n" +
        "                    k==4?(oblique?xx*2+yy:-xx-yy):(oblique?xx+yy*2:-across)):\n" +
        "                                    ivec2(k<2?1:-1,k%2==0?1:-1);\n" +
        "                ivec2 q=p+stepPx;\n" +
        "                vec3 test=texelFetch(uHistory,q,0).rgb-now;\n" +
        "                float score=.70*magnitude(test)+.30*abs(dot(test,Y))+.0006;\n" +
        "                if (score<best) {best=score;delta=test;pos=q;}\n" +
        "            }\n" +
        "        }\n" +
        "    }\n" +
        "    if (best>.069) return 0.0;\n" +
        "    float error=dot(delta,Y);\n" +
        "    float trust=(1.0-smoothstep(.038,.069,best))*\n" +
        "                (1.0-smoothstep(.012,.031,magnitude(delta-error)));\n" +
        "    float center=dot(now,Y)+error;\n" +
        "    vec2 before=vec2(dot(texelFetch(uHistory,pos-x,0).rgb,Y),\n" +
        "                     dot(texelFetch(uHistory,pos-y,0).rgb,Y))-center;\n" +
        "    vec2 after=vec2(dot(texelFetch(uHistory,pos+x,0).rgb,Y),\n" +
        "                    dot(texelFetch(uHistory,pos+y,0).rgb,Y))-center;\n" +
        // Local contrast may have been raised by the spatial pass. Compare the
        // shape after fitting one bounded contrast factor, never the edge sign.
        "    float scale=clamp((dot(a,before)+dot(b,after))/(dot(a,a)+dot(b,b)+.0001),.82,2.0);\n" +
        "    vec2 miss=max(abs(before-scale*a),abs(after-scale*b));\n" +
        "    float bound=.039+.28*min(edge,.30);\n" +
        "    trust*=1.0-smoothstep(bound,2.1*bound,max(miss.x,miss.y));\n" +
        "    float shape=1.0-smoothstep(.45*bound,1.2*bound,max(miss.x,miss.y));\n" +
        // A true crest has opposite signed slopes on its two flanks.
        // Require stronger shape agreement away from a registered crest.
        "    vec2 support=min(abs(a),abs(b))*step(vec2(0),a*b);\n" +
        "    float crest=smoothstep(.008,.04,max(support.x,support.y));\n" +
        "    float follow=mix(.66,.97,max(crest,shape));\n" +
        "    return clamp(follow*trust*error*smoothstep(.012,.026,edge),-.026,.026);\n" +
        "}\n" +
        // Explicitly registered, confidence-masked real frames. Each observation must
        // agree independently with this frame. Do not chain motion through a cut.
        "float pastDetail(vec3 current,vec2 f,vec3 raw,vec2 a,vec2 b,vec2 ux,vec2 uy) {\n" +
        "    if (uCompareX>0.0 && gl_FragCoord.x-uCompareX<4.0) return 0.0;\n" +
        "    float one=hiroMulti(uHistory,current,f,raw,a,b,ux,uy);\n" +
        "    if (uBoost<=0 || uPastCount<2) return one;\n" +
        "    float two=hiroMulti(uPast2,current,f,raw,a,b,ux,uy);\n" +
        "    float three=0.0, four=0.0;\n" +
        "    if (uPastCount>=3) three=hiroMulti(uPast3,current,f,raw,a,b,ux,uy);\n" +
        "    if (uPastCount>=4) four=hiroMulti(uPast4,current,f,raw,a,b,ux,uy);\n" +
        "    vec4 residual=vec4(one,two,three,four);\n" +
        // Rejected samples do not dilute accepted ones. Closer matches have
        // temporal priority; contradictory evidence naturally cancels.
        "    vec4 w=vec4(1.0,0.84,0.70,0.56);\n" +
        "    float denom=dot(w,smoothstep(vec4(.0001),vec4(.002),abs(residual)));\n" +
        // With at least two matching quiet observations the mean is a more
        // reliable denoising reference than any single corrected frame.
        "    vec2 variation=abs(a)+abs(b);\n" +
        "    float quiet=1.0-smoothstep(.04,.082,max(variation.x,variation.y));\n" +
        "    float confidence=1.0+.48*quiet*smoothstep(1.0,2.0,denom);\n" +
        "    return confidence*dot(residual,w)/max(1.0,denom);\n" +
        "}\n" +
        "\n" +
        // Average along an edge, never across the dominant gradient. The 2.25 pixel
        // estimates are less affected by sample stair steps than the central slope.
        // Reject corners, without imposing an axis preference on diagonal lines.
        "float contourBias(vec2 uv,float y,vec2 a,vec2 b,vec2 m,vec2 n,vec2 sobel,float support) {\n" +
        "    vec2 normal=.76*sobel+.24*(n-m);\n" +
        "    float norm2=dot(normal,normal);\n" +
        "    if (norm2<.0016) return 0.0;\n" +
        "    vec2 axis=normal*inversesqrt(norm2);\n" +
        "    float agreement=dot(axis,b-a)*inversesqrt(dot(b-a,b-a)+.00012);\n" +
        "    float diagonal=smoothstep(.018,.19,min(abs(axis.x),abs(axis.y)));\n" +
        "    float stable=diagonal*smoothstep(.58,.96,agreement);\n" +
        "    if (stable<.01) return 0.0;\n" +
        "    vec2 t=vec2(-axis.y,axis.x)*uTexel;\n" +
        "    vec2 along=vec2(lum(uv-1.06*t),lum(uv+1.06*t))-y;\n" +
        "    vec2 outer=vec2(lum(uv-1.94*t),lum(uv+1.94*t))-y;\n" +
        "    float limit=.014+.26*sqrt(norm2);\n" +
        "    float fine=1.0-smoothstep(.48*limit,1.25*limit,max(abs(along.x),abs(along.y)));\n" +
        "    float far=1.0-smoothstep(.52*limit,1.32*limit,max(abs(outer.x),abs(outer.y)));\n" +
        "    float bias=.285*dot(along,vec2(1.0))+.165*far*dot(outer,vec2(1.0));\n" +
        "    return clamp(bias,-.054,.054)*fine*stable*support;\n" +
        "}\n" +
        "\n" +
        // Restore contrast in softer interwoven material. Suppress phase sharpening
        // when a broad signal is absent, and keep the original detail on plateaus.
        "float weave(vec2 a,vec2 b,vec2 m,vec2 n,vec2 r,vec2 s,float halo,float level) {\n" +
        "    vec2 grad=b-a, med=n-m;\n" +
        "    vec2 span=max(abs(a),abs(b));\n" +
        "    vec2 range=max(abs(m),abs(n));\n" +
        "    float near=max(span.x,span.y), middle=max(range.x,range.y);\n" +
        "    float activity=length(grad);\n" +
        "    float variations=length(med);\n" +
        "    float gate=smoothstep(.012,.044,near)*smoothstep(.028,.075,middle);\n" +
        "    gate*=1.0-smoothstep(.26,.55,max(activity,near));\n" +
        "    gate*=1.0-smoothstep(.22,.39,middle-near);\n" +
        "    gate*=1.0-.95*halo;\n" +
        // Require supporting samples at neighboring radii; reject weak one-pixel
        // discontinuities in otherwise flat macroblocks.
        "    float consistency=dot(grad,med)/max(.0001,activity*variations);\n" +
        "    float shape=smoothstep(.012,.072,variations)*smoothstep(-.4,.55,consistency);\n" +
        "    float crossing=smoothstep(.009,.038,min(span.x,span.y));\n" +
        "    float rich=max(crossing,shape);\n" +
        "    rich=max(rich,smoothstep(.035,.095,variations)*.64);\n" +
        "    float fine=-.25*dot(a+b,vec2(1.0));\n" +
        "    float mid=-.25*dot(m+n,vec2(1.0));\n" +
        "    float broad=-.25*dot(r+s,vec2(1.0));\n" +
        "    float band=1.28*fine+.92*mid+.32*broad;\n" +
        "    float lift=clamp(band,-.104,.104)*gate*rich*mix(.96,1.34,level);\n" +
        "    return lift*(.45+.55*smoothstep(-.0003,.0004,fine*band));\n" +
        "}\n" +
        "\n" +
        // On a thin line both far samples return to the same background. Estimate
        // the line peak and the fraction of line coverage at the present point.
        // Narrow the shoulders by a soft power law. Never invert their polarity.
        "vec2 lineProfile(vec2 a,vec2 b,vec2 m,vec2 n,vec2 r,vec2 s,float level) {\n" +
        "    vec2 base=.5*(r+s);\n" +
        "    vec2 polarity=sign(base);\n" +
        "    vec2 peak=abs(base)+max(vec2(0.0),max(max(-a*polarity,-b*polarity),\n" +
        "                                        max(-m*polarity,-n*polarity)));\n" +
        "    vec2 t=clamp(abs(base)/max(vec2(.0001),peak),0.0,1.0);\n" +
        "    vec2 confidence=smoothstep(vec2(.030),vec2(.095),peak)*\n" +
        "                    (1.0-smoothstep(.08*peak+.001,.35*peak+.003,abs(r-s)))*\n" +
        "                    smoothstep(vec2(.009),vec2(.040),max(abs(a),abs(b)));\n" +
        "    vec2 faint=1.0-smoothstep(vec2(.14),vec2(.31),peak);\n" +
        "    vec2 v=base*(1.0-t*(mix(1.14,1.23,level)+.18*faint));\n" +
        "    vec2 w=peak*confidence;\n" +
        "    return vec2(dot(v,w)/max(.00001,w.x+w.y),\n" +
        "                max(confidence.x,confidence.y)*mix(.68,.91,level));\n" +
        "}\n" +
        "\n" +
        // A wider base supports low-contrast contours after a severely compressed
        // upload. The three radii are in decoded pixels, not screen pixels. Luma
        // changes only; the support and intensity bounds apply *after* AI and fusion.
        "float hiroClarity(vec2 uv,vec2 phase,vec3 raw,vec3 color,float y,vec2 a,vec2 b,\n" +
        "                  float restore,float halo,float extra,vec2 ux,vec2 uy) {\n" +
        "    vec2 peak=max(abs(a),abs(b)), trough=min(abs(a),abs(b));\n" +
        "    float nearEdge=max(peak.x,peak.y);\n" +
        "    if (nearEdge<.006) return 0.0;\n" +
        "    float level=uBoost==2 ? 1.0 : 0.0;\n" +
        "    vec2 dx=vec2(uTexel.x,0.0), dy=vec2(0.0,uTexel.y);\n" +
        "    vec2 m=vec2(lum(uv-2.25*dx),lum(uv-2.25*dy))-y;\n" +
        "    vec2 n=vec2(lum(uv+2.25*dx),lum(uv+2.25*dy))-y;\n" +
        "    vec2 r=vec2(lum(uv-4.5*dx),lum(uv-4.5*dy))-y;\n" +
        "    vec2 s=vec2(lum(uv+4.5*dx),lum(uv+4.5*dy))-y;\n" +
        "    float fine=-.25*dot(a+b,vec2(1));\n" +
        "    float middle=-.25*dot(m+n,vec2(1));\n" +
        "    float coarse=-.25*dot(r+s,vec2(1));\n" +
        "    vec2 side=abs(a-b);\n" +
        "    float clarityTexture=smoothstep(.012,.080,nearEdge);\n" +
        "    float span=max(side.x,side.y);\n" +
        "    float extreme=smoothstep(.20,.54,max(span,nearEdge));\n" +
        "    float activity=max(trough.x,trough.y);\n" +
        // Isolated compression speckles at the top/bottom of a four-pixel
        // block and adjacent ringing should not become new outlines.
        "    float signal=smoothstep(.011,.060,max(span,activity));\n" +
        "    float agreement=smoothstep(-.001,.0002,fine*middle);\n" +
        "    float broad=smoothstep(.012,.065,max(abs(m.x-n.x),abs(m.y-n.y)));\n" +
        "    float strength=mix(.68,1.17,level)*(.90+.10*restore);\n" +
        "    float stability=signal*(1.0-.86*halo);\n" +
        "    float flatSkin=0.0,focus=0.0;\n" +
        "    if (uFace.z>=1.0 && uFace.w>=1.0) {\n" +
        "        vec2 z=(gl_FragCoord.xy-uFace.xy)/uFace.zw;\n" +
        "        float face=1.0-smoothstep(.72,1.18,dot(z,z));\n" +
        "        vec2 q=(vec2(abs(z.x),z.y)-vec2(.36,.18))*vec2(2.9,4.8);\n" +
        "        float eyes=1.0-smoothstep(.32,1.72,dot(q,q));\n" +
        "        float hair=(1.0-smoothstep(1.22,2.5,dot(z,z)))*smoothstep(.25,.78,z.y);\n" +
        "        float cloth=(1.0-smoothstep(1.15,2.55,abs(z.x)))*\n" +
        "                    smoothstep(.92,1.55,-z.y)*(1.0-smoothstep(3.1,4.3,-z.y));\n" +
        "        focus=max(eyes,max(.75*hair,.42*cloth));\n" +
        "        flatSkin=face*(1.0-smoothstep(.043,.15,nearEdge))*(1.0-eyes);\n" +
        "    }\n" +
        // Highlights and low-signal shadow noise get less gain. A local face
        // estimate steers texture detail without synthesizing facial geometry.
        "    float light=smoothstep(.012,.11,y)*(1.0-smoothstep(.87,.995,y));\n" +
        "    float skinGain=1.0-.70*flatSkin;\n" +
        "    float support=stability*clarityTexture*(.52+.48*light)*skinGain;\n" +
        "    float narrow=(1.12*fine+.48*middle)*(.45+.55*agreement);\n" +
        "    float wider=.235*coarse*broad*(1.0-smoothstep(.16,.37,abs(coarse)));\n" +
        "    float lift=(narrow+wider)*strength*support*(1.0-.78*extreme)*(1.0+.5*focus);\n" +
        // Leave very quiet oscillations alone. Preserve color by limiting the
        // same signed residual against every channel and the original signal.
        "    float proposed=lift+extra*(.93+.15*level)*skinGain*(1.0-.65*halo);\n" +
        "    float cap=mix(.098,.155,level);\n" +
        "    float supported=activity*smoothstep(.003,.022,activity);\n" +
        "    float latitude=min(.050,.50*supported)*support*(1.0-extreme);\n" +
        "    float lower=min(0.0,min(min(a.x,a.y),min(b.x,b.y)))-latitude;\n" +
        "    float upper=max(0.0,max(max(a.x,a.y),max(b.x,b.y)))+latitude;\n" +
        "    vec3 delta=color-raw;\n" +
        // Four corner samples supplement the axial taps. A smoothed normal
        // keeps the interpolation direction stable across a slanted feature.
        "    vec2 nw=vec2(lum(uv-dx-dy),lum(uv+dx-dy))-y;\n" +
        "    vec2 sw=vec2(lum(uv-dx+dy),lum(uv+dx+dy))-y;\n" +
        "    vec2 sobel=.5*(b-a)+.25*vec2(dot(nw+sw,vec2(-1,1)),dot(sw-nw,vec2(1)));\n" +
        "    float curve=contourBias(uv,y,a,b,m,n,sobel,1.0-.62*halo);\n" +
        "    vec2 edge=edgeProfile(a,b,m,n,r-curve,s-curve,mix(2.65,4.55,level));\n" +
        "    edge.x+=curve;\n" +
        "    float confidence=edge.y*skinGain*(.90+.10*level);\n" +
        "    float target=edge.x-dot(delta,Y);\n" +
        "    float stroke=strokeLift(a,b,m,n,level)*skinGain;\n" +
        "    proposed=mix(proposed,target,confidence)+stroke;\n" +
        "    vec2 line=lineProfile(a,b,m,n,r,s,level);\n" +
        "    float blend=line.y*(1.0-edge.y)*skinGain;\n" +
        "    proposed=mix(proposed,line.x-dot(delta,Y),blend);\n" +
        // Direct texture gain away from single edges and coherent lines.
        "    float textureLift=weave(a,b,m,n,r,s,halo,level)*skinGain;\n" +
        "    textureLift*=(1.0-.84*confidence)*(1.0-.66*blend)*(.55+.45*light);\n" +
        // A new texture term must not introduce a secondary peak beside a line.
        "    vec2 floorY=min(min(m,n),min(r,s)), ceilingY=max(max(m,n),max(r,s));\n" +
        "    floorY=min(floorY,min(nw,sw));\n" +
        "    ceilingY=max(ceilingY,max(nw,sw));\n" +
        "    float center=proposed+dot(delta,Y);\n" +
        // Confirm two-dimensional detail outside a single line or a simple
        // ramp. Narrow lines return to the same level on the two far flanks.
        "    float support2=smoothstep(.020,.076,length(r-s));\n" +
        "    float crossAxis=smoothstep(.018,.068,min(peak.x,peak.y));\n" +
        "    float radius=smoothstep(.023,.082,min(ceilingY.x-floorY.x,ceilingY.y-floorY.y));\n" +
        "    float twoD=support2*crossAxis*radius;\n" +
        "    float mixed=mix(1.08,1.65,twoD);\n" +
        "    textureLift*=support2*mixed;\n" +
        "    textureLift=clamp(textureLift,min(0.0,min(floorY.x,floorY.y)-center),\n" +
        "                      max(0.0,max(ceilingY.x,ceilingY.y)-center));\n" +
        "    proposed+=textureLift;\n" +
        // Magnitudes of the curvatures normal and tangent to a thin structure.
        // The mixed derivative distinguishes a diagonal stroke from a speckle.
        "    vec2 curvature=a+b;\n" +
        "    float trace=curvature.x+curvature.y;\n" +
        "    float twiceXY=.5*dot(nw-sw,vec2(1,-1));\n" +
        "    float spread=length(vec2(curvature.x-curvature.y,twiceXY));\n" +
        "    float ridgeGate=smoothstep(.035,.10,spread)*\n" +
        "                    smoothstep(.42,.82,abs(trace)/(spread+.0001))*\n" +
        "                    (1.0-smoothstep(1.30,2.25,abs(trace)/(spread+.0001)));\n" +
        "    vec2 signChange=min(a*sign(trace),b*sign(trace));\n" +
        "    ridgeGate*=smoothstep(.002,.025,max(signChange.x,signChange.y));\n" +
        "    float opposite=dot(curvature,m+n);\n" +
        "    ridgeGate*=smoothstep(.0007,.004,opposite);\n" +
        "    ridgeGate*=1.0-smoothstep(.135,.30,nearEdge);\n" +
        "    ridgeGate*=1.0-smoothstep(.13,.26,max(max(abs(r.x),abs(r.y)),max(abs(s.x),abs(s.y))));\n" +
        "    ridgeGate*=skinGain*(1.0-.94*halo)*(1.0-edge.y);\n" +
        "    float ridgeExtra=clamp(-.36*trace,-.056,.056)*ridgeGate*mix(.63,1.0,level);\n" +
        "    proposed+=ridgeExtra;\n" +
        "    lower+=min(ridgeExtra,0.0);\n" +
        "    upper+=max(ridgeExtra,0.0);\n" +
        // Estimate the structure tensor from gradients at the four half-pixel
        // cell centers. Parallel gradients support the same strand even when
        // their signs reverse. A point or a corner has no preferred direction.
        "    vec4 wing=vec4(nw,sw);\n" +
        "    vec4 lr=vec4(a.x,b.x,a.x,b.x);\n" +
        "    vec4 ud=vec4(a.y,a.y,b.y,b.y);\n" +
        "    vec4 gx=(lr+wing-ud)*vec4(-.5,.5,-.5,.5);\n" +
        "    vec4 gy=(ud+wing-lr)*vec4(-.5,-.5,.5,.5);\n" +
        "    float xx=dot(gx,gx), yy=dot(gy,gy);\n" +
        "    vec2 tensor=vec2(xx-yy,2.0*dot(gx,gy))/(xx+yy+.000026);\n" +
        "    float elongated=smoothstep(.51,.87,dot(tensor,tensor));\n" +
        // Project the Hessian onto the dominant normal. Reuse all nine
        // samples from the contour fit. Only lift aligned, low-contrast
        // oscillations, attenuating steep edges and one-sided slopes.
        "    float normal=.5*(trace+dot(tensor,vec2(curvature.x-curvature.y,twiceXY)));\n" +
        "    float gate=elongated*smoothstep(.008,.034,abs(normal));\n" +
        // Refuse low-amplitude block seams even if the local gradient aligns.
        "    float rangeY=max(0.0,max(ceilingY.x,ceilingY.y))-min(0.0,min(floorY.x,floorY.y));\n" +
        "    gate*=smoothstep(.036,.055,rangeY);\n" +
        "    gate*=smoothstep(.012,.040,nearEdge)*(1.0-smoothstep(.085,.20,nearEdge));\n" +
        "    gate*=1.0-smoothstep(.12,.26,max(length(r-s),length(n-m)));\n" +
        "    gate*=(1.0-halo)*(1.0-edge.y)*skinGain*light;\n" +
        "    vec2 wings=min(m*sign(normal),n*sign(normal));\n" +
        "    vec2 weights=vec2(.5)+vec2(.5,-.5)*tensor.x;\n" +
        "    gate*=smoothstep(.002,.018,dot(wings,weights));\n" +
        "    float strand=clamp(-.48*normal,-.028,.028)*gate*mix(.61,1.0,level);\n" +
        "    vec2 stripe=min(a*sign(normal),b*sign(normal));\n" +
        "    stripe=min(stripe,wings);\n" +
        "    float ridgeTrust=smoothstep(.0012,.009,dot(stripe,weights));\n" +
        "    float margin=strand*ridgeTrust;\n" +
        "    lower+=min(margin,0.0);\n" +
        "    upper+=max(margin,0.0);\n" +
        "    float baseY=proposed+dot(delta,Y);\n" +
        "    float lo=min(floorY.x,floorY.y), hi=max(ceilingY.x,ceilingY.y);\n" +
        "    proposed+=margin+clamp(strand-margin,min(0.0,lo-baseY),max(0.0,hi-baseY));\n" +
        // Fit a nine-point curvature estimate to broad, blurred marks.
        // Shift weight toward the near curvature on soft strokes. The variance
        // of linear sampling is f*(1-f) in decoded pixel units squared. Relative
        // to the 3/16 variance at 2x, lift between samples and ease off near
        // their centers. Reuse the source phase and nine existing taps.
        "    float lap=-(4.0*trace+dot(wing,vec4(1.0)))/6.0;\n" +
        "    float diffuse=1.0-smoothstep(.056,.135,nearEdge);\n" +
        "    float phaseBias=dot(curvature,.1875-phase*(1.0-phase));\n" +
        // Estimate mixed fourth curvature from the corners. Attenuate
        // its high-frequency companions along coherent periodic lines,
        // where boosting the same normal twice would overstate contrast.
        "    float diagonal=dot(wing,vec4(1.0))-2.0*trace;\n" +
        "    float textureEnergy=dot(curvature,curvature)+dot(side,side);\n" +
        "    float density=smoothstep(.12,.85,textureEnergy/(.00002+dot(m,m)+dot(n,n)));\n" +
        "    float parallel=elongated*(1.0-smoothstep(.083,.14,rangeY))*(1.0-blend);\n" +
        "    float cluster=1.0-parallel;\n" +
        "    float ink=clamp((.50+diffuse*(.34+.19*cluster))*lap+.27*middle+.82*phaseBias+.104*diagonal,-.095,.095);\n" +
        "    float band=smoothstep(.037,.068,rangeY)*smoothstep(.008,.028,nearEdge);\n" +
        // Accept a weaker band only with a coherent direction and
        // two-sided support or substantial fine-scale gradient energy.
        "    float faint=smoothstep(.035,.040,rangeY)*(1.0-smoothstep(.044,.082,rangeY));\n" +
        "    float aligned=elongated*max(smoothstep(.002,.016,dot(wings,weights)),density);\n" +
        "    band=max(band,aligned*faint*smoothstep(.009,.024,nearEdge));\n" +
        "    band*=smoothstep(-.00025,.00045,lap*middle)*(1.0-edge.y);\n" +
        // Steep, high-contrast silhouettes need no extra stroke correction.
        "    band*=(1.0-smoothstep(.11,.31,nearEdge))*(1.0-smoothstep(.38,.51,rangeY));\n" +
        "    band*=skinGain*light*(1.0-halo)*(1.0-.62*blend);\n" +
        "    float drawn=proposed+dot(delta,Y);\n" +
        "    float mark=band*clamp(ink-drawn,-.074,.074)*mix(.78,.94,level);\n" +
        "    vec2 flank=min(-m*sign(mark),-n*sign(mark));\n" +
        "    float reserve=smoothstep(.005,.018,dot(weights,flank));\n" +
        "    mark=mix(clamp(mark,min(0.0,lo-drawn),max(0.0,hi-drawn)),mark,reserve);\n" +
        "    proposed+=mark;\n" +
        "    lower+=min(mark,0.0);\n" +
        "    upper+=max(mark,0.0);\n" +
        // Reduce tiny oscillations in quiet patches when all three radii
        // confirm that no stronger contour is present.
        "    float quiet=1.0-smoothstep(.024,.057,max(abs(m.x-n.x),abs(m.y-n.y)));\n" +
        "    quiet*=1.0-smoothstep(.025,.052,nearEdge);\n" +
        "    quiet*=1.0-smoothstep(.038,.078,length(r-s));\n" +
        "    quiet*=smoothstep(.025,.039,nearEdge);\n" +
        "    proposed+=clamp(-.51*fine,-.0036,.0036)*quiet;\n" +
        "    float ridge=max(activity,.30*min(peak.x,peak.y));\n" +
        "    float room=min(.062,.97*ridge)*smoothstep(.008,.032,abs(textureLift));\n" +
        "    lower-=room;\n" +
        "    upper+=room;\n" +
        // Reach distant endpoints only along a measured, consistent slope.
        "    float reach=mix(confidence*edge.x+stroke,line.x,blend);\n" +
        "    lower=min(lower,reach);\n" +
        "    upper=max(upper,reach);\n" +
        "    float loRGB=-min(color.r,min(color.g,color.b));\n" +
        "    float hiRGB=1.0-max(color.r,max(color.g,color.b));\n" +
        "    float loY=max(loRGB,max(-cap-min(delta.r,min(delta.g,delta.b)),lower-dot(delta,Y)));\n" +
        "    float hiY=min(hiRGB,min( cap-max(delta.r,max(delta.g,delta.b)),upper-dot(delta,Y)));\n" +
        // History and spatial restoration share the same halo, saturation and
        // brightness bounds. An optional history update cannot widen them.
        "    float limited=clamp(proposed,min(0.0,loY),max(0.0,hiY));\n" +
        "    if (uMultiSr==1 && uUseHistory==1) {\n" +
        "        limited+=settle(color+limited,a,b,ux,uy);\n" +
        "        limited=clamp(limited,min(0.0,loY),max(0.0,hiY));\n" +
        "    }\n" +
        "    return limited;\n" +
        "}\n" +
        "\n" +
        // Joint reconstruction from H.264 and clean examples, 20x32x12x1.
        // Vectorized signed activations preserve contrast reversal and flat fields.
        "float hiroAiPlus(vec2 base,vec2 f,vec2 a,vec2 b,float y,vec3 color) {\n" +
        "    float contrast=max(max(abs(a.x),abs(a.y)),max(abs(b.x),abs(b.y)));\n" +
        "    if (contrast<=0.009) return 0.0;\n" +
        "    vec2 p=4.0*f*(1.0-f), lap=a+b, grad=b-a;\n" +
        "    float tl=lum(base), tr=lum(base+vec2(uTexel.x,0.0));\n" +
        "    float bl=lum(base+vec2(0.0,uTexel.y)), br=lum(base+uTexel);\n" +
        "    float q=br-bl-tr+tl;\n" +
        "    vec2 jump=vec2(tr-tl,bl-tl)+q*f.yx-0.5*grad;\n" +
        "    vec2 t=p*jump, d=2.0*f-1.0;\n" +
        "    vec2 uv=base+f*uTexel, other=vec2(uTexel.x,-uTexel.y);\n" +
        "    vec2 left=vec2(lum(uv-uTexel),lum(uv+other))-y;\n" +
        "    vec2 right=vec2(lum(uv+uTexel),lum(uv-other))-y;\n" +
        "    vec4 x0=vec4(4.0*lap,3.0*grad);\n" +
        "    vec4 x1=vec4(4.0*lap*p,6.0*t);\n" +
        "    vec4 x2=vec4(6.0*t*d,8.0*t*d*d);\n" +
        "    vec4 x3=vec4(3.0*(left+right),2.0*(right-left));\n" +
        "    vec4 x4=4.0*q*vec4(d,d.x*d.y,1.0);\n" +
        "    float prediction=-0.125*dot(p,lap);\n" +
        "    vec4 h,r0,r1,r2;\n" +
        "    h=mat4(-1.10892,0.41840,0.05711,-0.06873,-0.52924,0.50453,-0.19534,-0.73662,0.50638,0.92514,-0.97478,0.62043,-0.03775,0.81302,-0.19811,-2.07107)*x0;\n" +
        "    h+=mat4(0.81966,-0.05574,-0.52480,-1.05025,0.57202,-0.12716,-1.05252,0.03945,-0.28073,0.83518,-0.07953,0.85694,-0.08351,1.11548,1.79220,-0.32990)*x1;\n" +
        "    h+=mat4(0.50898,0.33221,0.68992,-2.67390,1.34609,0.30200,0.19383,1.08377,1.39339,-0.61550,-0.89391,-0.40923,-0.13958,-0.57175,-1.47309,-0.99667)*x2;\n" +
        "    h+=mat4(0.84319,0.05060,0.34670,1.57004,0.42820,0.18791,-0.70214,-1.39970,0.70180,-0.08903,-0.37902,-0.17947,-0.09266,0.48241,-1.55711,-0.48913)*x3;\n" +
        "    h+=mat4(-1.59106,-0.28610,-0.34648,0.89104,-0.01919,-0.18486,-0.09970,-0.10324,-1.05580,0.40543,0.13497,-0.39026,-1.36089,0.98934,-0.29740,-0.28899)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0=mat4(0.49265,0.08210,0.49367,-0.59986,0.49427,0.38721,-0.15053,-0.15036,-0.58683,0.75249,-1.31258,0.27650,-0.01252,-0.37556,-1.01261,-0.01870)*h;\n" +
        "    r1=mat4(-0.17385,-0.45211,0.69082,-0.04175,-1.42469,0.02303,0.86644,0.94587,-1.20034,0.33742,0.33240,-0.23779,0.63187,-0.41177,0.53704,0.16772)*h;\n" +
        "    r2=mat4(0.03993,-0.14583,-0.10055,0.60524,-0.65295,0.73621,-0.10878,0.23939,0.08470,-0.23663,-0.31608,-0.29995,0.21507,0.84964,-0.18896,-0.66317)*h;\n" +
        "    h=mat4(-0.01450,1.72939,0.29110,0.75391,0.29547,-0.02501,0.35211,1.24425,-0.31980,-0.54796,-0.11699,-0.31833,0.63001,-0.07200,0.12839,-1.04345)*x0;\n" +
        "    h+=mat4(0.26564,-1.36300,0.05037,1.26722,-0.49662,-0.17356,0.37366,0.62721,-0.12840,-2.44599,-0.36240,-0.37793,0.60953,0.77841,0.67747,0.68889)*x1;\n" +
        "    h+=mat4(0.33173,0.90096,0.11018,5.50144,-0.37088,-0.53298,0.43328,3.72024,-0.87729,-2.98017,0.57845,-2.27818,-0.27442,1.05196,-1.41530,0.60589)*x2;\n" +
        "    h+=mat4(0.38136,0.55771,-0.46856,0.88235,0.26821,0.51479,-0.79648,1.12112,-0.03228,0.46104,0.03047,1.61159,0.13290,0.01243,0.57191,0.10759)*x3;\n" +
        "    h+=mat4(-0.10737,1.04239,0.04977,-0.04951,-0.02381,-0.87398,0.05818,0.69723,0.29562,-1.60688,0.02480,-0.35025,-0.54441,0.99863,-0.34397,0.03504)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(-0.16005,0.36999,-0.87997,0.16764,-0.86738,-0.04176,0.02023,-0.50501,0.45499,-0.40499,-1.27257,-0.13252,-0.71302,-0.99950,0.86679,-0.70182)*h;\n" +
        "    r1+=mat4(-0.07787,-0.77209,0.78076,-0.33412,0.72358,-0.08182,-0.04208,0.13583,-0.10132,0.98486,-1.13054,-0.39256,0.16052,-0.65792,-0.93278,0.61286)*h;\n" +
        "    r2+=mat4(0.92229,0.01299,-0.27763,0.12625,-0.32499,-0.52075,0.17171,0.51326,0.38080,-0.74456,-0.20328,1.44853,-0.13672,0.65841,-0.66389,0.02571)*h;\n" +
        "    h=mat4(1.28288,-0.38781,0.16349,-0.64464,1.02795,0.23881,-0.47295,-0.71932,1.01779,-0.35875,0.16968,0.27394,1.74680,-0.61819,-1.27009,0.94990)*x0;\n" +
        "    h+=mat4(-0.60718,1.18371,0.49844,2.22397,-0.49350,0.38974,1.34996,2.17211,0.61367,-0.50637,0.37245,1.24302,0.35423,1.47075,-0.88410,0.54385)*x1;\n" +
        "    h+=mat4(-0.87925,0.51703,0.26513,4.11082,-0.61809,-0.98113,-0.04160,5.44105,-0.03894,0.40455,0.06723,0.45341,-0.59522,-0.63788,-0.55706,0.73073)*x2;\n" +
        "    h+=mat4(-1.67330,0.26631,-0.08315,2.46849,0.55782,0.40402,-0.06274,0.39525,-1.39973,-0.29064,0.12270,-0.77706,-0.58242,-1.26814,0.17238,-0.12232)*x3;\n" +
        "    h+=mat4(-0.43406,0.30421,0.74154,-0.13651,-0.19554,-0.17513,-0.09033,-0.33520,0.35508,0.96004,0.03281,-0.34490,0.96656,0.14770,-0.94112,-0.80417)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(-1.32061,0.95754,-0.52759,-0.32560,0.73874,-0.48782,0.92272,-0.34203,-0.14234,0.50168,2.04354,0.02399,-0.33983,0.07444,-0.06877,-1.03091)*h;\n" +
        "    r1+=mat4(0.16245,-0.33849,-0.16909,-0.32726,1.35035,-0.18929,-0.03033,0.36832,-1.42128,-0.01056,0.35942,0.72924,1.14277,-0.96800,0.32266,-0.21818)*h;\n" +
        "    r2+=mat4(0.15974,-1.36496,-1.01864,-0.86647,-0.06889,-0.76618,-0.70077,0.09930,0.32492,0.80602,0.17274,-1.54518,-0.18723,-0.36866,0.06789,0.16172)*h;\n" +
        "    h=mat4(0.92325,-0.20750,1.60180,-0.56419,0.30410,-0.39584,0.56565,-0.22463,-0.11107,-0.45280,1.29145,0.34591,0.45566,-0.24181,0.06732,-0.31497)*x0;\n" +
        "    h+=mat4(1.01460,-0.48619,1.23293,0.18254,0.67380,-0.32671,1.81827,-0.40141,-1.06490,-0.69901,-0.15701,0.37946,-0.95379,-0.22551,-0.60852,-0.32277)*x1;\n" +
        "    h+=mat4(-0.11782,0.52930,0.85986,0.56720,-0.79255,-0.01397,1.56796,-0.12609,0.06248,0.78140,-0.67078,-1.79219,-0.10585,0.76779,0.10610,0.89958)*x2;\n" +
        "    h+=mat4(-0.20499,0.09300,-0.31697,-0.04896,-0.40156,-0.28729,-0.35677,0.10044,1.39496,1.32082,0.03413,0.00276,-0.64962,-0.57676,-0.22467,0.81139)*x3;\n" +
        "    h+=mat4(-0.23616,-0.00976,1.55475,-0.01922,-0.46981,-0.17984,-0.63197,-0.03742,-0.00986,-0.03536,0.45016,-0.05049,-0.30049,-0.15182,-1.86642,0.08600)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(0.04814,-0.26694,-0.98665,-0.64279,0.51111,0.74785,-0.74853,-0.25947,-1.05185,0.33066,-0.78685,-0.12787,-1.54092,0.06892,0.21672,0.05949)*h;\n" +
        "    r1+=mat4(0.65204,-0.00207,0.01268,0.37476,-0.39669,-0.49245,0.18065,0.81825,0.24096,-0.31479,-0.41699,0.58356,0.39737,-1.46662,1.29307,-1.18130)*h;\n" +
        "    r2+=mat4(0.60706,-0.50571,0.04271,-0.71191,-0.45376,0.78232,-1.03234,-0.14357,0.00814,0.67196,-0.33093,-0.13603,0.89979,0.53554,-0.78584,0.17987)*h;\n" +
        "    h=mat4(0.33508,-1.04131,-0.02865,-2.44994,0.90839,-0.62769,0.02386,1.15995,-2.25580,0.81041,0.06348,-0.18269,-0.06693,-0.92124,0.21490,-0.57337)*x0;\n" +
        "    h+=mat4(1.06084,0.98414,-0.95591,-0.16480,0.51396,0.26592,-0.69462,0.10574,-1.49899,1.15428,-0.16849,-0.13030,0.87885,-1.07302,0.05090,0.00022)*x1;\n" +
        "    h+=mat4(0.82554,1.48783,-0.78041,1.13055,2.08785,1.30162,-0.16405,-0.04004,0.43899,-0.42700,0.25025,0.11048,-0.55110,0.93220,-0.67586,0.17181)*x2;\n" +
        "    h+=mat4(-0.99502,-0.08151,0.05793,-0.93639,-0.35732,0.93587,-0.10724,-0.13166,0.07220,0.18221,-0.20613,0.56580,1.51454,1.39819,-0.05212,0.52570)*x3;\n" +
        "    h+=mat4(-0.42790,-0.09272,-0.00486,0.00602,0.37727,-0.17764,-0.12862,-0.00563,-0.85868,-0.03970,-0.14276,-0.40159,-1.28873,0.13460,-0.07252,0.01990)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(0.59109,0.37742,1.07677,0.56309,-0.75655,0.26775,-0.58439,-0.57022,0.59010,0.15443,1.25794,-0.35052,-0.28281,0.30560,-1.07986,0.46852)*h;\n" +
        "    r1+=mat4(-0.36501,0.19765,0.45759,-0.00479,0.71796,0.38840,0.05217,0.38929,1.44584,-2.32275,-0.23797,0.48682,-0.93340,0.82757,-0.02114,-0.92552)*h;\n" +
        "    r2+=mat4(-1.58460,0.33389,0.39641,0.74129,-0.37124,-1.08437,0.03754,-0.23815,1.10647,-0.29658,-1.21612,-1.53509,0.34157,-0.05573,0.47013,-0.92337)*h;\n" +
        "    h=mat4(-0.97438,-0.65244,0.38921,-0.20791,-1.35813,0.04637,-0.25561,1.22803,-0.94884,-1.60600,-0.97318,-0.15966,-1.00554,-0.12073,0.24116,1.29731)*x0;\n" +
        "    h+=mat4(1.15314,0.56298,-0.96872,-0.09467,1.65340,-0.68332,-0.19150,1.16215,-1.16391,-0.45113,-0.13079,-0.14447,-1.36297,0.00057,0.74706,0.44549)*x1;\n" +
        "    h+=mat4(-0.08113,3.09561,-0.65686,0.37796,1.32054,-1.03262,0.62187,0.16911,0.10277,-1.42089,2.29164,-0.88410,1.16267,0.70611,-0.74757,-0.23003)*x2;\n" +
        "    h+=mat4(0.15132,-0.74378,0.76135,0.09563,0.78963,1.25980,0.68756,0.13908,-0.37004,-1.47930,-0.31093,0.35122,-0.28178,0.40358,0.73583,-0.15569)*x3;\n" +
        "    h+=mat4(0.98083,-0.12254,-0.56357,-0.32047,0.38530,0.88406,0.15413,-0.17968,-0.60354,-0.16065,-0.00337,0.76257,-0.02148,-0.24650,0.39180,0.14266)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(-0.67143,0.47455,-0.74232,-0.31451,0.74559,-0.14565,-0.21647,-0.75283,-0.52183,0.43840,-0.08920,-0.12287,-0.05539,0.43796,1.82258,0.69338)*h;\n" +
        "    r1+=mat4(-0.88268,0.23119,0.15962,-0.23505,0.75035,-0.35328,0.69700,0.31391,0.43529,-0.22039,-0.01092,-0.34553,1.14822,-0.77930,0.34915,-0.34406)*h;\n" +
        "    r2+=mat4(0.04495,-1.65826,-1.10946,0.83406,-0.33027,-0.01506,-0.66632,0.94402,0.94216,-0.30885,-0.26861,-1.07417,-0.02727,-0.05273,-0.01761,-0.21152)*h;\n" +
        "    h=mat4(-1.25348,0.62493,-0.77626,-0.60822,-0.28786,0.61741,0.00709,-1.30202,1.63575,-0.04541,-0.71104,0.24602,0.15106,-0.25981,1.66478,1.26973)*x0;\n" +
        "    h+=mat4(-0.57083,0.98601,0.60682,0.04991,-0.70596,1.01576,-0.59806,-0.50379,0.90982,-0.12297,-0.95309,0.52011,0.14887,-0.09049,0.03958,-0.34853)*x1;\n" +
        "    h+=mat4(0.11129,0.00667,1.29456,-0.13355,-0.93588,-0.35742,1.38180,-0.70890,-0.65562,0.25123,0.43536,-0.35393,0.24928,0.21836,0.72673,1.67981)*x2;\n" +
        "    h+=mat4(0.47345,-0.29284,0.72540,0.12206,0.12908,-0.71057,-0.05783,-0.02913,-1.10644,0.07128,0.32227,0.06957,0.52637,0.19303,1.42975,-0.31794)*x3;\n" +
        "    h+=mat4(-0.32546,0.15106,-1.18959,-0.07597,0.13832,-0.37945,0.51998,-0.38033,0.08010,-0.75743,-0.91137,-0.63251,-0.08454,2.35880,1.07748,-0.40227)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(1.09197,-0.43640,0.22161,0.68638,-0.07486,0.11875,-0.69938,-0.09572,-0.23582,0.10012,0.42016,-0.46785,0.29056,0.07337,0.30754,0.92017)*h;\n" +
        "    r1+=mat4(0.74532,0.22207,-0.78109,2.01072,-0.68088,-0.48581,0.57231,-0.23352,-0.17462,0.10691,0.53263,-0.04513,-0.60336,1.15754,-0.69887,-0.57548)*h;\n" +
        "    r2+=mat4(-0.27553,-0.29974,0.06845,-0.69698,0.23417,-0.08915,-0.25584,-0.36147,0.08788,1.42541,0.39142,-0.32880,0.10400,-0.37780,0.15037,-0.45525)*h;\n" +
        "    h=mat4(0.44292,-0.44860,0.23751,0.28458,0.06574,0.46863,0.17457,1.20142,-0.07870,2.08596,0.14962,-2.05631,-0.41367,0.34441,0.16246,-0.35500)*x0;\n" +
        "    h+=mat4(-0.70613,-0.56210,0.33306,-0.83240,-0.52990,0.42292,0.32717,0.27982,0.02913,-0.90423,-0.04045,1.59157,-0.02425,0.60497,0.00374,-0.68217)*x1;\n" +
        "    h+=mat4(1.66729,0.41700,0.64530,-3.36024,0.80096,1.67633,0.95992,-1.05329,-1.47492,1.31822,-1.13569,-0.37410,-0.23107,-0.73614,-0.08710,0.81930)*x2;\n" +
        "    h+=mat4(0.86331,-1.22108,0.23425,-0.58192,-0.60813,0.48429,0.29456,-1.12701,0.59385,0.84246,-0.06724,0.87519,0.08816,-0.19194,-0.01885,0.47621)*x3;\n" +
        "    h+=mat4(0.36884,0.06237,-0.15086,0.19135,-0.16354,-0.84605,-0.09038,0.28008,-0.02924,-0.44431,0.10634,0.41516,0.63040,-0.48099,-0.02860,-0.12916)*x4;\n" +
        "    h*=inversesqrt(1.0+h*h);\n" +
        "    r0+=mat4(-0.00428,-0.28839,-1.31973,-0.16160,0.32819,-0.67992,-0.44535,-0.68574,1.17387,-1.06883,-0.17401,0.97153,-0.39676,-0.18401,-0.48428,-0.67795)*h;\n" +
        "    r1+=mat4(-0.24106,0.53311,0.25176,0.85666,0.04197,-0.06295,0.38064,1.03249,-0.75258,2.08882,-1.12312,0.13639,0.41452,-0.07010,0.18210,0.64485)*h;\n" +
        "    r2+=mat4(0.10920,-0.28394,0.42500,-0.27882,0.35454,-0.33758,-0.48100,0.08568,-1.00859,-0.54845,1.25265,1.01191,-1.21606,0.07053,0.12439,1.87363)*h;\n" +
        "    prediction+=dot(r0*inversesqrt(1.0+r0*r0),vec4(-0.01853,0.02597,0.01335,0.03141));\n" +
        "    prediction+=dot(r1*inversesqrt(1.0+r1*r1),vec4(-0.03071,-0.04077,0.02372,0.02164));\n" +
        "    prediction+=dot(r2*inversesqrt(1.0+r2*r2),vec4(0.02849,0.01892,-0.02396,0.01739));\n" +
        "    float gate=smoothstep(0.009,0.048,contrast);\n" +
        "    return clamp((prediction-dot(color,Y)+y)*gate,-0.11,0.11);\n" +
        "}\n" +
        "\n" +
        "#endif\n" +
        "void main() {\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        // Evaluate derivatives before any branch, on both axes of the producer.
        "    vec2 hiroDx=dFdx(vUv)/uTexel, hiroDy=dFdy(vUv)/uTexel;\n" +
        "#endif\n" +
        "    lo=0.5*uTexel; hi=vec2(1.0)-lo;\n" +
        "    if (all(greaterThan(uBounds.zw,uBounds.xy))) {\n" +
        "        lo=max(lo,uBounds.xy); hi=max(lo,min(hi,uBounds.zw));\n" +
        "    }\n" +
        "    vec2 uv=clamp(vUv,lo,hi);\n" +
        "    vec4 c=readUV(uv);\n" +
        "#ifndef HIRO_HLG\n" +
        "    if (gl_FragCoord.x<uCompareX) { fragColor=c; return; }\n" +
        "#endif\n" +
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
        // Trace the smoother diagonal in the central cell. Its endpoints
        // must agree in luminance and the edge must cross both axes.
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
        // Apply a bounded high boost only on sloped transitions.
        "    vec2 detail=clamp(-0.065*(a+b),-0.44*valley,0.44*valley);\n" +
        "    vec2 weight=span*smoothstep(vec2(0.025),vec2(0.14),span)*step(a*b,vec2(0.0));\n" +
        "    float boost=dot(detail,weight)/(span.x+span.y+0.0001);\n" +
        // Avoid stacking a second strong boost on high-contrast Lanczos detail.
        "    float boostScale=uTier==0 ? 1.0-0.18*smoothstep(0.10,0.30,contrast) : 1.0;\n" +
        // Give mid-contrast detail more definition at native size. Back off
        // where Lanczos already sharpens the image, or near a hard transition.
        "    float textureGate=smoothstep(0.030,0.10,contrast)*(1.0-smoothstep(0.21,0.32,contrast));\n" +
        "    float extra=mix(0.60,4.0,smoothstep(0.48,0.96,min(uRatio.x,uRatio.y)));\n" +
        "    extra*=smoothstep(0.014,0.090,max(valley.x,valley.y));\n" +
        "    extra*=1.0-0.78*smoothstep(0.045,0.145,min(peak.x,peak.y));\n" +
        "    boost*=boostScale+0.54*anime+(uTier==1 ? 0.32 : 0.0)\n" +
        "           +extra*textureGate*(1.0-0.52*dark)*(uTier>=2 ? 0.28 : 1.0);\n" +
        "#ifdef HIRO_HLG\n" +
        // Use the same code difference for all channels to preserve Cb/Cr.
        // Back off in dark regions and on the steep highlight branch.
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
        // No additional fetches under pressure. Never bypass the local
        // RGB envelope, including when the full shader is unavailable.
        "        if (uBoost>0) {\n" +
        "            float gate=smoothstep(.022,.084,contrast)*(1.0-smoothstep(.23,.55,contrast));\n" +
        "            gate*=smoothstep(.007,.038,max(valley.x,valley.y));\n" +
        "            float value=-.25*dot(a+b,vec2(1.0));\n" +
        "            float limit=uBoost==2 ? .080 : .056;\n" +
        "            delta=clamp(delta+value*gate*(uBoost==2 ? 1.25 : .82),-limit,limit);\n" +
        "        }\n" +
        "        vec3 lower=c.rgb-low, upper=high-c.rgb;\n" +
        "        delta=clamp(delta,-min(lower.x,min(lower.y,lower.z)),min(upper.x,min(upper.y,upper.z)));\n" +
        "        fragColor=vec4(c.rgb+vec3(delta),c.a);\n" +
        "        return;\n" +
        "    }\n" +
        "\n" +
        // Small oscillations adjacent to a large discontinuity are blended
        // toward the quieter side, never across the strong edge.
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
        // At the crossing itself, compare to a phase-correct ideal step.
        // A high confidence edge must have a smooth orthogonal direction.
        "    vec2 residual=mix(a,b,f);\n" +
        "    vec2 crossing=smoothstep(vec2(0.18),vec2(0.40),span)*step(a*b,vec2(0))\n" +
        "                 *(1.0-smoothstep(vec2(0.04),vec2(0.09),peak.yx))\n" +
        "                 *(1.0-smoothstep(vec2(0.021),vec2(0.038),abs(residual)));\n" +
        "    crossing*=smoothstep(vec2(0.01),vec2(0.09),min(f,1.0-f));\n" +
        "    correction+=0.52*dot(crossing,residual);\n" +
        "\n" +
        // Attenuate weak oscillations parallel to a strong edge as well.
        "    vec2 parallel=smoothstep(vec2(0.10),vec2(0.25),peak.yx)\n" +
        "                 *(1.0-smoothstep(vec2(0.033),vec2(0.060),peak));\n" +
        "    correction+=0.13*dot(parallel,a+b);\n" +
        "    vec2 lap=a+b;\n" +
        // Light chroma and luma smoothing in shadows or flat animation fills.
        "    float flatGate=soft*step(0.0,max(a.x*b.x,a.y*b.y))*(1.0-smoothstep(0.013,0.032,max(span.x,span.y)))*min(1.0,max(uRatio.x,uRatio.y));\n" +
        "    correction=mix(correction,0.18*(lap.x+lap.y),0.66*flatGate);\n" +
        "    correction+=deblock(uv,a,b,peak)*(1.0-smoothstep(0.0001,0.001,min(peak.x,peak.y)));\n" +
        "\n" +
        // Only soften tiny, mostly one-dimensional steps. Add fixed
        // screen-space dither below half a code to retain fractional changes
        // in an 8-bit buffer. Flats and strong edges receive no dither.
        "    float band=smoothstep(0.001,0.0035,contrast)*(1.0-smoothstep(0.012,0.021,contrast));\n" +
        "    float drift=mix(lap.y,lap.x,step(peak.y,peak.x));\n" +
        "    float change=clamp(0.305*drift,-0.00365,0.00365);\n" +
        "    correction*=1.0-band*(1.0-smoothstep(0.001,0.005,max(valley.x,valley.y)));\n" +
        // Paired, static screen-space thresholds retain sub-code changes without
        // introducing a new random value (or visible frame-to-frame grain).
        "    vec2 cell=floor(gl_FragCoord.xy*0.5);\n" +
        "    float phase=mod(dot(floor(gl_FragCoord.xy),vec2(1.0)),2.0)-0.5;\n" +
        "    float noise=phase*fract(52.982*fract(dot(cell,vec2(0.06711056,0.00583715))));\n" +
        "    correction+=band*(change+noise*(0.96/255.0)*smoothstep(0.0002,0.001,abs(change)));\n" +
        "\n" +
        // Emphasize ink transitions. Saturate at the extrema of nearby paint.
        "    float aInk=dot(c.rgb-0.5*(low+high),Y);\n" +
        "    delta+=anime*0.12*aInk*smoothstep(0.06,0.23,contrast)*gain;\n" +
        "    float amount=min(1.0,gain*3.0);\n" +
        "    vec3 chroma=refineColor(c.rgb,w,e,n,s,a,b,span,soft);\n" +
        "    if (restore>0.0) {\n" +
        // Flat-field error and weak speckles. Isolated extrema receive a
        // stronger correction than coherent gradients or thin fine detail.
        "        float extent=max(span.x,span.y);\n" +
        "        float flatArea=1.0-smoothstep(0.021,0.064,contrast);\n" +
        "        float grain=flatArea*(1.0-smoothstep(0.028,0.072,extent));\n" +
        "        float randomPeak=smoothstep(0.002,0.017,min(peak.x,peak.y));\n" +
        "        float smoothing=grain*randomPeak*step(0.0,max(a.x*b.x,a.y*b.y));\n" +
        "        float residualY=lap.x+lap.y;\n" +
        "        correction=mix(correction,0.185*residualY,restore*smoothing);\n" +
        "        delta*=1.0-restore*smoothing;\n" +
        "\n" +
        // At block boundaries blend toward the local average, never across
        // a high-contrast object or a highly textured crossing. Source
        // positions follow the coded axes, including rotated presentation.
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
        // Remove low-amplitude alternating lobes of a compression halo.
        // The larger discontinuity still picks the quiet-side neighbor.
        "        float ring=dot(quiet,ripple)/max(1.0,ripple.x+ripple.y);\n" +
        "        vec2 oscillation=step(vec2(0.0),a*b)*smoothstep(vec2(0.011),vec2(0.025),valley)\n" +
        "            *(1.0-smoothstep(vec2(0.037),vec2(0.057),peak));\n" +
        "        correction+=restore*(0.21*ring+0.10*dot(oscillation,lap)*(1.0-smoothing));\n" +
        "\n" +
        // Reconstruct the transition of a shallow quantized ramp. Threshold
        // dither is fixed to output pixels and vanishes on true flats.
        "        float banding=smoothstep(0.008,0.014,contrast)*(1.0-smoothstep(0.022,0.035,contrast))\n" +
        "            *(1.0-smoothstep(0.003,0.009,min(peak.x,peak.y)));\n" +
        "        correction=mix(correction,0.29*drift+noise*(0.86/255.0),restore*banding*(1.0-atSeam));\n" +
        "\n" +
        // Local contrast follows slopes of consistent sign. Lift their
        // darker details a little more, leaving black, flats and peaks alone.
        "        vec2 slope=step(a*b,vec2(0))*smoothstep(vec2(0.004),vec2(0.018),valley)\n" +
        "                  *smoothstep(vec2(0.024),vec2(0.054),span)\n" +
        "                  *(1.0-smoothstep(vec2(0.24),vec2(0.42),span));\n" +
        "        float axis=1.0-smoothstep(0.012,0.045,min(peak.x,peak.y));\n" +
        "        float supported=restore*axis*(1.0-atSeam)*(1.0-smoothing);\n" +
        "        vec2 bound=0.45*valley;\n" +
        "        float local=dot(slope,clamp(-lap,-bound,bound))/max(1.0,slope.x+slope.y);\n" +
        "        float shadow=dark*smoothstep(0.016,0.081,y);\n" +
        // Undo the phase-dependent bilinear blur along both axes of a
        // coherent slope. Do not stack this with the sinc or detail boost.
        "        float diagonal=smoothstep(0.005,0.03,min(span.x,span.y))*step(max(a.x*b.x,a.y*b.y),0.0);\n" +
        "        float bias=dot(lap,f*(1.0-f))*(0.35+0.75*smoothstep(0.20,0.49,extent));\n" +
        "        delta=mix(delta,-bias,restore*diagonal);\n" +
        "        correction*=1.0-restore*diagonal;\n" +
        "        float detailY=local*(0.32+0.56*shadow)+shadow*0.004*max(slope.x,slope.y);\n" +
        "        delta=clamp(delta+supported*detailY*gain*(1.0-diagonal),-0.044,0.044);\n" +
        "\n" +
        // Restore same-side color on luma boundaries and suppress small
        // chroma errors in smooth regions without blurring color-only edges.
        "        vec3 uvError=(w+e+n+s-4.0*c.rgb)*0.25;\n" +
        "        uvError-=dot(uvError,Y);\n" +
        "        float chromaTrust=1.0-smoothstep(0.020,0.048,magnitude(uvError));\n" +
        "        vec3 clean=uvError*0.67*chromaTrust;\n" +
        "        chroma=mix(chroma,clean,restore*grain);\n" +
        "        chroma*=1.0+restore*0.72*smoothstep(0.05,0.18,extent);\n" +
        "    }\n" +
        "    vec3 color=c.rgb+amount*chroma;\n" +
        // Limit both temporal and spatial changes, including chroma and alpha.
        "    low=max(low,c.rgb-0.044);\n" +
        "    high=min(high,c.rgb+0.044);\n" +
        "    color=clamp(color,low,high);\n" +
        "    vec3 down=color-low, up=high-color;\n" +
        "    color+=clamp(delta+amount*correction,-min(down.r,min(down.g,down.b)),min(up.r,min(up.g,up.b)));\n" +
        // Reject a moving corner even when center luminance happens to match.
        // Along a currently flat tangent both old neighbors must agree as well.
        "    if (uTier==0 && uUseHistory==1 && min(peak.x,peak.y)<0.035 &&\n" +
        "        (uCompareX<=0.0 || gl_FragCoord.x-uCompareX>=4.0)) {\n" +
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
        // All SDR programs, including the fallback without learned weights,
        // support comparison and bounded detail. Native-size input with no
        // upscaling uses spatial detail only, no subpixel reconstruction.
        "#ifdef HIRO_BASE\n" +
        "    bool lightPath=true;\n" +
        "#else\n" +
        "    bool lightPath=uTier==1 || restore<=0.0 || max(uRatio.x,uRatio.y)>.800001;\n" +
        "#endif\n" +
        "    if (uBoost>0 && lightPath) {\n" +
        "        color+=lightClarity(uv,f,c.rgb,color,y,a,b);\n" +
        "    }\n" +
        "#if !defined(HIRO_HLG) && !defined(HIRO_BASE)\n" +
        "    if (uTier==0 && restore>0.0 && max(uRatio.x,uRatio.y)<=0.800001) {\n" +
        "        float extra=0.0;\n" +
        "        if (uAiSr==1) {\n" +
        "            if (uBoost>0) extra=hiroAiPlus(base,f,a,b,y,color);\n" +
        "            else extra=hiroAi(base,f,a,b,y,color);\n" +
        "        }\n" +
        "        if (uMultiSr==1 && uUseHistory==1) {\n" +
        "            float residual=pastDetail(color,f,c.rgb,a,b,hiroDx,hiroDy);\n" +
        "            extra+=(uAiSr==1 ? (uBoost>0 ? .80 : .50) : 1.0)*residual;\n" +
        "        }\n" +
        "        if (uBoost>0) {\n" +
        "            float halo=max(ripple.x,ripple.y);\n" +
        "            color+=hiroClarity(uv,f,c.rgb,color,y,a,b,restore,halo,extra,hiroDx,hiroDy);\n" +
        "            fragColor=vec4(color,c.a);\n" +
        "            return;\n" +
        "        }\n" +
        // Both estimators see the same spatial result. Bound their joint
        // contribution to a common RGB interval to avoid changing hue.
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
