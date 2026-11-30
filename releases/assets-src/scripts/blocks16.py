import math
from PIL import Image
def H(*h): return [tuple(int(x[i:i+2],16) for i in (1,3,5)) for x in h]
WOOD=H('#24170a','#301e0e','#3a2411','#442b15','#4f3218','#5a3c1e')
BRASS=H('#602f24','#76462d','#995a3d','#b57849','#d3a155','#fbcc68','#ffeb94','#fff9c7')
CREAM=H('#6f6a60','#9a958a','#c9c5b9','#dcd8cd','#ebe8df','#f6f4ee','#ffffff')
INK=H('#353438')[0]
RED=H('#5e1418','#a32a25','#e2573a','#f68660')
METAL=H('#1e1e1f','#282829','#353535','#464647','#5c6060','#7d8282','#a8acac')
def img(n): return Image.new('RGBA',(n,n),(0,0,0,0))
def P(im,x,y,c):
    if 0<=x<im.width and 0<=y<im.height: im.putpixel((x,y),c+(255,))

# ---------- клавиши (32×32): 4 ряда круглых колпачков на тёмном дереве ----------
def keys(pressed=()):
    im=img(32)
    for y in range(32):
        for x in range(32):
            P(im,x,y,WOOD[2] if (y%8) not in (0,7) else WOOD[1])
            if y%8==6: P(im,x,y,WOOD[3])
    for r in range(4):
        y0=r*8+1
        off=(r%2)*2
        for k in range(8):
            x0=off+k*4
            if x0+3>31: continue
            red=(r,k) in pressed
            # латунный ободок + колпачок 3×4, тень снизу
            rim=BRASS
            for dx in range(3):
                for dy in range(5):
                    if dy==4: P(im,x0+dx,y0+dy,WOOD[0]); continue
                    if dy==0: c=rim[6] if dx<2 else rim[5]
                    elif dy==3: c=rim[2]
                    elif dx==2: c=rim[3]
                    else:
                        if red: c=RED[3] if (dx,dy)==(0,1) else RED[2]
                        else: c=CREAM[6] if (dx,dy)==(0,1) else (CREAM[4] if dy==1 else CREAM[3])
                    P(im,x0+dx,y0+dy,c)
            P(im,x0+3,y0+1,WOOD[1]); P(im,x0+3,y0+2,WOOD[1]); P(im,x0+3,y0+3,WOOD[0])
    return im
keys().save('outb/typewriter_keys.png')
keys({(0,2),(1,5),(2,1),(3,4)}).save('outb/typewriter_keys_powered.png')

# ---------- бумага (16×16) ----------
im=img(16)
for y in range(16):
    for x in range(16):
        c=CREAM[5] if y>2 else CREAM[6]
        if x==0 or y==0: c=CREAM[6]
        if x==15: c=CREAM[3]
        if y==15: c=CREAM[2]
        if y in (1,2) and 0<x<15: c=CREAM[4]   # загиб у валика
        P(im,x,y,c)
import random; random.seed(4)
for row in (4,6,8,10,12):
    x=2; end=random.randint(9,13)
    while x<end:
        w=random.randint(1,3)
        for xx in range(x,min(x+w,end)): P(im,xx,row,INK)
        x+=w+1
im.save('outb/typewriter_paper.png')

# ---------- геймпад сверху (16×16) ----------
im=img(16)
shape=[
"................",
"................",
"..666......666..",   # курки (6 — металл светлый)
".54444444444445.",
"5433333333333334",
"5332222332222233",
"5322aa222222b222",
"532aaaa22..b2c22",   # крестовина a, кнопки b/c/d/e (раскраска ниже)
"5322aa222d2222e2",
"53322222222f2222",
".332..2222222..2",
"..33.22gg22gg2..",   # стики g
"..32.22gg22gg2..",
"...2..2222222...",
"................",
"................",
]
cmap={'6':METAL[5],'5':METAL[4],'4':METAL[3],'3':METAL[2],'2':METAL[1],
      'a':METAL[0],'b':(227,187,46),'c':(217,57,42),'d':(63,104,214),'e':(52,156,67),'f':BRASS[5],'g':METAL[0]}
for y,row in enumerate(shape):
    for x,ch in enumerate(row):
        if ch!='.': P(im,x,y,cmap[ch])
# блики на кнопках и стиках
for (x,y,c) in [(11,6,(255,243,168)),(13,7,(246,140,120)),(9,8,(130,160,240)),(14,8,(120,210,120)),(7,11,METAL[3]),(11,11,METAL[3]),(11,9,BRASS[7])]:
    P(im,x,y,c)
im.save('outb/gamepad_receiver_pad.png')
