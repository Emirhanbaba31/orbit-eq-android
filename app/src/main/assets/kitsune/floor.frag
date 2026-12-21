#version 300 es
precision highp float;
in vec2 q;
uniform vec3 acc,bone;
uniform float lv[12],am,hot,beat,sh;
out vec4 o;
float L(float d){return 1.-smoothstep(.3,1.5,abs(d)/(fwidth(d)+1e-4));
}void main(){float r=length(q),a=atan(q.x,-q.y)/3.14159,u=abs(a)*11.;
int i=int(clamp(floor(u),0.,10.));
float l=mix(lv[i],lv[min(i+1,11)],fract(u));
  float x=L(r-(.62+.10*l+.03*beat))*.9+L(r-.55)*.30+L(r-(.78+.12*l+.05*beat))*hot*.8+L(r-(.94+.10*l))*hot*.35;
vec3 c=mix(acc,bone,.25*hot)*x*am;
float w=sh>0.&&sh<1.?L(r-(.4+1.5*sh))*(1.-sh):0.;
c+=mix(acc,bone,.6)*w*1.2;
float e=1.-smoothstep(1.55,1.9,r);
o=vec4(c*e,max(x*am,w)*e);
}
