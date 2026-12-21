#version 300 es
precision highp float;
uniform vec4 cam;
uniform vec4 view;
vec4 proj(vec3 p){vec3 q=p-cam.xyz;
float d=-q.z;
float n=.5,f=9.;
return vec4((q.x*cam.w)*view.x+view.z*d,(q.y*cam.w)*view.y+view.w*d,(d*(f+n)-2.*f*n)/(f-n),d);
}layout(location=0)in vec4 a;
layout(location=1)in vec3 n;
layout(location=2)in uvec4 bi;
layout(location=3)in vec4 bw;
  uniform vec4 B[66];
uniform vec3 tx;
out vec3 N,P;
out vec2 uf,ub;
out float fz,seam;
  void main(){vec3 r=a.xyz,p=vec3(0),m=vec3(0);
for(int i=0;i<4;i++){int k=int(bi[i])*3;
vec4 h=vec4(r,1);
p+=bw[i]*vec3(dot(B[k],h),dot(B[k+1],h),dot(B[k+2],h));
m+=bw[i]*vec3(dot(B[k].xyz,n),dot(B[k+1].xyz,n),dot(B[k+2].xyz,n));
}
  N=m;
P=p;
fz=n.z;
seam=a.w;
float s=tx.x;
vec2 q=vec2((r.x-tx.z)*s,(tx.y-r.y)*s+10.);
uf=vec2((320.+q.x)/1280.,q.y/960.);
ub=vec2((960.-q.x)/1280.,q.y/960.);
gl_Position=proj(p);
}
