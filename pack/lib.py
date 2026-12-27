import os,json,math,random
import numpy as np
from PIL import Image
ROOT='/home/claude/wild/pack/assets/minecraft/'
def path(n):
    p=ROOT+n; os.makedirs(os.path.dirname(p),exist_ok=True); return p
def save(a,n,meta=None):
    im=a if isinstance(a,Image.Image) else Image.fromarray(np.clip(np.round(a),0,255).astype('uint8'),'RGBA' if a.shape[2]==4 else 'RGB')
    im.save(path('textures/'+n+'.png'))
    if meta: json.dump(meta,open(path('textures/'+n+'.png.mcmeta'),'w'))
def js(o,n): json.dump(o,open(path(n+'.json'),'w'),separators=(',',':'))
def hexc(s): s=s.lstrip('#'); return np.array([int(s[i:i+2],16) for i in(0,2,4)],float)
def mix(a,b,t): return a+(b-a)*t
def blank(w,h=None): return np.zeros((h or w,w,4))
def put(a,x,y,c,al=255):
    x=int(x);y=int(y)
    if 0<=x<a.shape[1] and 0<=y<a.shape[0]: a[y,x,:3]=c; a[y,x,3]=al
def noise(w,h,cx,cy,rng):
    """이어 붙는 부드러운 무늬 0..1"""
    g=rng.random((cy,cx)); ys=np.arange(h)/h*cy; xs=np.arange(w)/w*cx
    y0=ys.astype(int);x0=xs.astype(int);fy=(ys-y0)[:,None];fx=(xs-x0)[None]
    fy=fy*fy*(3-2*fy);fx=fx*fx*(3-2*fx)
    G=lambda j,i:g[(y0+j)%cy][:,(x0+i)%cx]
    return (G(0,0)*(1-fx)+G(0,1)*fx)*(1-fy)+(G(1,0)*(1-fx)+G(1,1)*fx)*fy
