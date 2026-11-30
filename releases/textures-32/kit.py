"""Пиксельный набор: рампы цветов в духе Create, рендер «высокое разрешение → 32×32» с квантованием по рампе и контуром."""
import numpy as np, math
from PIL import Image

def hexr(*h): return [tuple(int(x[i:i+2],16) for i in (1,3,5)) for x in h]
RAMP = {
  'brass':   hexr('#5e3a19','#8f5a26','#c4852f','#e8b04a','#f7d77a','#fff1c0'),
  'wood':    hexr('#1f140d','#2e1e14','#3f2a1c','#523826','#664831','#7d5a3d'),
  'andesite':hexr('#3f403c','#585a55','#73756f','#8f918a','#acaea6','#c9cbc3'),
  'copper':  hexr('#4f220f','#7c3518','#b4552a','#e07a3d','#f6a86a','#ffd2a8'),
  'red':     hexr('#3a0909','#6e1313','#a8211b','#d9392a','#f56a50','#ffb3a0'),
  'rope':    hexr('#4a3519','#715429','#9a7a42','#c2a061','#ddc184','#f2e1b0'),
  'steel':   hexr('#1c1e24','#2c3038','#434852','#5f6672','#868d99','#b8bec8'),
  'rubber':  hexr('#0e0e10','#18181b','#232327','#303035','#424249','#5a5a62'),
  'paper':   hexr('#8c8270','#b3a88f','#d1c7ad','#e6ddc6','#f4eedd','#fffaf0'),
  'cream':   hexr('#6b6252','#968b75','#c2b799','#ddd3b7','#efe7d2','#fffbef'),
  'lampoff': hexr('#2a0c08','#45140d','#5f1d12','#7a2817','#94351f','#ad4a2c'),
  'lampon':  hexr('#7a2a0c','#b8461a','#e8762a','#fba743','#ffd57a','#fff6c8'),
  'blue':    hexr('#0e1a3a','#1a2f6b','#2a49a8','#3f68d6','#6c93ef','#a9c2ff'),
  'green':   hexr('#0c2a12','#164a1f','#23722f','#349c43','#5cc463','#9be79c'),
  'yellow':  hexr('#4a3a08','#7d620e','#b8921a','#e3bb2e','#f7dc62','#fff3a8'),
  'glass':   hexr('#2a2f38','#3d4450','#555e6d','#727c8c','#98a2b2','#c7cfdc'),
}
def shade_ramp(name, v):
    r=RAMP[name]; i=int(round(np.clip(v,0,1)*(len(r)-1))); return r[i]

class Canvas:
    """mat: индекс материала (-1 пусто), val: тон 0..1. Рисуем на 32×32 напрямую (каждая клетка — пиксель)."""
    def __init__(s,n=32,bg=None):
        s.n=n; s.mat=np.full((n,n),None,object); s.val=np.zeros((n,n))
        s.over={}  # явные цвета
    def put(s,x,y,mat,v):
        if 0<=x<s.n and 0<=y<s.n: s.mat[y,x]=mat; s.val[y,x]=v; s.over.pop((x,y),None)
    def color(s,x,y,c):
        if 0<=x<s.n and 0<=y<s.n: s.over[(x,y)]=c; s.mat[y,x]=s.mat[y,x] or 'x'
    def fill(s,x0,y0,x1,y1,mat,fn):
        for y in range(y0,y1+1):
            for x in range(x0,x1+1): s.put(x,y,mat,fn(x,y))
    def image(s,outline=None):
        n=s.n; im=Image.new('RGBA',(n,n),(0,0,0,0)); px=im.load()
        for y in range(n):
            for x in range(n):
                if (x,y) in s.over: px[x,y]=tuple(s.over[(x,y)])+(255,)
                elif s.mat[y,x] not in (None,'x'): px[x,y]=shade_ramp(s.mat[y,x],s.val[y,x])+(255,)
        if outline:
            src=im.copy(); sp=src.load()
            for y in range(n):
                for x in range(n):
                    if sp[x,y][3]==0 and any(0<=x+dx<n and 0<=y+dy<n and sp[x+dx,y+dy][3]>0 for dx,dy in ((1,0),(-1,0),(0,1),(0,-1))):
                        px[x,y]=outline+(255,)
        return im

def tube_render(n, paths, ss=8):
    """paths: список (точки в координатах 0..n, радиус, материал, базовый тон). Позже — поверх.
    Возвращает Canvas: тон из освещения трубки (свет сверху-слева), материал по покрытию."""
    N=n*ss; yy,xx=np.mgrid[0:N,0:N].astype(np.float32)/ss
    mat=np.full((N,N),-1,np.int16); val=np.zeros((N,N),np.float32)
    L=np.array([-0.55,-0.65,0.53]); L/=np.linalg.norm(L)
    for idx,(pts,r,_,base) in enumerate(paths):
        P=np.array(pts,np.float32); best=np.full((N,N),1e9,np.float32); vx=np.zeros((N,N),np.float32); vy=np.zeros((N,N),np.float32)
        for i in range(len(P)-1):
            ax,ay=P[i]; bx,by=P[i+1]; ex,ey=bx-ax,by-ay; l2=ex*ex+ey*ey+1e-9
            t=np.clip(((xx-ax)*ex+(yy-ay)*ey)/l2,0,1); qx=xx-(ax+t*ex); qy=yy-(ay+t*ey); d=qx*qx+qy*qy
            m=d<best; best[m]=d[m]; vx[m]=qx[m]; vy[m]=qy[m]
        d=np.sqrt(best); ins=d<r
        nx=vx/r; ny=vy/r; nz=np.sqrt(np.clip(1-nx*nx-ny*ny,0,1))
        dif=np.clip(nx*L[0]+ny*L[1]+nz*L[2],0,1)
        v=np.clip(base*0.35+dif*0.75-0.1,0,1)
        v=np.where(d>r*0.72,v-0.38,v)
        mat[ins]=idx; val[ins]=v[ins]
    c=Canvas(n)
    for y in range(n):
        for x in range(n):
            blk=mat[y*ss:(y+1)*ss,x*ss:(x+1)*ss]; cov=(blk>=0).mean()
            if cov<0.45: continue
            vals,counts=np.unique(blk[blk>=0],return_counts=True); m=vals[np.argmax(counts)]
            v=val[y*ss:(y+1)*ss,x*ss:(x+1)*ss][blk==m].mean()
            c.put(x,y,paths[m][2],v)
    return c

def bezier(p0,p1,p2,p3,k=60):
    return [tuple((1-t)**3*np.array(p0)+3*(1-t)**2*t*np.array(p1)+3*(1-t)*t*t*np.array(p2)+t**3*np.array(p3)) for t in np.linspace(0,1,k)]

def preview(files, out, scale=8, cols=6):
    ims=[Image.open(f).convert('RGBA') for f in files]
    cell=32*scale+8; rows=(len(ims)+cols-1)//cols
    o=Image.new('RGBA',(cell*cols,cell*rows),(48,48,52,255))
    for i,im in enumerate(ims):
        o.alpha_composite(im.resize((im.width*scale,im.height*scale),Image.NEAREST),((i%cols)*cell+4,(i//cols)*cell+4))
    o.save(out)
