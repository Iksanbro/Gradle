import math, numpy as np
from kit import *
# --- Сигнальный провод: моток из двух витков + хвост с медным кончиком ---
def helix(t0,t1,k=80):
    return [(15.5+10.8*math.cos(t), 11.5+5.6*math.sin(t)+6.0*(t/(4*math.pi)) ) for t in np.linspace(t0,t1,k)]
paths=[]
segs=[]
T=4*math.pi
step=math.pi
# разбить на половины: задняя (sin<0, t in (pi,2pi)) и передняя
pieces=[]
for k in range(4):
    a=k*step; b=(k+1)*step
    front = (k%2==0)   # sin>0 на (0,pi) — ближе к зрителю
    pieces.append((helix(a,b),front))
for pts,front in pieces:
    if not front: paths.append((pts,1.85,'red',0.3))
for pts,front in pieces:
    if front: paths.append((pts,1.95,'red',0.62))
# хвост из конца мотка вниз-вправо и медный кончик
end=helix(T,T)[0]
tail=bezier(end,(end[0]+2,end[1]+4),(23,27),(26,28),30)
paths.append((tail,1.9,'red',0.6))
paths.append(([(26.3,27.7),(29.6,29.3)],1.25,'copper',0.7))
c=tube_render(32,paths)
c.image(outline=(38,8,8)).save('out/signal_wire.png')

# --- Сигнальный кабель: верёвка по диагонали, вокруг — красный провод спиралью ---
a=(4.5,27.5); b=(27.5,4.5)
dx,dy=b[0]-a[0],b[1]-a[1]; L=math.hypot(dx,dy); ux,uy=dx/L,dy/L; px_,py_=-uy,ux
rope=[(a[0]+ux*s,a[1]+uy*s) for s in np.linspace(0,L,40)]
paths=[(rope,3.9,'rope',0.6)]
def spiral(s0,s1,front):
    pts=[]
    for s in np.linspace(s0,s1,30):
        ph=s*2*math.pi/8.0
        off=3.9*math.cos(ph)
        pts.append((a[0]+ux*s+px_*off, a[1]+uy*s+py_*off))
    return pts
back=[];front=[]
s=0.0
seg=4.0   # полвитка
k=0
while s<L-0.1:
    pts=spiral(s,min(L,s+seg),k%2==0)
    (front if k%2==0 else back).append(pts); s+=seg; k+=1
c=tube_render(32,[(p,1.15,'red',0.2) for p in back]+paths+[(p,1.3,'red',0.7) for p in front])
# текстура волокон верёвки: косые светлые/тёмные штрихи
for y in range(32):
    for x in range(32):
        if c.mat[y,x]=='rope':
            if (x+2*y)%5==0: c.val[y,x]=max(0,c.val[y,x]-0.22)
            elif (x+2*y)%5==2: c.val[y,x]=min(1,c.val[y,x]+0.12)
c.image(outline=(46,30,14)).save('out/signal_cable.png')
