from PIL import Image
import items16c as W   # та же карта мотка
def H(*h): return [tuple(int(x[i:i+2],16) for i in (1,3,5)) for x in h]
ROPE=H('#2a1806','#45290c','#5f3a15','#7b4f1e','#9e6a30','#b88444','#cfa060','#e6c287')
RED=W.RED
im=Image.new('RGBA',(16,16),(0,0,0,0))
for y,row in enumerate(W.wire):
    for x,ch in enumerate(row):
        if ch=='.': continue
        if ch.isdigit():
            v=int(ch); c=ROPE[v]
            # витки красного провода поверх верёвки: косые штрихи по светлым полосам
            if v>=3 and (x+y)%4==0: c=RED[min(7,v+1)]
            elif v>=3 and (x+y)%4==1: c=RED[max(1,v-2)]
        else: c=W.COP[ch]
        im.putpixel((x,y),c+(255,))
im.save('out16/signal_cable.png')
