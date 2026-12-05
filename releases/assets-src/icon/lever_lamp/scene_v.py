import json, copy
from mrender import *
add_root('icon','assets/icon')
add_root('minecraft','../van/assets/minecraft')
ALL=['north','south','east','west','up','down']
FULL={d:[0,0,16,16] for d in ALL}
LEVER=json.load(open('../van/assets/minecraft/models/block/lever.json'))
def cube(f,t,tex,uvs=None,rot=None):
    e={'from':f,'to':t,'faces':{d:{'texture':tex} for d in ALL}}
    if uvs:
        for d,uv in uvs.items(): e['faces'][d]['uv']=uv
    if rot: e['rotation']=rot
    return e
def model(ax=12,az=12,bx=-12,bz=-12,lever_angle=45):
    E=[]
    E.append(cube([ax,0,az],[ax+16,16,az+16],'minecraft:block/stone',FULL))
    tex={'#base':'minecraft:block/cobblestone','#lever':'minecraft:block/lever'}
    for e in LEVER['elements']:
        e=copy.deepcopy(e)
        e['from']=[e['from'][0]+ax,e['from'][1]+16,e['from'][2]+az]
        e['to']=[e['to'][0]+ax,e['to'][1]+16,e['to'][2]+az]
        if 'rotation' in e:
            o=e['rotation']['origin']; e['rotation']['origin']=[o[0]+ax,o[1]+16,o[2]+az]; e['rotation']['angle']=lever_angle
        for f in e['faces'].values(): f['texture']=tex[f['texture']]; f.pop('cullface',None)
        E.append(e)
    E.append(cube([bx,0,bz],[bx+16,16,bz+16],'minecraft:block/redstone_lamp_on',FULL))
    return {'elements':E}
