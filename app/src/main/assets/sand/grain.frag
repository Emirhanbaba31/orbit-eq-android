#version 300 es
precision highp float;
precision highp int;

in vec3 C;
in float a;

uniform float sh;

out vec4 o;

void main() {
    vec2 q = gl_PointCoord * 2.0 - 1.0;
    float r = dot(q, q);
    if (r > 1.0) {
        discard;
    }
    if (sh > 0.5) {
        o = vec4(0.0, 0.0, 0.0, a * (1.0 - r));
        return;
    }
    o = vec4(C * (1.12 - 0.42 * r + 0.16 * (-q.y - q.x)), 1.0);
}
