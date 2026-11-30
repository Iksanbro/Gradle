import json
ALL=['north','south','east','west','up','down']
def box(f,t,faces,name=None,rot=None):
    e={'from':f,'to':t,'faces':faces}
    if name: e['name']=name
    if rot: e['rotation']=rot
    return e
def fc(tex,uv=None,rotation=None,cull=None):
    d={'texture':tex}
    if uv: d['uv']=uv
    if rotation: d['rotation']=rotation
    if cull: d['cullface']=cull
    return d
# ---------------- машинка (фронт = север, z=0) ----------------
E=[]
# основание: латунный корпус (тёмное дерево с латунной рамкой), низкое
E.append(box([1,0,1],[15,2,15],{
  'north':fc('#casing',[1,0,15,2]),'south':fc('#casing',[1,0,15,2]),'east':fc('#casing',[1,0,15,2]),'west':fc('#casing',[1,0,15,2]),
  'up':fc('#casing',[1,1,15,15]),'down':fc('#casing',cull='down')},'base'))
# три ступени клавиш
for i,(z0,z1,h) in enumerate([(2,4.5,3),(4.5,6.5,4),(6.5,8.5,5)]):
    E.append(box([2,2,z0],[14,h,z1],{
      'up':fc('#keys',[2,i*4,14,i*4+3.5]),
      'north':fc('#casing',[3,6,15,6+h-2]),'east':fc('#casing',[6,6,6+z1-z0,6+h-2]),'west':fc('#casing',[6,6,6+z1-z0,6+h-2])},f'keys{i}'))
# корпус каретки сзади
E.append(box([1,2,8.5],[15,7,14],{
  'north':fc('#casing',[1,0,15,5]),'south':fc('#casing',[1,0,15,5]),'east':fc('#casing',[0,0,5.5,5]),'west':fc('#casing',[0,0,5.5,5]),
  'up':fc('#casing',[1,2,15,7.5])},'body'))
# латунные рейки по бокам (как у машинок Aeronautics)
for x0 in (1,14):
    E.append(box([x0,2,2],[x0+1,4,8.5],{f:fc('#brass',[4,4,6,8]) for f in ['north','east','west','up']},'rail'))
# валик (резина ремня) с латунными заглушками
E.append(box([1.5,7,10],[14.5,10,13],{
  'north':fc('#belt',[0,0,13,3]),'south':fc('#belt',[0,3,13,6]),'up':fc('#belt',[0,6,13,9]),'down':fc('#belt',[0,9,13,12])},'roller'))
for x0 in (0,14.5):
    E.append(box([x0,7.5,10.5],[x0+1.5,9.5,12.5],{f:fc('#brass',[6,6,8,8]) for f in ALL},'knob'))
# бумага, немного откинута назад
E.append(box([3,9,11],[13,15,11.5],{'north':fc('#paper',[0,0,16,16]),'south':fc('#paper',[0,0,16,16]),
  'up':fc('#paper',[0,0,16,1]),'east':fc('#paper',[0,0,1,16]),'west':fc('#paper',[0,0,1,16])},'paper',
  {'angle':-22.5,'axis':'x','origin':[8,9,11]}))
# антенна (как у редстоун-линка Create) — сзади слева
E.append(box([13,7,14],[16,15,15],{'north':fc('#antenna',[0,2,3,10]),'south':fc('#antenna',[0,2,3,10])},'antX'))
E.append(box([14,7,13],[15,15,16],{'east':fc('#antenna',[0,2,3,10]),'west':fc('#antenna',[0,2,3,10])},'antZ'))
E.append(box([14,14,14],[15,15,15],{'up':fc('#antenna',[1,1,2,2])},'antTop'))
tw={'parent':'block/block','render_type':'minecraft:cutout','textures':{'particle':'create:block/brass_casing','casing':'create:block/brass_casing','brass':'create:block/brass_block',
    'belt':'create:block/belt','antenna':'create:block/redstone_antenna','keys':'wiremod:block/typewriter_keys','paper':'wiremod:block/typewriter_paper'},'elements':E}
json.dump(tw,open('assets/wiremod/models/block/typewriter.json','w'),indent=1)
json.dump({'parent':'wiremod:block/typewriter','textures':{'antenna':'create:block/redstone_antenna_powered','keys':'wiremod:block/typewriter_keys_powered'}},
          open('assets/wiremod/models/block/typewriter_powered.json','w'),indent=1)

# ---------------- приёмник геймпада (свой «хаб») ----------------
E=[]
E.append(box([1,0,2],[15,3,14],{
  'north':fc('#casing',[1,0,15,3]),'south':fc('#casing',[1,0,15,3]),'east':fc('#casing',[2,0,14,3]),'west':fc('#casing',[2,0,14,3]),
  'up':fc('#casing',[1,2,15,14]),'down':fc('#casing',cull='down')},'base'))
# латунная подставка под геймпад
E.append(box([2.5,3,3.5],[13.5,3.5,12.5],{f:fc('#brass',[2.5,3.5,13.5,12.5] if f in('up','down') else [2,2,13,2.5]) for f in ALL},'plate'))
# геймпад
E.append(box([3,3.5,4.5],[13,5,11.5],{
  'up':fc('#pad',[1.5,2.5,14.5,12.5],rotation=180),
  'north':fc('#metal',[3,5,13,6.5]),'south':fc('#metal',[3,5,13,6.5]),'east':fc('#metal',[4,5,11,6.5]),'west':fc('#metal',[4,5,11,6.5])},'pad'))
# антенна с тарелкой, как у приёмника редстоун-линка Create
E.append(box([11,3,12],[14,13,13],{'north':fc('#antenna',[0,0,3,10]),'south':fc('#antenna',[0,0,3,10])},'antX'))
E.append(box([12,3,11],[13,13,14],{'east':fc('#antenna',[0,0,3,10]),'west':fc('#antenna',[0,0,3,10])},'antZ'))
E.append(box([12,11,12],[13,12,13],{'up':fc('#antenna',[1,1,2,2])},'antTop'))
E.append(box([10,9,10],[15,9,15],{'up':fc('#antenna',[4,0,9,5]),'down':fc('#antenna',[4,0,9,5])},'dish'))
gr={'parent':'block/block','render_type':'minecraft:cutout','textures':{'particle':'create:block/andesite_casing','casing':'create:block/andesite_casing','brass':'create:block/brass_block',
    'metal':'create:block/dark_metal_block','antenna':'create:block/redstone_antenna','pad':'wiremod:block/gamepad_receiver_pad'},'elements':E}
json.dump(gr,open('assets/wiremod/models/block/gamepad_receiver.json','w'),indent=1)
json.dump({'parent':'wiremod:block/gamepad_receiver','textures':{'antenna':'create:block/redstone_antenna_powered'}},
          open('assets/wiremod/models/block/gamepad_receiver_powered.json','w'),indent=1)
