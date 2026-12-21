#version 300 es
precision highp float;
precision highp int;

layout(location = 0) in vec4 pos;
layout(location = 1) in vec4 vel;
layout(location = 2) in vec4 nt;
layout(location = 3) in vec4 home;

uniform mat4 VP;
uniform vec3 eye;
uniform vec3 pal[9];
uniform vec3 wild[9];
uniform float heat;
uniform float reach;
uniform vec3 L;
uniform float px;
uniform float sh;
uniform float on;
uniform float exp_;

out vec3 C;
out float a;

vec3 safeNorm(vec3 v) {
    return v / (length(v) + 1e-5);
}

void main() {
    vec3 p = pos.xyz;
    float s = home.w;
    float j = fract(s * 91.7);
    float j2 = fract(s * 417.3);

    if (sh > 0.5) {
        float y = max(p.y, 0.0);
        float ly = max(L.y, 1e-4);
        p = vec3(p.x - L.x / ly * y, 0.0015, p.z - L.z / ly * y);
        a = 0.62 / (1.0 + y * 5.0);
        if (abs(p.x) > 1.0 || abs(p.z) > 1.0) {
            a = 0.0;
        }
    }

    gl_Position = VP * vec4(p, 1.0);
    float w = gl_Position.w;
    float rawSize = (w > 1e-4)
        ? (px / w * (0.72 + 0.62 * j) * pos.w * (sh > 0.5 ? 1.35 + pos.y * 3.0 : 1.0))
        : 1.0;
    gl_PointSize = clamp(rawSize, 1.0, 64.0);

    vec3 n = safeNorm(nt.xyz);
    vec3 v = safeNorm(eye - p);
    float u = clamp(p.x * 0.5 + 0.5, 0.0, 0.999) * 8.0;
    int i = int(u);
    float f = u - float(i);
    vec3 b = mix(pal[i], pal[i + 1], f);
    b *= b;
    vec3 wildColour = mix(wild[i], wild[i + 1], f);
    wildColour *= wildColour;
    float k = reach < 1.0
        ? heat * (1.0 - smoothstep(reach - 0.06, reach + 0.02, length(p.xz) * 0.62))
        : heat;
    b = mix(b, wildColour, k);

    b = mix(b, vec3(dot(b, vec3(0.34))), j2 * 0.22);
    b *= 0.74 + 0.5 * j;
    if (j2 > 0.93) {
        b *= 0.34;
    }
    if (j2 < 0.05) {
        b = mix(b, vec3(1.05, 1.0, 0.92), 0.75);
    }

    float d = max(dot(n, L), 0.0);
    float fill = max(dot(n, safeNorm(vec3(0.8, 0.35, 0.3))), 0.0);
    float nv = dot(n, v);
    float rim = nv > 0.0 ? pow(max(1.0 - nv, 1e-5), 3.0) : 0.0;
    vec3 c = b * nt.w * (0.10 + 1.45 * d + 0.22 * fill) + b * rim * (0.30 + 0.5 * step(nt.w, 0.12));

    float gx = fract(j * 37.0 + dot(n, vec3(3.1, 1.7, 2.3)) + dot(v, vec3(5.0, 3.0, 4.0)));
    c += vec3(1.0, 0.95, 0.86) * smoothstep(0.985, 1.0, gx) * (0.4 + d) * 1.1 * min(1.0, nt.w) * step(0.0, nv);
    c += (b * 1.5 + 0.25) * vel.w * 1.6;
    c += b * min(0.5, length(vel.xyz) * 0.10);

    c *= mix(0.38, 1.0, on) * exp_;
    c = c / (1.0 + 0.30 * c);
    C = sqrt(max(c, 0.0));
    if (sh < 0.5) {
        a = 1.0;
    }
}
