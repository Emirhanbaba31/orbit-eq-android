# Kum denemesi: kum.src.html + kum.js + kitsune hareketi -> ../kum.html (tek dosya)
import json, struct, base64, io, re, sys
from pathlib import Path
import numpy as np
from PIL import Image
from fontTools.ttLib import TTFont
from fontTools import subset
H = Path(__file__).parent; K = H.parent/'dj'/'kitsune'
b64 = lambda b: base64.b64encode(b).decode()

# --- kitsune yüzeyinden kum taneleri ---
raw = (K/'kitsune.bin').read_bytes(); n = struct.unpack('<I', raw[:4])[0]; h = json.loads(raw[4:4+n]); o = 4+n; nv, nf = h['nv'], h['nf']
def take(t, c, w):
    global o
    a = np.frombuffer(raw, t, c*w, o).reshape(c, w); o += a.nbytes; return a
P = take('<i2', nv, 4)[:, :3]/30000; N = take('i1', nv, 4)[:, :3]/127; BI = take('u1', nv, 4); BW = take('u1', nv, 4); F = take('<u2', nf, 3).astype(int)
rng = np.random.default_rng(9); NB = 44000
A, B, C = P[F[:, 0]], P[F[:, 1]], P[F[:, 2]]; ar = np.linalg.norm(np.cross(B-A, C-A), axis=1)
ar = ar*np.where(((A+B+C)/3)[:, 1] > .5, 2.4, 1)          # maskede daha sık tane
f = rng.choice(nf, NB, p=ar/ar.sum()); r1, r2 = np.sqrt(rng.random(NB)), rng.random(NB)
w = np.stack([1-r1, r1*(1-r2), r1*r2], 1); mix = lambda X: (X[F[f]]*w[..., None]).sum(1)
p = mix(P); q = mix(N); q /= np.linalg.norm(q, axis=1, keepdims=True)+1e-6; v = F[f, w.argmax(1)]
im = np.asarray(Image.open(K/'kitsune.png').convert('RGB')).astype(float)/255; s = h['pxPerUnit']
qx, qy = (p[:, 0]-h['mid'])*s, (h['top']-p[:, 1])*s+10
def tex(x, y): return im[np.clip(y, 0, im.shape[0]-1).astype(int), np.clip(x, 0, im.shape[1]-1).astype(int)]
k = np.clip((q[:, 2]+.12)/.24, 0, 1)[:, None]; col = tex(960-qx, qy)*(1-k)+tex(320+qx, qy)*k
pts = np.concatenate([(p*30000).astype('<i2').view('u1').reshape(NB, 6), (q*127).astype('i1').view('u1'), (col[:, :2]*255).astype('u1'), BI[v], BW[v]], 1)
hd = json.dumps({'n': NB, 'bones': h['bones']}).encode(); fox = struct.pack('<I', len(hd))+hd+pts.tobytes()

# --- yazı: Archivo'nun genişlik ekseni ---
ft = TTFont(H.parents[4]/'upscaler/web/public/fonts/archivo_variable.ttf'); op = subset.Options(); op.layout_features = ['kern', 'tnum', 'liga', 'mark', 'ccmp', 'locl']
sb = subset.Subsetter(op); sb.populate(unicodes=list(range(32, 127))+[ord(c) for c in 'çğıöşüÇĞİÖŞÜâ·–−’“”%°…']); sb.subset(ft); bio = io.BytesIO(); ft.save(bio)

# --- kitsune hareketi: çizimi at, iskeleti dışarı ver ---
J = (K/'kitsune2.js').read_text('utf8'); L = J.split('\n')
i = lambda s: next(a for a, l in enumerate(L) if s in l)
a, b = i("const pos=new Int16Array(buf.slice(o,o+nv*8))"), i("const J={};h.bones"); L[a:b] = []
a = i("KIT={g,h,J,body"); L[a] = " KIT={g:null,h,J,NT:9,NS:40,tv:new Float32Array(9*40*2*10),ready:false}}"
a = i("if(!KIT.ready||K.dry)return;"); L[a] = """ const B=new Float32Array(66*4);KIT.h.bones.forEach((b,i)=>{const[R,p]=G[b.name],d=V.sub(p,M3.vec(R,b.j));for(let r=0;r<3;r++)B.set([R[r],R[3+r],R[6+r],d[r]],(i*3+r)*4)});
 const D=[],Ry=M3.y(s.yaw*.5);for(const i of[0,1]){const c0=[s['r'+i+'x'],s['r'+i+'y'],s['r'+i+'z']],c=i===1&&K.mv==='finger'?sk.W(c0):V.add(M3.vec(Ry,c0),[s.x*.6,0,0]),R=M3.mul(M3.z(s['r'+i+'r']),M3.x(s['r'+i+'t']-Math.PI/2));D.push(...c,...M3.vec(R,[.215,0,0]),...M3.vec(R,[0,.215,0]))}
 K.out={B,D,tl,spin:K.spin,av,say:on?K.say:'Kapalı',job:K.job?K.job.i:-1,lit:K.lit,hot:K.hot}}"""
e = i("return{traces,newSong,K,KC,EN"); L[a+1:e] = []
J = '\n'.join(L).replace("KC=$('#tr')", "KC=null").replace("return{traces,newSong,K,KC,EN,", "return{traces,newSong,K,KC,EN,get playing(){return PLAY},get out(){return K.out},").replace("const traces=KZ.traces,newSong=KZ.newSong;", "")
J = J.replace("idx=new Uint16Array", "0;//")
html = (H/'kum.src.html').read_text('utf8')
for k_, v_ in {'@@FONT@@': b64(bio.getvalue()), '@@FOX@@': b64(fox), '@@JS@@': (H/'kum.js').read_text('utf8'), '@@KITSUNE@@': J}.items(): html = html.replace(k_, v_)
(H.parent/'kum.html').write_text(html, 'utf8'); print('font', len(bio.getvalue())//1024, 'KB, toplam', len(html)//1024, 'KB')
