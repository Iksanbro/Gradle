import numpy as np, math
from PIL import Image
import sys
S=512; k=S/256.0
RW=float(sys.argv[1]) if len(sys.argv)>1 else 118.16
RA=float(sys.argv[2]) if len(sys.argv)>2 else 124.94
CC=float(sys.argv[3]) if len(sys.argv)>3 else 127.7
p=np.load('fit.npy'); c0,step,sig,usemax=p[:4]; coefs=p[4:].reshape(3,7)
samp=np.asarray(Image.open('sample.png').convert('RGBA')).astype(float)
# ---- радиальная таблица кольца из образца (r >= 114) ----
H=256; yy,xx=np.mgrid[0:H,0:H].astype(float); r0=np.hypot(xx-127.5,yy-127.5)
bins=np.arange(114,128.01,0.25); lut=[]
for b in bins:
    m=np.abs(r0-b)<0.35
    a=samp[m]; w=a[:,3:4]/255
    rgb=(a[:,:3]*w).sum(0)/max(w.sum(),1e-6); lut.append(list(rgb)+[a[:,3].mean()])
lut=np.array(lut)
# ---- фон в 512 ----
Y,X=np.mgrid[0:S,0:S].astype(float)
x=(X+0.5)/k-0.5; y=(Y+0.5)/k-0.5; r=np.hypot(x-127.5,y-127.5)
def dline(v): return np.abs(((v-c0)/step+0.5)%1-0.5)*step
gx=np.exp(-dline(x)**2/(2*sig*sig)); gy=np.exp(-dline(y)**2/(2*sig*sig)); g=np.maximum(gx,gy) if usemax else gx+gy
cols=[np.ones_like(r),r/100,(r/100)**2,(r/100)**3,(r/100)**4,g,g*r/100]
img=np.zeros((S,S,4))
for ch in range(3): img[...,ch]=sum(cf*cc for cf,cc in zip(coefs[ch],cols))
# центр образца закрыт ящиком: там — модель, гладко продолжающаяся к центру (fit2), с плавным переходом
c2=np.load('fit2.npy'); s2=(r/100)**2; cols2=[np.ones_like(r),s2,g,g*s2]
tb=np.clip((r-62)/(88-62),0,1); tb=tb*tb*(3-2*tb)
for ch in range(3):
    inner_c=sum(cf*cc for cf,cc in zip(c2[ch],cols2))
    img[...,ch]=img[...,ch]*tb+inner_c*(1-tb)
img[...,3]=255
# кольцо по замерам образца: тонкая тень у ободка, белый ободок с r=118.4, край прозрачности r=125.0
px256=1.0/k
rc=np.hypot(x-CC,y-CC)
img[...,:3]*=(1-0.13*np.exp(-((rc-116.9)/0.9)**2))[...,None]
wcov=np.clip((rc-RW)/px256+0.5,0,1)[...,None]
img[...,:3]=img[...,:3]*(1-wcov)+255*wcov
img[...,3]=255*np.clip((RA-rc)/px256+0.5,0,1)
bg=img.copy()
# ---- моток провода 48×48 ----
def Hx(*h): return [tuple(int(s[i:i+2],16) for i in (1,3,5)) for s in h]
RED=Hx('#26050a','#470b14','#6e1219','#9a1a1f','#c2241f','#e03a26','#f5603a','#ff8f5e','#ffd2a6')
COP=Hx('#4a1f10','#7a3519','#a84a26','#d26a3b','#f08f5c','#fbb995','#ffe2cc')
N=48; tex=np.zeros((N,N,4))
def put(x,y,c):
    if 0<=x<N and 0<=y<N: tex[y,x,:3]=c; tex[y,x,3]=255
def ring_draw(cx,cy,ax,ay,inner,shift):
    for yy_ in range(N):
        for xx_ in range(N):
            u=(xx_+0.5-cx)/ax; v=(yy_+0.5-cy)/ay; rr=math.hypot(u,v)
            if inner<=rr<=1.0:
                tt=(rr-inner)/(1-inner); ru,rv=(u/rr,v/rr)
                n2x,n2y=(2*tt-1)*ru,(2*tt-1)*rv; nz=math.sqrt(max(0,1-(n2x*n2x+n2y*n2y)))
                d=0.55*nz-0.5*n2x-0.7*n2y
                lvl=1.6+d*8.0+shift
                if tt>0.9 or tt<0.07: lvl=min(lvl,1.2)
                # блик изоляции
                if 0.32<tt<0.45 and v<-0.1 and u<0.3: lvl+=1.2
                put(xx_,yy_,RED[max(0,min(8,int(round(lvl))))])
# внутренность мотка (видна в отверстии и между витками): тёмная
RINGS=((30.0,-0.8),(24.0,-0.35),(18.0,0.2))
for yy_ in range(N):
    for xx_ in range(N):
        for cy,_ in RINGS:
            u=(xx_+0.5-23.5)/20.5; v=(yy_+0.5-cy)/10.2
            if math.hypot(u,v)<0.97:
                put(xx_,yy_,RED[1] if v<0.1 else RED[2]); break
for cy,sh in RINGS:
    ring_draw(23.5,cy,20.5,10.2,0.5,sh)
# хвост: трубка от правого нижнего края мотка вниз-вправо, медный кончик
def tube(pts,rad,ramp,base):
    for yy_ in range(N):
        for xx_ in range(N):
            best=9e9; vx=vy=0
            for (ax_,ay_),(bx_,by_) in zip(pts[:-1],pts[1:]):
                ex,ey=bx_-ax_,by_-ay_; l2=ex*ex+ey*ey
                tt=max(0,min(1,((xx_+0.5-ax_)*ex+(yy_+0.5-ay_)*ey)/l2))
                qx=xx_+0.5-(ax_+tt*ex); qy=yy_+0.5-(ay_+tt*ey); dd=qx*qx+qy*qy
                if dd<best: best,vx,vy=dd,qx,qy
            dist=math.sqrt(best)
            if dist<=rad:
                nx,ny=vx/rad,vy/rad; nz=math.sqrt(max(0,1-nx*nx-ny*ny))
                d=0.55*nz-0.5*nx-0.7*ny; lvl=base+d*(len(ramp)-3)
                if dist>rad*0.82: lvl=min(lvl,1.2)
                put(xx_,yy_,ramp[max(0,min(len(ramp)-1,int(round(lvl))))])
tail=[(41.0,33.0),(42.2,36.5),(42.0,39.5),(43.2,42.0)]
tube(tail,2.6,RED,2.4)
tube([(43.2,42.0),(45.2,45.6)],1.7,COP,1.6)
# контур: тёмный тон только по внешнему силуэту (заливка снаружи)
a=tex[...,3]>0
outside=np.zeros_like(a); stack=[(0,0)]
while stack:
    cx_,cy_=stack.pop()
    if 0<=cx_<N and 0<=cy_<N and not outside[cy_,cx_] and not a[cy_,cx_]:
        outside[cy_,cx_]=True; stack+= [(cx_+1,cy_),(cx_-1,cy_),(cx_,cy_+1),(cx_,cy_-1)]
edge=np.zeros_like(a)
for dx,dy in ((1,0),(-1,0),(0,1),(0,-1)):
    edge|=np.roll(np.roll(a,dy,0),dx,1)
edge&=outside
tex[edge,:3]=(26,4,6); tex[edge,3]=255
texim=Image.fromarray(tex.astype(np.uint8),'RGBA')
texim.save('coil48.png')
scale=7
big=texim.resize((N*scale,N*scale),Image.NEAREST)
canvas=Image.fromarray(np.clip(bg,0,255).astype(np.uint8),'RGBA')
# мягкая тень под мотком (как будто лежит над фоном)
from PIL import ImageFilter
sh=Image.new('RGBA',(S,S),(0,0,0,0)); m=big.split()[3]
shadow=Image.new('RGBA',big.size,(10,30,60,110)); shadow.putalpha(m.point(lambda v: 90 if v else 0))
sh.paste(shadow,((S-big.width)//2+10,(S-big.height)//2+16),shadow); sh=sh.filter(ImageFilter.GaussianBlur(10))
canvas.alpha_composite(sh)
canvas.alpha_composite(big,((S-big.width)//2,(S-big.height)//2-4))
canvas.save('wiremod_icon.png')
# проверка фона: сравнение с образцом в 256 вне ящика
b256=Image.fromarray(np.clip(bg,0,255).astype(np.uint8),'RGBA').resize((256,256),Image.LANCZOS)
d=np.abs(np.asarray(b256).astype(float)-samp)
crate=(xx>52)&(xx<203)&(yy>45)&(yy<212)
print('mean abs diff outside crate:', d[~crate][:, :3].mean().round(2), 'alpha', d[~crate][:,3].mean().round(2))
