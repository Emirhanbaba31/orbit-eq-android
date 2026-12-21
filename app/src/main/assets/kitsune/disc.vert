#version 300 es
precision highp float;
uniform vec4 cam;
uniform vec4 view;
vec4 proj(vec3 p){vec3 q=p-cam.xyz;
float d=-q.z;
float n=.5,f=9.;
return vec4((q.x*cam.w)*view.x+view.z*d,(q.y*cam.w)*view.y+view.w*d,(d*(f+n)-2.*f*n)/(f-n),d);
}layout(location=0)in vec2 a;
uniform vec3 c,x,y;
out vec2 q;
out vec3 P;
void main(){q=a;
P=c+x*a.x+y*a.y;
gl_Position=proj(P);
}
