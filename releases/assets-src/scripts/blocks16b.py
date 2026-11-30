from PIL import Image
from blocks16 import H, WOOD, BRASS, CREAM, RED, METAL, P, img
# ---------- клавиши: 4 ряда по 6 крупных колпачков на 24 пикселях (uv 2..14) ----------
def keys(pressed=()):
    im=img(32)
    for y in range(32):
        for x in range(32):
            P(im,x,y,WOOD[1] if y%8==7 else (WOOD[3] if y%8==0 else WOOD[2]))
    for r in range(4):
        y0=r*8+1
        for k in range(5):
            x0=4+k*5
            red=(r,k) in pressed
            cap=RED if red else None
            for dx in range(5):
                for dy in range(6):
                    if dx==4 or dy==5: P(im,x0+dx,y0+dy,WOOD[0]); continue
                    if dy==0 or dx==0: c=BRASS[6] if dy==0 else BRASS[5]
                    elif dy==4 or dx==3: c=BRASS[2] if dy==4 else BRASS[3]
                    else:
                        if red: c=RED[3] if (dx,dy)==(1,1) else RED[2]
                        else: c=CREAM[6] if (dx,dy)==(1,1) else (CREAM[5] if dy==1 else CREAM[3])
                    P(im,x0+dx,y0+dy,c)
    return im
keys().save('outb/typewriter_keys.png')
keys({(0,1),(1,3),(2,2),(3,4)}).save('outb/typewriter_keys_powered.png')
# ---------- геймпад: светлый металл, тёмный контур, яркие кнопки ----------
G=H('#1e1e1f','#3b3b3c','#5c6060','#7d8282','#9aa09d','#bfc4c1')
shape=[
"................",
"................",
"...33......33...",
"..0444444444440.",
".045555555555540",
"0455444444444440",
"045aa4444444b440",
"04aaaa444..c4d40",
"045aa4444.e4f440",
"04444444444b4440",
"0444000444000440",
"044.0gg444gg0.40",
"00..0gg444gg0..0",
"....0000000000..",
"................",
"................",
]
cmap={'0':G[0],'1':G[1],'2':G[2],'3':G[2],'4':G[3],'5':G[4],'a':G[1],
      'b':(227,187,46),'c':(217,57,42),'d':(52,156,67),'e':(63,104,214),'f':BRASS[5],'g':G[1]}
im=img(16)
for y,row in enumerate(shape):
    for x,ch in enumerate(row):
        if ch!='.': P(im,x,y,cmap[ch])
for (x,y,c) in [(12,6,(255,243,168)),(11,7,(255,150,130)),(13,7,(130,220,130)),(10,8,(140,170,245)),(5,11,G[3]),(10,11,G[3]),(4,6,G[2])]:
    P(im,x,y,c)
im.save('outb/gamepad_receiver_pad.png')
