from PIL import Image
def H(*h): return [tuple(int(x[i:i+2],16) for i in (1,3,5)) for x in h]
RED=H('#3d0c10','#5e1418','#7f1d1f','#a32a25','#c63b2c','#e2573a','#f68660','#ffbf9e')
COP={'a':H('#8a4129')[0],'b':H('#c15a36')[0],'c':H('#fc9982')[0],'d':H('#e77c56')[0]}
ROPE=H('#2a1806','#45290c','#5f3a15','#71481a','#8b5c27','#9e6a30','#b88444','#cfa060')
def from_map(rows,f):
    im=Image.new('RGBA',(16,16),(0,0,0,0))
    for y,row in enumerate(rows):
        assert len(row)==16,(y,row,len(row))
        for x,ch in enumerate(row):
            if ch=='.': continue
            c=RED[int(ch)] if ch.isdigit() else COP[ch]
            im.putpixel((x,y),c+(255,))
    im.save(f)
wire=[
"................",
"................",
"...0000000000...",
".00566666666500.",
"0456522222225430",
"0563........3520",
"0563111111113420",
"0463355555533420",
"0356666666665310",
"0235444444443210",
"0234455555544320",
".02356666666532.",
"..023444444430..",
"...0000000034d0.",
"............0cb.",
".............ba.",
]
from_map(wire,'out16/signal_wire.png')
# --- кабель ---
im=Image.new('RGBA',(16,16),(0,0,0,0))
for y in range(16):
    for x in range(16):
        w=(x+y)-15; s=x-y
        if abs(w)<=3 and 1<=x<=14 and 1<=y<=14 and abs(s)<=12:
            if abs(w)==3:
                c=ROPE[6] if w<0 else ROPE[0]
            else:
                tw=(s+w)%4
                c=ROPE[[3,5,6,4][tw]] if w<1 else ROPE[[2,3,4,3][tw]]
                if w==2: c=ROPE[1]
            # витки провода поперёк верёвки
            if s%6 in (0,1) and abs(w)<=3:
                lv={-3:6,-2:6,-1:5,0:5,1:4,2:3,3:1}[w]
                if s%6==1: lv=max(1,lv-2)
                c=RED[lv]
            im.putpixel((x,y),c+(255,))
# подрезанные торцы верёвки (светлый срез)
for (x,y,c) in [(14,4,7),(13,3,6),(12,2,5),(14,3,5),(13,2,4)]:
    if im.getpixel((x,y))[3]: im.putpixel((x,y),ROPE[c]+(255,))
im.save('out16/signal_cable.png')
