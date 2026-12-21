#version 300 es
precision highp float;
precision highp int;

layout(location = 0) in vec4 pos;
layout(location = 1) in vec4 vel;
layout(location = 2) in vec4 home;
layout(location = 3) in vec4 fx;
layout(location = 4) in vec4 fn;
layout(location = 5) in uvec4 bi;
layout(location = 6) in vec4 bw;
layout(location = 7) in vec4 hp;
layout(location = 8) in vec4 hn;
layout(location = 9) in vec4 fa;
layout(location = 10) in vec4 fb;

out vec4 oP;
out vec4 oV;
out vec4 oN;

uniform float dt;
uniform float E;
uniform float beat;
uniform float hype;
uniform float since;
uniform float jolt;
uniform float tm;
uniform int m0;
uniform int m1;
uniform int frame;
uniform vec4 B[66];
uniform vec3 TL[108];
uniform vec3 DK[6];
uniform vec2 spin;
uniform vec4 eq[9];
uniform vec4 lv[3];
uniform vec3 fing;
uniform mat3 HR;
uniform vec3 face;
uniform vec3 M[4];
uniform vec2 sg;

vec3 fig(vec2 p) {
    vec2 X = (p * 0.5 + 0.5) * 3.14159265;
    float u = 0.0;
    vec2 d = vec2(0.0);
    for (int i = 0; i < 4; i++) {
        vec3 q = M[i];
        float s = i < 2 ? sg.x : sg.y;
        vec2 a = cos(q.xy * X);
        vec2 b = cos(q.yx * X);
        vec2 sa = sin(q.xy * X);
        vec2 sb = sin(q.yx * X);
        u += q.z * (a.x * a.y + s * b.x * b.y);
        d.x -= q.z * (q.x * sa.x * a.y + s * q.y * sb.x * b.y);
        d.y -= q.z * (q.y * a.x * sa.y + s * q.x * b.x * sb.y);
    }
    return vec3(u, d * 1.5707963);
}

uint h1(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

vec3 safeNorm(vec3 v) {
    return v / (length(v) + 1e-5);
}

float eqv(float x) {
    float a = clamp(x, 0.0, 0.9999) * 35.0;
    int i = int(a);
    int j = min(i + 1, 35);
    return mix(eq[i / 4][i % 4], eq[j / 4][j % 4], fract(a));
}

float lvv(float x) {
    float a = clamp(x, 0.0, 0.9999) * 11.0;
    int i = int(a);
    int j = min(i + 1, 11);
    return mix(lv[i / 4][i % 4], lv[j / 4][j % 4], fract(a));
}

vec3 tl(int k, int i) {
    return TL[clamp(k, 0, 8) * 12 + clamp(i, 0, 11)];
}

void main() {
    uint h = h1(uint(gl_VertexID) * 7u + uint(frame) * 2654435761u);
    float r1 = float(h & 0xffffu) / 65535.0;
    float r2 = float(h >> 16) / 65535.0;
    h = h1(h);
    float r3 = float(h & 0xffffu) / 65535.0;
    float r4 = float(h >> 16) / 65535.0;

    float sd = home.w;
    float o = home.z;
    vec3 p = pos.xyz;
    vec3 v = vel.xyz;
    vec3 n = vec3(0.0, 1.0, 0.0);
    float tone = 1.0;
    float em = 0.0;
    float sz = 0.80;
    float late = sd * 0.42;
    int m = since > late ? m1 : m0;
    float ease = clamp((since - late) * 1.5, 0.0, 1.0);
    int kind = int(fx.w + 0.5);
    bool plate = m == 0 || (m == 2 && kind == 3);
    vec3 T = p;
    float K = 60.0;
    bool spring = true;

    if (m == 0 && hype > 0.02 && fa.w >= 0.0 && sd < hype * 1.1) {
        vec3 q = (fa.xyz - vec3(-0.015, 0.71, 0.0)) * 2.45;
        float c = cos(face.x);
        float s = sin(face.x);
        q = vec3(q.x * c + q.z * s, q.y, -q.x * s + q.z * c);
        float c2 = cos(-0.55);
        float s2 = sin(-0.55);
        q.yz = vec2(q.y * c2 - q.z * s2, q.y * s2 + q.z * c2);
        T = q * (1.0 + 0.05 * beat) + vec3(-0.10, 0.60 + face.y, -0.24);
        n = vec3(fb.x * c + fb.z * s, fb.y, -fb.x * s + fb.z * c);
        n.yz = vec2(n.y * c2 - n.z * s2, n.y * s2 + n.z * c2);
        K = 170.0;
        plate = false;
        tone = mix(0.16, 1.7, smoothstep(0.12, 0.72, fa.w));
        em = fb.w;
        sz = 0.74;
    }

    if (plate) {
        spring = false;
        vec2 c = clamp(p.xz, -0.985, 0.985);
        vec3 u = fig(c);
        float g2 = dot(u.yz, u.yz);
        float e = u.x - o * 0.17;
        float gl = sqrt(g2) + 1e-4;
        vec2 dir = u.yz / gl;
        float amp = min(1.0, abs(u.x));
        float fgl = max(0.0, 1.5 - gl);
        float ridge = exp(-e * e * 70.0) * exp(-(fgl * fgl) * 1.2);
        float H = (m == 2 ? 0.018 : 0.034) * (1.0 - abs(o)) * ridge;
        float Q = max(E, jolt);
        bool air = p.y > H + 0.012;
        vec2 want = -dir * clamp(e / gl * 7.0, -1.1, 1.1) * (0.05 + Q) * (0.55 + 0.9 * sd);
        vec2 far = home.xy - p.xz;
        float fl = length(far);
        want += far * smoothstep(0.20, 0.5, fl) * 1.8;
        if (!air) {
            v.xz = mix(v.xz, want, min(1.0, dt * 13.0));
            float a6 = 6.2831 * r1;
            v.xz += vec2(cos(a6), sin(a6)) * amp * Q * 2.1 * r2 * dt * 8.0;
            v.y = 0.0;
            p.y += (H - p.y) * min(1.0, dt * 16.0);
            if (r3 < (amp * 0.55 + 0.035) * (E * beat + jolt * 0.8) * dt * 13.0) {
                v.y = (0.35 + 1.05 * r4) * (0.45 + 0.55 * amp) * (0.7 + 0.6 * hype + 0.5 * jolt);
            }
            if (hype > 0.02 && r3 < hype * dt * 1.6) {
                v.y = 1.0 + 1.5 * r4;
            }
        } else {
            v.y -= 5.2 * dt;
            v.xz += (want * 0.35 + far * 0.6 * ease - v.xz * 0.9) * dt;
            v.y *= 1.0 - 0.35 * dt;
        }
        p += v * dt;
        if (p.y < H) {
            p.y = H;
            v.y *= -0.18;
        }
        p.xz = clamp(p.xz, -0.985, 0.985);
        float sl = smoothstep(0.0, 0.28, abs(o)) * ridge;
        n = safeNorm(vec3(sign(o) * dir.x * 1.5 * sl, 1.0, sign(o) * dir.y * 1.5 * sl));
        if (air) {
            float a = 6.2831 * sd + tm * 5.0;
            n = safeNorm(vec3(cos(a), 1.0, sin(a)));
        }
    } else if (m == 1) {
        float x = home.x;
        float ux = x * 0.5 + 0.5;
        float d = pow(max(sd, 1e-5), 1.55);
        float s = eqv(ux);
        float sl = (eqv(ux + 0.02) - eqv(ux - 0.02)) / 0.08;
        float near = exp(-d * 9.0);
        T = vec3(x, mix(s + lvv(ux) * 0.085 * near * (0.3 + 0.7 * sd), -1.03, d), home.y * 0.05);
        if (d < 0.05) {
            T.y += 0.012 * home.y;
        }
        K = mix(210.0, 95.0, d);
        float lay = pow(max(d, 1e-5), 0.72) * 8.0 + 0.30 * sin(x * 2.6 + 1.0) + 0.12 * sin(x * 7.0);
        float b = fract(lay);
        float q8 = fract(sin(floor(lay) * 12.9) * 43.7);
        tone = mix(0.16, 0.92, q8) * mix(0.72, 1.0, b) * mix(1.0, 0.55, d);
        if (lay < 1.0) {
            tone = 1.05;
        }
        float pd = d * 3.2 - fract(tm * 1.73) * 3.4;
        float pul = lvv(ux) * exp(-(pd * pd) * 5.0);
        tone += pul * 0.55 + near * 0.5 * lvv(ux);
        sz = 0.95;
        n = safeNorm(vec3(-sl * near, 0.25 + near, 1.0));
        vec2 q = p.xy - fing.xy;
        if (fing.z > 0.0 && dot(q, q) < 0.012) {
            vec2 qd = q + vec2(0.001, 0.002);
            v.xy += (qd / (length(qd) + 1e-5)) * (0.5 + r1) * 7.0 * dt;
            v.z += (r2 - 0.5) * 9.0 * dt;
        }
    } else if (m == 2) {
        float SC = 0.74;
        vec3 q;
        if (kind == 0) {
            vec3 a = vec3(0.0);
            vec3 b = vec3(0.0);
            vec4 r = vec4(fx.xyz, 1.0);
            for (int i = 0; i < 4; i++) {
                int k = min(int(bi[i]), 21) * 3;
                a += bw[i] * vec3(dot(B[k], r), dot(B[k + 1], r), dot(B[k + 2], r));
                b += bw[i] * vec3(dot(B[k].xyz, fn.xyz), dot(B[k + 1].xyz, fn.xyz), dot(B[k + 2].xyz, fn.xyz));
            }
            q = a;
            n = safeNorm(b);
            tone = mix(0.018, 1.4, smoothstep(0.20, 0.72, fn.w));
            em = hn.w * 1.3;
            K = 900.0;
            sz = fx.y > 0.5 ? 0.62 : 0.98;
        } else if (kind == 1) {
            int k = int(fx.x + 0.5);
            float a = fx.y * 11.0;
            int i = min(int(a), 10);
            float f = a - float(i);
            vec3 A = tl(k, i - 1);
            vec3 Bq = tl(k, i);
            vec3 C = tl(k, i + 1);
            vec3 D = tl(k, i + 2);
            q = Bq + 0.5 * f * (C - A + f * (2.0 * A - 5.0 * Bq + 4.0 * C - D + f * (3.0 * (Bq - C) + D - A)));
            vec3 tg = safeNorm(C - Bq + 1e-4);
            vec3 sd3 = safeNorm(cross(tg, vec3(0.0, 0.0, 1.0)) + 1e-4);
            float L = lvv((float(k) + 0.5) / 9.0);
            float sw = max(1e-5, sin(3.14159 * pow(max(fx.y, 1e-5), 0.72)));
            float wd = 0.105 * pow(sw, 0.8) * (1.0 + 0.35 * L) + 0.004;
            float th = fx.z * 6.2831;
            vec3 on = sd3 * cos(th) + vec3(0.0, 0.0, 1.0) * sin(th);
            q += on * wd * vec3(1.0, 1.0, 0.7);
            float run = fract(fx.y * 2.2 - tm * 0.55 + float(k) * 0.31);
            n = on;
            sz = 0.84;
            float rd = (run - 0.5) * 5.0;
            tone = 0.16 + 0.75 * fx.y * fx.y + 1.0 * L * exp(-(rd * rd));
            K = 620.0;
            if (fx.y > 0.93 && hype > 0.05) {
                q.y += 0.16 * hype * r1;
                em = 0.5 * hype;
            }
        } else {
            int k = clamp(int(fx.x + 0.5), 0, 1);
            float a = fx.z * 6.2831 + (k == 0 ? spin.x : spin.y);
            q = DK[k * 3] + (DK[k * 3 + 1] * cos(a) + DK[k * 3 + 2] * sin(a)) * fx.y;
            n = safeNorm(cross(DK[k * 3 + 1], DK[k * 3 + 2]));
            if (n.y < 0.0) {
                n = -n;
            }
            float rg = fract(fx.y * 7.0);
            tone = fx.y < 0.32 ? 1.25 : mix(0.24, 0.95, smoothstep(0.55, 0.9, rg) * (0.35 + lvv(fx.y) * 1.3));
            if (fx.z < 0.03 || (fx.z > 0.5 && fx.z < 0.53)) {
                tone += 0.5;
            }
            K = 900.0;
            sz = 0.62;
        }
        T = (q + vec3(0.0, 0.953, 0.0)) * SC;
    } else if (m == 3) {
        T = HR * hp.xyz;
        n = HR * hn.xyz;
        tone = hp.w;
        K = 150.0;
        sz = 0.82;
    }

    if (spring) {
        float k = mix(26.0, K, ease * ease);
        float c = 2.0 * sqrt(max(k, 0.0)) * mix(0.62, 0.95, ease);
        // The stiffest springs fly apart at 30 pictures a second unless a long step is taken in two.
        int steps = dt > 0.0175 ? 2 : 1;
        float part = dt / float(steps);
        for (int i = 0; i < steps; i++) {
            v += ((T - p) * k - v * c) * part;
            p += v * part;
        }
        if (ease < 1.0) {
            n = safeNorm(n + vec3(0.0, 0.6, 0.4) * (1.0 - ease));
        }
    }

    if (jolt > 0.0 && m != 0 && !plate) {
        v += (vec3(r1, r2, r3) - 0.5) * jolt * 22.0 * dt;
    }

    if (any(isnan(p)) || any(isinf(p)) || any(isnan(v)) || any(isinf(v)) || any(isnan(n)) || any(isinf(n)) || dot(p, p) > 400.0) {
        p = vec3(home.x, 1.2, home.y);
        v = vec3(0.0);
        n = vec3(0.0, 1.0, 0.0);
    }

    oP = vec4(p, sz);
    oV = vec4(v, em);
    oN = vec4(n, tone);
    gl_Position = vec4(0.0);
    gl_PointSize = 1.0;
}
