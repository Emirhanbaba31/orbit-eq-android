#version 300 es
precision highp float;
precision highp int;

in vec3 P;
in vec3 U;

uniform vec3 eye;
uniform vec3 L;
uniform float y;
uniform float E;
uniform float ph;
uniform float al;

out vec4 o;

// Integer hash avoids sine precision loss on large coordinates.
float h(int k) {
    uint x = uint(k + 100000);
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return float(x & 0xffffu) / 65535.0;
}

float ns(float x) {
    float fl = floor(x);
    int i = int(fl);
    return mix(h(i), h(i + 1), x - fl);
}

vec3 safeNorm(vec3 v) {
    return v / (length(v) + 1e-5);
}

vec2 safeNorm2(vec2 v) {
    return v / (length(v) + 1e-5);
}

void main() {
    vec2 q = abs(P.xz) - vec2(1.02 - 0.07);
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.05;
    float fw = fwidth(d);
    if (d > 0.0) {
        discard;
    }
    if (y < -0.001 && d < -0.12) {
        discard;
    }

    vec3 v = safeNorm(eye - P);
    float br = ns(P.z * 420.0) * 0.5 + ns(P.z * 150.0 + 3.0) * 0.3 + ns(P.z * 1100.0) * 0.2;
    vec3 n = safeNorm(vec3(-U.y * 0.05 * E * sin(ph), 1.0, -U.z * 0.05 * E * sin(ph) + (br - 0.5) * 0.10));
    vec3 H = safeNorm(L + v);
    float ax = dot(H, vec3(1.0, 0.0, 0.0));
    float sp = pow(max(1e-5, 1.0 - ax * ax), 22.0) * pow(max(dot(n, H), 1e-5), 7.0);
    vec2 pd = P.xz - vec2(-0.35, -0.35);
    float pool = exp(-dot(pd, pd) * 0.75);
    vec3 c = vec3(0.030, 0.029, 0.027) * (0.7 + 0.6 * br) * (0.35 + 1.3 * pool)
        + vec3(0.30, 0.285, 0.26) * sp * (0.55 + 0.6 * br) * pool;
    float ed = smoothstep(-0.022 - fw, -0.022 + fw, d);
    c += ed * vec3(0.20, 0.19, 0.175) * (0.35 + 0.9 * max(0.0, dot(safeNorm2(P.xz), safeNorm2(L.xz))));

    float r = length(P.xz);
    if (y > -0.001) {
        float s = smoothstep(0.050, 0.046, r);
        float ang = r > 1e-5 ? atan(P.z, P.x) : 0.0;
        vec3 m = vec3(0.20) * (0.35 + 0.65 * abs(sin(ang + 0.6)));
        c = mix(c, m, s);
        c *= 1.0 - 0.7 * smoothstep(0.062, 0.05, r) * (1.0 - s);
        c = mix(c, vec3(0.01), smoothstep(0.02, 0.017, r));
    } else {
        c = vec3(0.055, 0.053, 0.05) * (0.25 + 0.75 * max(0.0, P.x * L.x + P.z * L.z + 0.5));
    }

    o = vec4(sqrt(max(c, 0.0)) * al, al);
}
