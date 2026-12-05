"""Провод и штекеры так же, как их строит WireRenderer в игре (в единицах модели: 1 блок = 16)."""
import numpy as np, math
from PIL import Image
WIRE_TEX=np.asarray(Image.open('mod/assets/wiremod/textures/entity/wire.png').convert('RGBA')).astype(np.float32)
WHITE=np.full((2,2,4),255,np.float32)
def shade_col(rgb,powered=True):
    k=1.0 if powered else 0.6; add=25 if powered else 0
    return tuple(min(255,int(((rgb>>s)&255)*k+add)) for s in (16,8,0))
L0=np.array([0.2,1.0,-0.7]); L0/=np.linalg.norm(L0); L1=np.array([-0.2,1.0,0.7]); L1/=np.linalg.norm(L1)
def ent_light(n):
    n=np.array(n,float); n/=np.linalg.norm(n)+1e-9
    return min(1.0,0.4+0.6*(max(0,n@L0)+max(0,n@L1)))
UP=np.array([0,1.0,0])
def wire_quads(a,b,color=0xC0281E,powered=True,thickness=1/16,segments=24,sag=None):
    a=np.array(a,float)/16; b=np.array(b,float)/16      # в блоки
    d=b-a; L=np.linalg.norm(d)
    if sag is None:
        hz=math.hypot(d[0],d[2]); sag=min(4.0,hz*0.06+L*0.01)
    seg=int(min(max(math.ceil(L*2.0),2),segments)); r=thickness/2
    chord=d/L; side=np.cross(chord,UP); side=side/np.linalg.norm(side)
    pts=[a+d*(i/seg)+np.array([0,-sag*4*(i/seg)*(1-i/seg),0]) for i in range(seg+1)]
    ups=[]
    for i in range(seg+1):
        tg=pts[min(i+1,seg)]-pts[max(i-1,0)]; up=np.cross(side,tg); ups.append(up/np.linalg.norm(up))
    def fn(k,up): return [up,side,-up,-side][k]
    def fe(k,up): return side if k%2==0 else up
    tint=shade_col(color,powered); Q=[]
    for i in range(seg):
        for k in range(4):
            n0,n1=fn(k,ups[i]),fn(k,ups[i+1]); e0,e1=fe(k,ups[i]),fe(k,ups[i+1])
            c0=pts[i]+n0*r; c1=pts[i+1]+n1*r
            corners=[c0-e0*r,c0+e0*r,c1+e1*r,c1-e1*r]
            uv=[(0,0),(0,1),(1,1),(1,0)]
            Q.append(([p*16 for p in corners],uv,WIRE_TEX,tint,ent_light((n0+n1)/2)))
    return Q
def box_quads(base,top,du,dv,tint):
    base=np.array(base,float); top=np.array(top,float); du=np.array(du,float); dv=np.array(dv,float)
    nrm=(top-base); nrm=nrm/np.linalg.norm(nrm)
    b00,b10,b11,b01=base-du-dv,base+du-dv,base+du+dv,base-du+dv
    t00,t10,t11,t01=top-du-dv,top+du-dv,top+du+dv,top-du+dv
    faces=[((t00,t10,t11,t01),nrm),((b00,b10,t10,t00),-dv),((b10,b11,t11,t10),du),((b11,b01,t01,t11),dv),((b01,b00,t00,t01),-du)]
    uv=[(0,0),(1,0),(1,1),(0,1)]
    return [(list(f),uv,WHITE,tint,ent_light(n)) for f,n in faces]
def plug_quads(center,normal,u,v,color,powered=True):
    """center — центр грани блока (ед. модели), normal/u/v — единичные векторы грани."""
    center=np.array(center,float); normal=np.array(normal,float); u=np.array(u,float); v=np.array(v,float)
    rgb=shade_col(color,powered); dark=tuple(c//3 for c in rgb)
    base=center+normal*0.002*16; top=center+normal*(0.046875*16)
    Q=box_quads(base,top,u*0.0625*16,v*0.0625*16,rgb)
    Q+=box_quads(top,top+normal*0.004*16,u*0.03125*16,v*0.03125*16,dark)
    return Q, top
