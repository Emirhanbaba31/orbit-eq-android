#version 300 es
precision highp float;
in vec2 q;
uniform vec3 col;
uniform float asp,al,rd;
out vec4 o;
void main(){vec2 p=abs(q)*vec2(1.,asp)-vec2(1.-rd,asp-rd);
float d=length(max(p,0.))-rd,w=fwidth(d);
float a=(1.-smoothstep(-w,w*.4,d))*al;
o=vec4(col*a,a);
}
