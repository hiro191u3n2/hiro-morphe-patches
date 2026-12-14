package app.hiro.mxplay;

/**
 * Pairwise SDR and HLG motion interpolation on two full-size, linear-filtered
 * clamp-to-edge textures. Render FLOW once in the active lower-left
 * viewport of an RGBA8 target. Disable GL_DITHER while storing flow.
 * R and G use code 128 for zero, plus eight codes per pixel of forward
 * displacement weighted by confidence. B is confidence and A is residual.
 * That encoding lets linear filtering ignore zero-confidence neighbors.
 * MIX takes a unit phase and active grid extent and renders at full size.
 */
public final class QualityMotionShader {
    private QualityMotionShader() {}
    public static final String VERTEX =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "out highp vec2 vUv;\n" +
        "void main() {\n" +
        "    vec2 q=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));\n" +
        "    gl_Position=vec4(q*2.0-1.0,0.0,1.0);\n" +
        "    vUv=q;\n" +
        "}\n";

    public static final String FLOW =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "precision highp int;\n" +
        "in highp vec2 vUv;\n" +
        "uniform highp sampler2D uPrev;\n" +
        "uniform highp sampler2D uNext;\n" +
        "uniform int uBoundary;\n" +
        "uniform int uEffort;\n" +
        "out highp vec4 fragColor;\n" +
        "#ifdef HIRO_HLG\n" +
        "const vec3 RGB=vec3(0.2627,0.6780,0.0593);\n" +
        "#else\n" +
        "const vec3 RGB=vec3(0.28,0.53,0.19);\n" +
        "#endif\n" +
        "vec2 stepUV;\n" +
        "vec2 xBounds;\n" +
        "\n" +
        "// Compare both images about the middle of the time interval. The error\n" +
        "// uses all channels so an isoluminant scene change is not a good match.\n" +
        "void endpoints(vec2 p,vec2 h,out vec3 a,out vec3 b) {\n" +
        "    vec2 left=p-h,right=p+h;\n" +
        "    if (uBoundary>0) {\n" +
        "        left.x=clamp(left.x,xBounds.x,xBounds.y);\n" +
        "        right.x=clamp(right.x,xBounds.x,xBounds.y);\n" +
        "    }\n" +
        "    a=textureLod(uPrev,left,0.0).rgb;\n" +
        "    b=textureLod(uNext,right,0.0).rgb;\n" +
        "}\n" +
        "float errorAt(vec2 p,vec2 h) {\n" +
        "    vec3 a,b; endpoints(p,h,a,b);\n" +
        "    return dot(abs(a-b),RGB);\n" +
        "}\n" +
        "\n" +
        "#ifndef HIRO_HLG\n" +
        "// A damped least squares step estimates fractional motion from\n" +
        "// symmetric 2x2 patches at the vertices of a centered triangle.\n" +
        "// Three patches use 12 endpoint pairs. Accumulate each channel\n" +
        "// independently so opposite gradients cannot cancel. Limit\n" +
        "// each correction to the neighborhood of the integer winner.\n" +
        "void observe(vec2 p,vec2 h,inout vec3 cov,inout vec2 rhs) {\n" +
        "    vec2 x=vec2(stepUV.x*.5,0.), y=vec2(0.,stepUV.y*.5);\n" +
        "    vec3 a,b,c,d,e,f,k,l;\n" +
        "    endpoints(p-x-y,h,a,b);endpoints(p+x-y,h,c,d);\n" +
        "    endpoints(p-x+y,h,e,f);endpoints(p+x+y,h,k,l);\n" +
        "    vec3 ac=a+b,bc=c+d,cc=e+f,dc=k+l;\n" +
        "    vec3 gh=(bc-ac+dc-cc)*.25, gv=(cc-ac+dc-bc)*.25;\n" +
        "    vec3 diff=(a-b+c-d+e-f+k-l)*.25;\n" +
        "    cov+=vec3(dot(gh*gh,RGB),dot(gv*gv,RGB),dot(gh*gv,RGB));\n" +
        "    rhs+=vec2(dot(gh*diff,RGB),dot(gv*diff,RGB));\n" +
        "}\n" +
        "vec2 refine(vec2 v) {\n" +
        "    vec2 h=.5*v*stepUV;\n" +
        "    vec2 a=vec2(0.,-1.5)*stepUV,b=vec2(2.6,0.)*stepUV;\n" +
        "    vec3 cov=vec3(.00025,.00025,0.);\n" +
        "    vec2 rhs=vec2(0.);\n" +
        "    observe(vUv+a+b,h,cov,rhs);\n" +
        "    observe(vUv+a-b,h,cov,rhs);\n" +
        "    observe(vUv-2.*a,h,cov,rhs);\n" +
        "    vec2 stepV=(cov.yx*rhs-cov.z*rhs.yx)/(cov.x*cov.y-cov.z*cov.z);\n" +
        "    return clamp(v+clamp(stepV,vec2(-.84),vec2(.84)),vec2(-15.),vec2(15.));\n" +
        "}\n" +
        "#endif\n" +
        "// Motion always uses endpoint pixels, independent of grid spacing.\n" +
        "// Under sustained pressure use five probes with an intermediate span.\n" +
        "float residual(vec2 v,float bound) {\n" +
        "    vec2 h=v*stepUV*0.5;\n" +
        "    vec2 d0=stepUV*vec2(1.0,3.0), d1=stepUV*vec2(3.0,-1.0);\n" +
        "    if(uEffort==2) {\n" +
        "        return 0.2*(errorAt(vUv,h)+errorAt(vUv+2.0*d0,h)+errorAt(vUv-2.0*d0,h)+\n" +
        "                    errorAt(vUv+2.0*d1,h)+errorAt(vUv-2.0*d1,h));\n" +
        "    }\n" +
        "    vec2 d2=stepUV*vec2(9.0,2.0), d3=stepUV*vec2(2.0,-9.0);\n" +
        "    float cost=errorAt(vUv,h)+errorAt(vUv+d2,h)+errorAt(vUv-d2,h)+\n" +
        "               errorAt(vUv+d3,h)+errorAt(vUv-d3,h);\n" +
        "    // Four more samples cannot recover a candidate over budget.\n" +
        "    if(cost>=bound*9.0) return 1.0;\n" +
        "    return (cost+errorAt(vUv+d0,h)+errorAt(vUv-d0,h)+\n" +
        "                 errorAt(vUv+d1,h)+errorAt(vUv-d1,h))*(1.0/9.0);\n" +
        "}\n" +
        "void main() {\n" +
        "    stepUV=1.0/vec2(textureSize(uPrev,0));\n" +
        "    // Constrain all bilinear search footprints to their own comparison half.\n" +
        "    float cut=float(uBoundary)*stepUV.x;\n" +
        "    xBounds=(vUv.x+.005*stepUV.x<cut)?vec2(0.0,cut-.5*stepUV.x):vec2(cut+.5*stepUV.x,1.0);\n" +
        "    float start=residual(vec2(0.0),1.0);\n" +
        "    if(start<0.006) {\n" +
        "        fragColor=vec4(128.0/255.0,128.0/255.0,0.0,0.0);\n" +
        "        return;\n" +
        "    }\n" +
        "    vec2 best=vec2(0.0);\n" +
        "    float score=start, err=start;\n" +
        "    // Full SDR adds two oblique rings to the 40 coarse candidates.\n" +
        "    // Keep the existing positions for the two axial rings and the large\n" +
        "    // diagonals. Stagger oblique probes by half a flow quantization step\n" +
        "    // on the longer axis to avoid integer-phase bias on repeated lines.\n" +
        "    // Near short vectors, reuse the two-pixel ring for oblique offsets.\n" +
        "    // Always keep the last one-pixel neighborhood.\n" +
        "    // The largest component is 12+2+1=15, within the RGBA8 range.\n" +
        "    bool full=false;\n" +
        "#ifndef HIRO_HLG\n" +
        "    full=uEffort==0;\n" +
        "#endif\n" +
        "    float farAxis=full ? 8.0625 : 8.0;\n" +
        "    for(int passNo=1;passNo<=11;passNo++) {\n" +
        "        bool oblique=passNo==3 || passNo==4;\n" +
        "        if(oblique && (!full || err<=.009)) continue;\n" +
        "        int k=passNo<=2 ? passNo : passNo-2;\n" +
        "        if(uEffort>0 && (k==6 || k==7)) continue;\n" +
        "        if(uEffort==2 && k==3) continue;\n" +
        "        // A strong fit skips distant candidates and the wide refinement.\n" +
        "        // Keep the final single-pixel neighborhood to correct its position.\n" +
        "        if(full && k>=3 && k<=8 && err<min(.028,.20*start)) continue;\n" +
        "        vec2 origin=k<=7?vec2(0.0):best;\n" +
        "        vec2 radius=oblique?(passNo==3?vec2(4.,2.):vec2(2.,4.)):k<=4?vec2(float(2*k)):k==5?vec2(12.0):\n" +
        "                    k==6?vec2(farAxis,4.0):k==7?vec2(4.0,farAxis):vec2(float(10-k));\n" +
        "    // Near a short displacement many two-pixel steps would visit points\n" +
        "    // from the coarse rings again. Try the unsampled directions between\n" +
        "    // (4,2) and (8,4), in both orientations, with the same eight probes.\n" +
        "        bool extend=full && k==8 && max(abs(origin.x),abs(origin.y))<=4.0;\n" +
        "        for(int i=0;i<9;i++) {\n" +
        "            if((oblique && i%2==1) || i==4 || (k<=5 && k%2==1 && i%2==0 && !(full && k==1)) ||\n" +
        "               ((k==6 || k==7) && i%2==1) ||\n" +
        "               (uEffort==2 && k==8 && i%2==0)) continue;\n" +
        "            vec2 v=origin+radius*vec2(float(i%3-1),float(i/3-1));\n" +
        "            if(extend) {\n" +
        "                vec2 signs=vec2((i<2 || i==5 || i==6)?-1.:1.,i<4?-1.:1.);\n" +
        "                vec2 extraR=vec2(6.,2.);\n" +
        "                v=signs*(i%2==0?extraR:extraR.yx);\n" +
        "            }\n" +
        "            float mismatch=residual(v,score);\n" +
        "            float cost=mismatch+0.000008*dot(v,v);\n" +
        "            if(cost<score) {score=cost; best=v; err=mismatch;}\n" +
        "        }\n" +
        "        if(err<0.0002) break;\n" +
        "#ifndef HIRO_HLG\n" +
        "        // Moderate effort allows one fit after the four-pixel ring in exchange\n" +
        "        // for an early exit on good matches. At minimum effort, do neither.\n" +
        "        bool quick=uEffort==1 && passNo==2 && err<.085;\n" +
        "        bool fit=full && (passNo==1 || passNo==4) && err<.13;\n" +
        "        if((quick || fit) && err>.003) {\n" +
        "            vec2 candidate=refine(best);\n" +
        "            float test=residual(candidate,err);\n" +
        "            if(test<.91*err) {\n" +
        "                best=candidate;\n" +
        "                err=test;\n" +
        "                score=test+.000008*dot(best,best);\n" +
        "                if(quick && err<.018) break;\n" +
        "            }\n" +
        "        }\n" +
        "#endif\n" +
        "    }\n" +
        "#ifndef HIRO_HLG\n" +
        "    // Extend final refinement to pans up to 13 pixels, inside the grid limit.\n" +
        "    // Verify the new vector against the original nine sites.\n" +
        "    if(uEffort==0 && err>.003 && err<.082 && dot(best,best)<=169.0) {\n" +
        "        vec2 candidate=refine(best);\n" +
        "        float test=residual(candidate,err);\n" +
        "        if(test<.91*err) { best=candidate;err=test; }\n" +
        "    }\n" +
        "#endif\n" +
        "    // Check additional sites outside the fitting set before accepting.\n" +
        "    vec2 h=0.5*best*stepUV;\n" +
        "    vec2 d=stepUV*vec2(7.0,-4.0), e=stepUV*vec2(4.0,7.0);\n" +
        "    float witness=0.25*(errorAt(vUv+d,h)+errorAt(vUv-d,h)+\n" +
        "                        errorAt(vUv+e,h)+errorAt(vUv-e,h));\n" +
        "    float loss=mix(err,witness,0.37);\n" +
        "    // Reject weak periodic aliases before the grid filter can mix\n" +
        "    // their directions into nearby high-confidence vectors.\n" +
        "    float confidence=(1.0-smoothstep(full ? .015 : .018,full ? .048 : .091,loss))*\n" +
        "                     smoothstep(0.18,0.66,1.0-loss/start);\n" +
        "    if(dot(best,best)<0.0625) confidence=0.0;\n" +
        "    fragColor=vec4((vec2(128.0)+best*(8.0*confidence))/255.0,confidence,loss);\n" +
        "}\n";

    // Keep differences in the input signal domain. Apply BT.2020 channel
    // weights to absolute errors for HLG. Opposite signs cannot cancel.
    static String flow(boolean hlg) {
        return hlg ? FLOW.replace("#version 300 es\n", "#version 300 es\n#define HIRO_HLG\n") : FLOW;
    }

    public static final String MIX =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "precision highp int;\n" +
        "in highp vec2 vUv;\n" +
        "uniform highp sampler2D uPrev;\n" +
        "uniform highp sampler2D uNext;\n" +
        "uniform int uBoundary;\n" +
        "uniform highp sampler2D uFlow;\n" +
        "uniform highp vec2 uExtent;\n" +
        "uniform highp float uPhase;\n" +
        "out highp vec4 fragColor;\n" +
        "void main() {\n" +
        "    ivec2 index=ivec2(gl_FragCoord.xy);\n" +
        "    if(uPhase<=0.0) {fragColor=texelFetch(uPrev,index,0);return;}\n" +
        "    if(uPhase>=1.0) {fragColor=texelFetch(uNext,index,0);return;}\n" +
        "    // Keep the filter footprint inside the current viewport. Outside it\n" +
        "    // the reused backing texture can contain a previous pair's motion.\n" +
        "    vec2 size=vec2(textureSize(uFlow,0));\n" +
        "    vec2 extent=uExtent.x>0.0 ? uExtent : size;\n" +
        "    vec2 gridUV=min(vUv*extent,extent-0.5)/size;\n" +
        "    if (uBoundary>0) {\n" +
        "        // Do not interpolate vectors belonging to the opposite half.\n" +
        "        float column=ceil(float(uBoundary)*extent.x/float(textureSize(uPrev,0).x)-.5);\n" +
        "        if (index.x<uBoundary) gridUV.x=min(gridUV.x,(column-.5)/size.x);\n" +
        "        else gridUV.x=max(gridUV.x,(column+.5)/size.x);\n" +
        "    }\n" +
        "    vec4 grid=texture(uFlow,gridUV);\n" +
        "    if(grid.b>0.07) {\n" +
        "        vec2 motion=(grid.rg*255.0-128.0)/(8.0*grid.b);\n" +
        "        vec2 shiftUV=motion/vec2(textureSize(uPrev,0));\n" +
        "        vec2 pa=vUv-uPhase*shiftUV, pb=vUv+(1.0-uPhase)*shiftUV;\n" +
        "        // Across the seam, choose the closer unwarped real endpoint.\n" +
        "        if (uBoundary>0) {\n" +
        "            float w=float(textureSize(uPrev,0).x);\n" +
        "            bool crosses=index.x<uBoundary?max(pa.x,pb.x)*w>float(uBoundary)-.5:\n" +
        "                                           min(pa.x,pb.x)*w<float(uBoundary)+.5;\n" +
        "            if (crosses) {\n" +
        "                fragColor=uPhase<.5?texelFetch(uPrev,index,0):texelFetch(uNext,index,0);\n" +
        "                return;\n" +
        "            }\n" +
        "        }\n" +
        "        vec4 a=textureLod(uPrev,pa,0.0);\n" +
        "        vec4 b=textureLod(uNext,pb,0.0);\n" +
        "        vec3 delta=a.rgb-b.rgb;\n" +
        "        float chroma=max(delta.r,max(delta.g,delta.b))-min(delta.r,min(delta.g,delta.b));\n" +
        "        vec3 gap=abs(delta);\n" +
        "        float disagreement=max(gap.r,max(gap.g,gap.b));\n" +
        "        // A weaker block match needs closer agreement at the warped pixel.\n" +
        "        // Small luma variations on a matched strand can otherwise jump\n" +
        "        // to a real endpoint. Keep the strict limit on chroma mismatches.\n" +
        "        float extra=.045*grid.b*grid.b*(1.0-smoothstep(.008,.035,chroma));\n" +
        "        if(disagreement<0.008+0.072*grid.b+extra &&\n" +
        "           all(greaterThanEqual(min(pa,pb),vec2(0.0))) &&\n" +
        "           all(lessThanEqual(max(pa,pb),vec2(1.0)))) {\n" +
        "            // A moving texture can pull color into stationary subtitles or\n" +
        "            // overlays. For conflicting chroma, honor exact static pixels.\n" +
        "            if(chroma>.007) {\n" +
        "                vec4 still=texelFetch(uPrev,index,0);\n" +
        "                if(all(equal(still,texelFetch(uNext,index,0)))) {\n" +
        "                    fragColor=still;\n" +
        "                    return;\n" +
        "                }\n" +
        "            }\n" +
        "            fragColor=mix(a,b,uPhase);\n" +
        "            return;\n" +
        "        }\n" +
        "    }\n" +
        "    // A cut, disocclusion or a poor vector takes the closer real frame.\n" +
        "    fragColor=(uPhase<0.5)?texelFetch(uPrev,index,0):texelFetch(uNext,index,0);\n" +
        "}\n";
}
