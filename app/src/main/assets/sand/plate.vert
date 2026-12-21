#version 300 es
precision highp float;
precision highp int;

layout(location = 0) in vec2 a;

uniform mat4 VP;
uniform float y;
uniform float E;
uniform float ph;
uniform vec3 M[4];
uniform vec2 sg;

out vec3 P;
out vec3 U;

vec3 fig(vec2 p) {
    vec2 X = (p * 0.5 + 0.5) * 3.14159265;
    float u = 0.0;
    vec2 d = vec2(0.0);
    for (int i = 0; i < 4; i++) {
        vec3 q = M[i];
        float s = i < 2 ? sg.x : sg.y;
        vec2 ac = cos(q.xy * X);
        vec2 bc = cos(q.yx * X);
        vec2 sa = sin(q.xy * X);
        vec2 sb = sin(q.yx * X);
        u += q.z * (ac.x * ac.y + s * bc.x * bc.y);
        d.x -= q.z * (q.x * sa.x * ac.y + s * q.y * sb.x * bc.y);
        d.y -= q.z * (q.y * ac.x * sa.y + s * q.x * bc.x * sb.y);
    }
    return vec3(u, d * 1.5707963);
}

void main() {
    U = fig(a);
    float w = U.x * 0.010 * E * sin(ph);
    P = vec3(a.x, y + w, a.y);
    gl_Position = VP * vec4(P, 1.0);
}
