import random, math
from PIL import Image
random.seed(11)
def H(h): return tuple(int(h[i:i+2],16) for i in (1,3,5))
def save(px,f):
    im=Image.new('RGBA',(16,16))
    for y in range(16):
        for x in range(16): im.putpixel((x,y),px[y][x]+(255,))
    im.save('assets/icon/textures/block/'+f+'.png')
# камень: серый, мягкие пятна и тёмные вкрапления
ST=[H(c) for c in ('#5b5b5e','#6a6a6d','#77777a','#838386','#8f8f92','#9c9c9f')]
px=[[None]*16 for _ in range(16)]
for y in range(16):
    for x in range(16):
        v=2.6+math.sin(x*0.9+y*0.4)*0.6+math.cos(y*1.3-x*0.5)*0.5+random.uniform(-0.7,0.7)
        px[y][x]=ST[max(0,min(5,int(round(v))))]
for _ in range(9):
    x,y=random.randrange(16),random.randrange(16); px[y][x]=ST[0]
    if x+1<16: px[y][x+1]=ST[1]
save(px,'stone')
# булыжник: камни с тёмными швами
CB=[H(c) for c in ('#3c3c3f','#56565a','#6e6e72','#87878b','#a2a2a6')]
px=[[CB[0]]*16 for _ in range(16)]
stones=[(0,0,6,5),(6,0,10,4),(10,0,16,5),(0,5,4,10),(4,4,11,9),(11,5,16,10),(0,10,7,16),(7,9,12,16),(12,10,16,16)]
for (x0,y0,x1,y1) in stones:
    for y in range(y0,y1):
        for x in range(x0,x1):
            if x in (x0,) or y in (y0,): px[y][x]=CB[0] if (x==x0 and y==y0) else CB[1]
            else:
                v=3 if (x-x0+y-y0)<3 else 2
                if x==x1-1 or y==y1-1: v=1
                px[y][x]=CB[v]
save(px,'cobble')
# деревянная ручка рычага
WD=[H(c) for c in ('#3a250f','#5a3b1b','#7a5229','#9a6d38','#b88b4f')]
px=[[WD[2] if x%4 in (1,2) else (WD[3] if x%4==0 else WD[1]) for x in range(16)] for y in range(16)]
save(px,'stick')
# горящая лампа: тёмная рамка, светящиеся «нити» ромбом
LF=[H(c) for c in ('#3b2410','#6a3f17','#9c5d1f','#d9892c','#f4b54a','#ffd97a','#fff3c4')]
px=[[None]*16 for _ in range(16)]
for y in range(16):
    for x in range(16):
        if x in (0,15) or y in (0,15): px[y][x]=LF[1]; continue
        if x in (1,14) or y in (1,14): px[y][x]=LF[2]; continue
        cx,cy=x-7.5,y-7.5
        d=abs(abs(cx)+abs(cy)-4.5)
        if d<0.8: v=6
        elif d<1.8: v=5
        else: v=3 if (x+y)%2 else 4
        if abs(cx)<1 and abs(cy)<1: v=6
        px[y][x]=LF[v]
save(px,'lamp_on')
# разъёмы: медный (источник) и синий (цель)
save([[H('#d27a3c') if (x+y)%3 else H('#f0a060') for x in range(16)] for y in range(16)],'plug_src')
save([[H('#3f6fd8') if (x+y)%3 else H('#7aa2f0') for x in range(16)] for y in range(16)],'plug_dst')
