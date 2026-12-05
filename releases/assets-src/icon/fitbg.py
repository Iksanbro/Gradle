import numpy as np
from PIL import Image
im=np.asarray(Image.open('sample.png').convert('RGB')).astype(float)
H,W=im.shape[:2]; c=127.5
yy,xx=np.mgrid[0:H,0:W].astype(float); r=np.hypot(xx-c,yy-c)
Rc,Gc,Bc=im[...,0],im[...,1],im[...,2]
mask=(r<115)&(Bc>140)&(Bc-Rc>60)&(Gc>Rc+30)
# исключить ящик: прямоугольник с запасом
crate=(xx>52)&(xx<203)&(yy>45)&(yy<212)
mask&=~crate
def dline(v,c0,step): return np.abs(((v-c0)/step+0.5)%1-0.5)*step
best=None
for c0 in (127.5,128.0):
  for step in np.arange(61.5,63.6,0.25):
    for sig in np.arange(2.0,6.1,0.25):
        gx=np.exp(-dline(xx,c0,step)**2/(2*sig*sig)); gy=np.exp(-dline(yy,c0,step)**2/(2*sig*sig))
        g=np.maximum(gx,gy); g2=gx+gy
        for name,gg in (('max',g),('sum',g2)):
            # базис: 1, r, r^2, r^3, r^4 ; + amp*gg + amp2*gg*r
            cols=[np.ones_like(r),r/100,(r/100)**2,(r/100)**3,(r/100)**4,gg,gg*r/100]
            A=np.stack([cc[mask] for cc in cols],1)
            err=0; coefs=[]
            for ch in (Rc,Gc,Bc):
                x,res,_,_=np.linalg.lstsq(A,ch[mask],rcond=None); coefs.append(x)
                err+=((A@x-ch[mask])**2).mean()
            if best is None or err<best[0]: best=(err,c0,step,sig,name,coefs)
err,c0,step,sig,name,coefs=best
print('rmse per ch %.2f'%np.sqrt(err/3), c0,step,sig,name)
np.save('fit.npy',np.array([c0,step,sig,1.0 if name=='max' else 0.0]+[v for x in coefs for v in x]))
