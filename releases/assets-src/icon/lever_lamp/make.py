import sys, math, numpy as np
sys.path.insert(0,'.')
from PIL import Image, ImageFilter, ImageDraw
from scene_v import *
# ---------- фон как в образце (тот же код, что у прошлой иконки) ----------
_argv=list(sys.argv); sys.argv=['x']
_cwd='../icon'
import os; os.chdir(_cwd)
exec(open('icon.py').read().split('# ---- моток')[0])
os.chdir('../icon2')
background=Image.fromarray(np.clip(bg,0,255).astype(np.uint8),'RGBA')
# ---------- сцена ----------
AX,AZ,BX,BZ=12,12,-12,-12
YAW,PITCH=225,30
V=rotmat('x',PITCH)@rotmat('y',YAW)
# видимые боковые грани: какая смотрит вправо (у рычага) и влево (у лампы)
faces={'north':(0,0,-1),'south':(0,0,1),'east':(1,0,0),'west':(-1,0,0)}
vis={k:V@np.array(n,float) for k,n in faces.items()}
visible=[k for k in vis if vis[k][2]>0]
right=max(visible,key=lambda k:vis[k][0]); left=min(visible,key=lambda k:vis[k][0])

def face_center(ox,oz,face,y=6.0,out=0.0):
    c={'north':(ox+8,y,oz-out),'south':(ox+8,y,oz+16+out),'east':(ox+16+out,y,oz+8),'west':(ox-out,y,oz+8)}[face]
    return np.array(c,float)
def plug(ox,oz,face,tex,y=6.0):
    h=1.6; d=1.0
    c=face_center(ox,oz,face,y)
    if face in('east','west'):
        f=[c[0]-(0 if face=='east' else d),y-h,c[2]-h]; t=[c[0]+(d if face=='east' else 0),y+h,c[2]+h]
    else:
        f=[c[0]-h,y-h,c[2]-(0 if face=='south' else d)]; t=[c[0]+h,y+h,c[2]+(d if face=='south' else 0)]
    return cube(f,t,tex,{k:[0,0,4,4] for k in ALL})
LA=float(_argv[2]) if len(_argv)>2 else 45
M=model(AX,AZ,BX,BZ,LA)
M['elements'].append(plug(AX,AZ,right,'icon:block/plug_src'))
M['elements'].append(plug(BX,BZ,left,'icon:block/plug_dst'))
SS=1024; ZOOM=0.66*SS/1024*1.0
Z=float(_argv[1]) if len(_argv)>1 else 0.36
scene=render([(M,0)],size=SS,yaw=YAW,pitch=PITCH,zoom=Z)
scale=SS/30.0*Z
def proj(p):
    q=(np.array(p)-8)@V.T
    return SS/2+q[0]*scale, SS/2-q[1]*scale
# ---------- провод: провисание между выступами разъёмов ----------
a=face_center(AX,AZ,right,out=1.0); b=face_center(BX,BZ,left,out=1.0)
pts=[]
for t in np.linspace(0,1,80):
    p=a*(1-t)+b*t; p=p.copy(); p[1]-=9.0*4*t*(1-t)
    pts.append(proj(p))
P=np.array(pts,np.float32); W=1.15*scale
x0=int(P[:,0].min()-W-4); x1=int(P[:,0].max()+W+4); y0=int(P[:,1].min()-W-4); y1=int(P[:,1].max()+W+4)
gy,gx=np.mgrid[y0:y1,x0:x1].astype(np.float32)
best=np.full(gx.shape,1e9,np.float32); vx=np.zeros_like(gx); vy=np.zeros_like(gx)
for i in range(len(P)-1):
    ax_,ay_=P[i]; bx_,by_=P[i+1]; ex,ey=bx_-ax_,by_-ay_; l2=ex*ex+ey*ey
    t=np.clip(((gx-ax_)*ex+(gy-ay_)*ey)/l2,0,1); qx=gx-(ax_+t*ex); qy=gy-(ay_+t*ey); d=qx*qx+qy*qy
    m=d<best; best[m]=d[m]; vx[m]=qx[m]; vy[m]=qy[m]
d=np.sqrt(best); nx=vx/W; ny=vy/W; nz=np.sqrt(np.clip(1-nx*nx-ny*ny,0,1))
L=np.array([-0.45,-0.7,0.55]); L/=np.linalg.norm(L)
dif=np.clip(nx*L[0]+ny*L[1]+nz*L[2],0,1)
Hh=L+np.array([0,0,1]); Hh/=np.linalg.norm(Hh); spec=np.clip(nx*Hh[0]+ny*Hh[1]+nz*Hh[2],0,1)**30
base=np.array((205,34,28),np.float32)
col=base*(0.28+0.85*dif[...,None])+np.array((255,200,180),np.float32)*(0.8*spec[...,None])
alpha=np.clip(W-d+0.5,0,1)*255
wire=np.zeros((y1-y0,x1-x0,4),np.float32); wire[...,:3]=np.clip(col,0,255); wire[...,3]=alpha
wim=Image.new('RGBA',(SS,SS),(0,0,0,0)); wim.alpha_composite(Image.fromarray(wire.astype(np.uint8),'RGBA'),(x0,y0))
obj=Image.new('RGBA',(SS,SS),(0,0,0,0)); obj.alpha_composite(scene); obj.alpha_composite(wim)
# ---------- контур как у образца: тёмная обводка по силуэту ----------
A=np.asarray(obj.split()[3])>40
ring=np.zeros_like(A)
R=max(3,int(round(0.42*scale)))
yy,xx=np.mgrid[-R:R+1,-R:R+1]; disk=(xx*xx+yy*yy)<=R*R
pad=np.pad(A,R)
for dy,dx in zip(*np.nonzero(disk)):
    ring|=pad[dy:dy+A.shape[0],dx:dx+A.shape[1]]
outline=Image.new('RGBA',(SS,SS),(0,0,0,0))
oarr=np.zeros((SS,SS,4),np.uint8); oarr[ring&~A]=(28,16,12,255)
outline=Image.fromarray(oarr,'RGBA')
final=Image.new('RGBA',(SS,SS),(0,0,0,0)); final.alpha_composite(outline); final.alpha_composite(obj)
# ---------- композиция на фоне ----------
bg2=background.resize((SS,SS),Image.LANCZOS)
lamp_c=proj(np.array([BX+8,9.0,BZ+8]))
gm=Image.new('L',(SS,SS),0); gd=ImageDraw.Draw(gm)
gr=int(15*scale); gd.ellipse([lamp_c[0]-gr,lamp_c[1]-gr,lamp_c[0]+gr,lamp_c[1]+gr],fill=150)
gm=gm.filter(ImageFilter.GaussianBlur(int(5*scale)))
glow=Image.new('RGBA',(SS,SS),(255,196,96,0)); glow.putalpha(gm)
sm=final.split()[3].point(lambda v:int(v*0.5)).filter(ImageFilter.GaussianBlur(int(0.9*scale)))
shadow=Image.new('RGBA',(SS,SS),(8,26,58,0)); shadow.putalpha(sm)
# сдвиг сцены по вертикали к центру
bbox=final.getbbox(); cy=(bbox[1]+bbox[3])/2; cx=(bbox[0]+bbox[2])/2
off=(int(SS/2-cx),int(SS/2-cy+10))
mask=bg2.split()[3]
layer=Image.new('RGBA',(SS,SS),(0,0,0,0))
layer.alpha_composite(shadow,(off[0]+int(0.5*scale),off[1]+int(0.9*scale))); layer.alpha_composite(glow,(off[0],off[1]))
# свечение и тень — только внутри круга (под белым ободком)
inner=Image.fromarray(((np.hypot(*(np.mgrid[0:SS,0:SS]-SS/2+0.5))<SS*0.46)*255).astype(np.uint8),'L')
la=np.minimum(np.asarray(layer.split()[3]),np.asarray(inner)); layer.putalpha(Image.fromarray(la))
out=bg2.copy(); out.alpha_composite(layer); out.alpha_composite(final,off)
out=out.resize((512,512),Image.LANCZOS)
# восстановить точную прозрачность углов по фону
o=np.asarray(out).copy(); o[...,3]=np.asarray(background)[...,3]
Image.fromarray(o,'RGBA').save('wiremod_icon_lever.png')
print('bbox',bbox,'size',(bbox[2]-bbox[0])/SS)
