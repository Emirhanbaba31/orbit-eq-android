#version 300 es
precision highp float;
in vec2 q;
uniform vec3 acc,bone;
uniform float t,k,lit,hot;
out vec4 o;
void main(){float y=q.y*.5+.5,x=q.x+(.10+.26*y)*sin(y*5.-t*6.+k*2.3)*y;
float w=.78*sqrt(max(y,0.))*pow(max(1.-y,0.),.85)*1.55;
float d=abs(x)/max(w,1e-3),f=fwidth(d)+1e-4;
  float a=(1.-smoothstep(.0,1.3,abs(d-.90)/f)),b=(1.-smoothstep(0.,1.2,abs(d-.52)/f))*step(y,.80),c=(1.-smoothstep(.20,.34,d))*step(.06,y)*(1.-smoothstep(.40,.62,y));
float in1=step(d,.90);
  vec3 col=mix(acc,bone,.12+.45*hot)*a+acc*b*(.35+.65*lit)+mix(acc,bone,.6+.4*hot)*c*lit+acc*in1*.10*lit;
float al=max(max(a,b),max(c*lit,in1*.5*lit))*mix(.16,1.,lit);
o=vec4(col*mix(.16,1.,lit),al)*step(d,1.4)*step(y,.995);
}
