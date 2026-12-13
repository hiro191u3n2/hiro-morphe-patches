package app.hiro.mxplay;

/**
 * One-pass SDR upscaling enhancement. The external texture uses GL_LINEAR with
 * GL_CLAMP_TO_EDGE. uTexel is one pixel in source UVs, independent of rotation.
 * uBounds.xy/zw are the first/last safe source sample centers after the texture
 * transform, or all zero for the full texture. uStrength is in [0,1].
 */
public final class QualityShader {
    private QualityShader() {}
    public static final String FRAGMENT =
        "#version 300 es\n" +
        "#extension GL_OES_EGL_image_external_essl3 : require\n" +
        "precision highp float;\n" +
        "uniform highp samplerExternalOES uVideo;\n" +
        "uniform vec2 uTexel;\n" +
        "uniform vec4 uBounds;\n" +
        "uniform float uStrength;\n" +
        "in highp vec2 vUv;\n" +
        "out vec4 fragColor;\n" +
        "const vec3 Y = vec3(0.2126, 0.7152, 0.0722);\n" +
        "float limitRGB(vec3 gap) { return clamp(min(gap.r, min(gap.g, gap.b)), 0.0, 0.044); }\n" +
        "void main() {\n" +
        "    vec4 center = texture(uVideo, vUv);\n" +
        "    vec2 stepUV = abs(uTexel);\n" +
        "    vec2 low = 0.5 * stepUV, high = vec2(1.0) - low;\n" +
        "    if (all(greaterThan(uBounds.zw, uBounds.xy))) {\n" +
        "        low = max(low, uBounds.xy);\n" +
        "        high = max(low, min(high, uBounds.zw));\n" +
        "    }\n" +
        "    vec2 dx = vec2(stepUV.x, 0.0), dy = vec2(0.0, stepUV.y);\n" +
        "    vec3 w = texture(uVideo, clamp(vUv - dx, low, high)).rgb;\n" +
        "    vec3 e = texture(uVideo, clamp(vUv + dx, low, high)).rgb;\n" +
        "    vec3 n = texture(uVideo, clamp(vUv - dy, low, high)).rgb;\n" +
        "    vec3 s = texture(uVideo, clamp(vUv + dy, low, high)).rgb;\n" +
        "    float luma = dot(center.rgb, Y);\n" +
        "    vec2 a = vec2(dot(w, Y), dot(n, Y));\n" +
        "    vec2 b = vec2(dot(e, Y), dot(s, Y));\n" +
        // Detail must be monotone along the contributing axis. Local maxima,
        // minima, flat regions and very low contrast noise get zero gain.
        "    vec2 rise = abs(a - b);\n" +
        "    vec2 room = 0.60 * max(vec2(0.0), min(luma - min(a,b), max(a,b) - luma));\n" +
        "    vec2 detail = clamp(0.21 * ((luma - a) + (luma - b)), -room, room);\n" +
        "    vec2 weight = rise * smoothstep(vec2(0.020), vec2(0.090), rise);\n" +
        "    float change = dot(detail, weight) / (rise.x + rise.y + 0.001);\n" +
        // Preserve chroma by applying exactly the same code-space offset to
        // all channels. No channel can exceed its local min/max.
        "    float down = limitRGB(center.rgb - min(min(w,e), min(n,s)));\n" +
        "    float up = limitRGB(max(max(w,e), max(n,s)) - center.rgb);\n" +
        "    float d = clamp(change, -down, up) * clamp(uStrength, 0.0, 1.0);\n" +
        "    fragColor = vec4(center.rgb + vec3(d), center.a);\n" +
        "}\n";
}
