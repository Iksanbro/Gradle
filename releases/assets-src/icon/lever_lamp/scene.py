import sys, json, math
sys.path.insert(0,'.')
from mrender import *
add_root('icon','assets/icon')
ALL=['north','south','east','west','up','down']
def cube(f,t,tex,uvs=None,rot=None):
    e={'from':f,'to':t,'faces':{d:{'texture':tex} for d in ALL}}
    if uvs:
        for d,uv in uvs.items(): e['faces'][d]['uv']=uv
    if rot: e['rotation']=rot
    return e
FULL={d:[0,0,16,16] for d in ALL}
def model(ax=-12,az=12,bx=12,bz=-12):
    E=[]
    def blk(ox,oz,tex): E.append(cube([ox,0,oz],[ox+16,16,oz+16],tex,FULL))
    blk(ax,az,'icon:block/stone')
    # рычаг сверху: плита из булыжника и ручка, наклонённая (включён)
    E.append(cube([ax+4,16,az+3],[ax+12,19.5,az+13],'icon:block/cobble',{d:[3,3,13,13] if d in('up','down') else [3,12,13,16] for d in ALL}))
    E.append(cube([ax+6.5,18,az+6.5],[ax+9.5,31,az+9.5],'icon:block/stick',{d:[6,2,9,15] for d in ALL},{'angle':-38,'axis':'x','origin':[ax+8,19,az+8]}))
    blk(bx,bz,'icon:block/lamp_on')
    return {'elements':E}
if __name__=='__main__':
    from PIL import Image
    ims=[]
    for m in (model(),model(-12,-12,12,12)):
        ims.append(render([(m,0)],size=400,yaw=225,zoom=0.55))
    o=Image.new('RGBA',(800,400),(70,70,78,255))
    for i,im in enumerate(ims): o.alpha_composite(im,(i*400,0))
    o.save('test.png')
