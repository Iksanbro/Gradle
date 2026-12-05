import numpy as np
from PIL import Image
im=np.asarray(Image.open('sample.png').convert('RGB')).astype(float)
H,W=im.shape[:2]
yy,xx=np.mgrid[0:H,0:W].astype(float); r=np.hypot(xx-127.5,yy-127.5)
Rc,Gc,Bc=im[...,0],im[...,1],im[...,2]
mask=(r<115)&(Bc>140)&(Bc-Rc>60)&(Gc>Rc+30)
crate=(xx>52)&(xx<203)&(yy>45)&(yy<212); mask&=~crate
c0,step,sig=127.5,62.0,3.25
def dline(v): return np.abs(((v-c0)/step+0.5)%1-0.5)*step
g=np.maximum(np.exp(-dline(xx)**2/(2*sig*sig)),np.exp(-dline(yy)**2/(2*sig*sig)))
s=(r/100)**2
cols=[np.ones_like(r),s,g,g*s]
A=np.stack([c[mask] for c in cols],1)
coefs=[]; err=0
for ch in (Rc,Gc,Bc):
    x,*_=np.linalg.lstsq(A,ch[mask],rcond=None); coefs.append(x); err+=((A@x-ch[mask])**2).mean()
print('rmse %.2f'%np.sqrt(err/3)); print(np.round(coefs,2))
# в формате icon.py: 7 коэффициентов на канал, базис [1,r,r^2,r^3,r^4,g,g*r] — переводим s=(r/100)^2 -> r^2 член, g*s нет в базисе, поэтому сохраняем отдельный файл
np.save('fit2.npy',np.array(coefs))
