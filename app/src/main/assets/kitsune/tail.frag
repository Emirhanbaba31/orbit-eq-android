#version 300 es
precision highp float;
in vec4 Q;
uniform vec3 C;
uniform vec3 bone;
uniform float t,lit,hot;
out vec4 o;
void main(){float s=Q.x,w=Q.y,e=Q.z,k=Q.w;
  float u=w*.5+.5;
u+=(.035+.10*e)*sin(s*17.-t*5.+k*1.7)*(1.-w*w);
float n=6.,x=u*n,fw=fwidth(x)+1e-4,ln=1.-smoothstep(.35,1.25,abs(fract(x)-.5)/fw);
ln*=(1.-smoothstep(.30,.62,fw));
  float ed=1.-smoothstep(.4,1.7,(1.-abs(w))/fwidth(w)),fade=smoothstep(0.,.10,s),loud=.5+.9*e;
  vec3 c=C*(.05+.13*(1.-s)*(1.-s)+.16*e)+C*ln*(.34+.42*loud)+mix(C,bone,.22+.3*e+.40*hot)*ed*(.62+.45*e+.25*hot);
float a=(.80+.2*ed)*fade;
o=vec4(c*fade*lit,a);
}
