#version 300 es
precision highp float;
in vec3 N,P,r0;
in vec2 uf;
in float fz;
uniform sampler2D tex;
uniform vec4 cam;
uniform vec3 acc,bone;
uniform float am,t,beat;
out vec4 o;
  void main(){if(r0.y<.515||!gl_FrontFacing)discard;
vec3 n=normalize(N),v=normalize(cam.xyz-P);
float nv=max(dot(n,v),0.),x=r0.y*74.+r0.z*20.-t*.5,w=fwidth(x),ln=1.-smoothstep(.45,1.35,abs(fract(x)-.5)/w);
ln*=1.-smoothstep(.45,.8,w);
  float rim=pow(1.-nv,2.2),em=texture(tex,uf).g*smoothstep(.0,.2,fz),up=smoothstep(.50,.66,r0.y);
float eye=em*step(r0.y,.71)*step(.60,r0.y);
  vec3 c=acc*ln*(.30+.75*rim)+mix(acc,bone,.55)*rim*.55+mix(acc,bone,.35)*em*(.55+.35*beat)+bone*eye*.55;
float a=am*up;
o=vec4(c*a,a*(.55+.25*rim));
}
