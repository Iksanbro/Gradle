import math, random, numpy as np
from PIL import Image
from kit import *
random.seed(5)
N=32
def lit(x,y,k=0.35):
    """Свет сверху-слева: +k у верхнего левого угла, -k у нижнего правого."""
    return k*(0.5-(x+y)/(2*(N-1)))*2

def casing(frame, center, name, rivets=True):
    c=Canvas()
    for y in range(N):
        for x in range(N):
            e=min(x,y,N-1-x,N-1-y)
            if e==0: c.put(x,y,frame,0.0); continue
            if e<=4:
                # рамка: фаска — верх/лево светлее, низ/право темнее
                bevel=0.0
                if e==1: bevel=0.18 if (x<=y and x+y<N) or (y<=x and x+y<N) else -0.22
                if e==4: bevel=-0.18 if (x<=y and x+y<N) or (y<=x and x+y<N) else 0.12
                c.put(x,y,frame,0.62+lit(x,y,0.28)+bevel)
            else:
                # центр: доски, тень от рамки сверху и слева
                plank=(x-5)//5
                v=0.55+lit(x,y,0.25)+(0.06 if plank%2 else -0.04)
                if (x-5)%5==4: v-=0.3                 # шов между досками
                if y==5 or x==5: v-=0.35              # тень под рамкой
                elif y==6 or x==6: v-=0.15
                if random.random()<0.12: v+=random.choice((-0.12,0.1))
                c.put(x,y,center,v)
    if rivets:
        for (rx,ry) in ((2,2),(N-3,2),(2,N-3),(N-3,N-3)):
            c.put(rx,ry,frame,1.0); c.put(rx+1,ry+1,frame,0.2); c.put(rx+1,ry,frame,0.55); c.put(rx,ry+1,frame,0.55)
    c.image().save(f'out/{name}.png')

casing('brass','wood','typewriter_body')
casing('andesite','wood','gamepad_receiver_casing')

# --- клавиши ---
def keys(name, pressed=()):
    c=Canvas()
    for y in range(N):
        for x in range(N): c.put(x,y,'steel',0.32+lit(x,y,0.15))
    rows=[(1,0),(9,2),(17,1),(25,3)]
    for ri,(y0,off) in enumerate(rows):
        for ci in range(7):
            x0=off+ci*4+ (1 if ri%2 else 0)
            if x0+3>N-1: continue
            down=(ri,ci) in pressed
            mat='red' if down else 'cream'
            dy=1 if down else 0
            for yy in range(3):
                for xx in range(3):
                    v=0.62+(0.22 if yy==0 else 0)+(0.1 if xx==0 else 0)-(0.18 if yy==2 else 0)
                    c.put(x0+xx,y0+yy+dy+1,mat,v)
            # тень клавиши
            for xx in range(3): c.put(x0+xx,y0+4+dy,'steel',0.05)
            c.put(x0+3,y0+2+dy,'steel',0.1); c.put(x0+3,y0+3+dy,'steel',0.05)
    # пробел в нижнем ряду
    c.image().save(f'out/{name}.png')
keys('typewriter_keys')
keys('typewriter_keys_powered',{(0,2),(1,4),(2,1),(3,5)})

# --- бумага ---
c=Canvas()
for y in range(N):
    for x in range(N):
        v=0.8-0.25*(y/N)+(0.06 if x<2 else 0)-(0.12 if x>N-3 else 0)
        c.put(x,y,'paper',v)
for row in range(5,30,4):
    ln=random.randint(14,26)
    x=4
    while x<4+ln and x<N-3:
        w=random.randint(2,5)
        for xx in range(x,min(x+w,N-3)): c.color(xx,row,(70,68,80))
        x+=w+1
c.image().save('out/typewriter_paper.png')

# --- валик: горизонтальный цилиндр ---
c=Canvas()
for y in range(N):
    t=(y%16)/15.0
    prof=math.sin(t*math.pi)
    v=0.08+0.62*prof+(0.25 if 0.3<t<0.42 else 0)
    for x in range(N): c.put(x,y,'rubber',v+(0.04 if x%8==0 else 0))
c.image().save('out/typewriter_roller.png')

# --- лампа ---
def lamp(name,mat,on):
    c=Canvas()
    for y in range(N):
        for x in range(N):
            r=math.hypot(x-15.5,y-15.5)/16
            if r>0.92: c.put(x,y,'brass',0.35+lit(x,y,0.2)); continue
            if r>0.8: c.put(x,y,'brass',0.75+lit(x,y,0.25)); continue
            v=(0.95-0.7*r) if on else (0.65-0.5*r)
            v+=lit(x,y,0.12)
            hl=math.hypot(x-11,y-10)
            if hl<3: v+=0.35
            c.put(x,y,mat,v)
    c.image().save(f'out/{name}.png')
lamp('typewriter_lamp','lampoff',False)
lamp('typewriter_lamp_on','lampon',True)

# --- геймпад (вид сверху) ---
c=Canvas()
for y in range(N):
    for x in range(N): c.put(x,y,'andesite',0.4+lit(x,y,0.15))
def body(x,y):
    # корпус с рукоятками: эллипс + два круга снизу
    e=((x-15.5)/13.5)**2+((y-14)/7.5)**2<1
    g=math.hypot(x-7,y-20)<5.5 or math.hypot(x-24,y-20)<5.5
    return e or g
for y in range(N):
    for x in range(N):
        if body(x,y):
            edge=not all(body(x+dx,y+dy) for dx,dy in ((1,0),(-1,0),(0,1),(0,-1)))
            v=0.45+lit(x,y,0.3)
            if edge: v=0.05
            c.put(x,y,'steel',v)
# курки (верхняя полоса 2..5 — на боковые грани модели)
for x in range(3,29):
    if 3<=x<=9 or 22<=x<=28:
        for y in range(2,5): c.put(x,y,'rubber',0.55-0.15*(y-2))
# крестовина
for (x,y) in [(6,12),(6,13),(6,14),(7,13),(5,13),(6,11),(6,15),(4,13),(8,13)]:
    c.put(x,y,'rubber',0.25 if (x,y)!=(6,13) else 0.45)
c.put(5,12,'rubber',0.6)
# ABXY
for (x,y,m) in [(25,10,'yellow'),(23,12,'blue'),(27,12,'red'),(25,14,'green')]:
    c.put(x,y,m,0.65); c.put(x+1,y,m,0.5); c.put(x,y+1,m,0.4); c.put(x+1,y+1,m,0.25)
    c.color(x,y,shade_ramp(m,0.95))
# стики
for (cx,cy) in [(11,18),(20,18)]:
    for y in range(cy-3,cy+3):
        for x in range(cx-3,cx+3):
            r=math.hypot(x+0.5-cx,y+0.5-cy)
            if r<3: c.put(x,y,'rubber',0.15 if r>2.2 else 0.45+(0.25 if (x<cx-1 and y<cy-1) else 0))
# латунная кнопка в центре
c.put(15,11,'brass',0.9); c.put(16,11,'brass',0.7); c.put(15,12,'brass',0.6); c.put(16,12,'brass',0.35)
c.image().save('out/gamepad_receiver_pad.png')

# --- антенна: стальной стержень с латунными кольцами (по столбцам) ---
c=Canvas()
for y in range(N):
    for x in range(N):
        t=(x%4)/3
        v=0.3+0.5*math.sin(t*math.pi)
        mat='brass' if y%8 in (0,1) else 'steel'
        c.put(x,y,mat,v+(0.15 if mat=='brass' else 0))
c.image().save('out/gamepad_receiver_antenna.png')

# --- текстура провода (окрашивается цветом провода в рендерере): серая, светлее в середине ---
im=Image.new('RGBA',(N,N)); px=im.load()
for y in range(N):
    for x in range(N):
        t=x/(N-1); prof=math.sin(t*math.pi)
        v=0.45+0.45*prof+(0.12 if 0.28<t<0.4 else 0)
        if y%8==7: v-=0.08                      # еле заметные кольца изоляции
        g=int(max(0,min(1,v))*255); px[x,y]=(g,g,g,255)
im.save('out/wire.png')
