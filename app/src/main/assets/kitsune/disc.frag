#version 300 es
precision highp float;
in vec2 q;
in vec3 P;
uniform vec3 acc,x,y;
uniform vec4 cam;
uniform float spin,lv[12],lit,glow;
out vec4 o;
void main(){float r=length(q);
if(r>1.)discard;
float a=atan(q.y,q.x)+spin;
vec3 n=normalize(cross(x,y)),v=normalize(cam.xyz-P);
  float an=pow(abs(sin(a*1.+.6-spin)),14.)*.75+pow(abs(sin(a-spin+2.1)),30.)*.5;
float gr=.82+.18*sin(r*150.);
vec3 c=vec3(.028+.11*an*gr);
  float ring=r*12.;
int i=int(clamp(ring,0.,11.));
float w=fwidth(ring);
float l=1.-smoothstep(0.,1.,abs(fract(ring)-.5)/w*.8);
c+=acc*l*step(.36,r)*(.12+1.1*lv[i])*(.6+glow);
  c=mix(c,vec3(.86)*(.8+.2*an),(1.-smoothstep(.32,.335,r)));
c=mix(c,acc*.95,(1.-smoothstep(.32,.335,r))*step(.0,sin(a))*step(r,.27)*step(.10,r));
c=mix(c,vec3(.02),(1.-smoothstep(.03,.045,r)));
  float e=smoothstep(.955,.975,r);
c=mix(c,acc*(1.1+glow),e);
float aa=1.-smoothstep(1.-fwidth(r)*1.5,1.,r);
o=vec4(c*mix(.45,1.,lit),1.)*aa;
}
