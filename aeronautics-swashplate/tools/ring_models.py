"""Writes the ring block models (casing on one end, sleeve, open end with the ring) and their blockstates."""
import json, os, sys
# Run from the project folder: python3 tools/ring_models.py src/main/resources/assets/aeroswashplate
A = sys.argv[1]  # assets/aeroswashplate

def box(frm, to, tex_side, tex_up, tex_down, cull_up=None, cull_down=None, uv_side=None):
    y0, y1 = frm[1], to[1]
    side_uv = uv_side or [frm[0], 16 - y1, to[0], 16 - y0]
    faces = {}
    for f in ['north', 'south', 'west', 'east']:
        face = {'uv': side_uv, 'texture': tex_side}
        if frm[0] == 0 and to[0] == 16:
            face['cullface'] = f
        faces[f] = face
    up = {'uv': [frm[0], frm[2], to[0], to[2]], 'texture': tex_up}
    if cull_up:
        up['cullface'] = cull_up
    down = {'uv': [frm[0], frm[2], to[0], to[2]], 'texture': tex_down}
    if cull_down:
        down['cullface'] = cull_down
    faces['up'] = up
    faces['down'] = down
    return {'from': frm, 'to': to, 'faces': faces}

def body(textures, elements):
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout_mipped', 'textures': textures, 'elements': elements}

def write(path, data):
    with open(os.path.join(A, path), 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')

# the tilt ring: casing at the bottom (away from the rotor), the sleeve up to the top, where its ring meets the thrust ring
tilt = body({'casing': 'create:block/brass_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/brass_block',
             'particle': 'create:block/brass_casing'}, [
    box([0, 0, 0], [16, 6, 16], '#casing', '#casing', '#opening', cull_down='down', uv_side=[0, 10, 16, 16]),
    box([5.5, 6, 5.5], [10.5, 16, 10.5], '#sleeve', '#sleeve', '#sleeve', cull_up='up'),
])
write('models/block/swashplate/body.json', tilt)

# the thrust ring: casing at the top (towards the rotor), the sleeve down to the bottom, where its ring rides on the tilt ring
thrust = body({'casing': 'create:block/copper_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/industrial_iron_block',
               'particle': 'create:block/copper_casing'}, [
    box([0, 10, 0], [16, 16, 16], '#casing', '#opening', '#casing', cull_up='up', uv_side=[0, 0, 16, 6]),
    box([5.5, 0, 5.5], [10.5, 10, 10.5], '#sleeve', '#sleeve', '#sleeve', cull_down='down'),
])
write('models/block/swashplate_upper_ring/body.json', thrust)

# the repeater: thin caps on both ends, its two rings between them
repeater = body({'casing': 'create:block/railway_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/industrial_iron_block',
                 'particle': 'create:block/railway_casing'}, [
    box([0, 0, 0], [16, 3, 16], '#casing', '#casing', '#opening', cull_down='down', uv_side=[0, 13, 16, 16]),
    box([0, 13, 0], [16, 16, 16], '#casing', '#opening', '#casing', cull_up='up', uv_side=[0, 0, 16, 3]),
    box([5.5, 3, 5.5], [10.5, 13, 10.5], '#sleeve', '#sleeve', '#sleeve'),
])
write('models/block/swashplate_repeater_ring/body.json', repeater)

# item rings: where the turning ring sits
def ring_item(textures, y0, ball_y0):
    y1, by1 = y0 + 2.5, ball_y0 + 1.5
    def el(frm, to, tex):
        return {'from': frm, 'to': to, 'faces': {f: {'uv': [0, 0, 16, 16], 'texture': tex} for f in ['north', 'south', 'west', 'east', 'up', 'down']}}
    return {'parent': 'block/block', 'textures': textures, 'elements': [
        el([-1.5, y0, -1.5], [17.5, y1, 2.5], '#ring'), el([-1.5, y0, 13.5], [17.5, y1, 17.5], '#ring'),
        el([-1.5, y0, 2.5], [2.5, y1, 13.5], '#ring'), el([13.5, y0, 2.5], [17.5, y1, 13.5], '#ring'),
        el([-2.5, ball_y0, 7], [-1.5, by1, 9], '#ball'), el([17.5, ball_y0, 7], [18.5, by1, 9], '#ball')]}

write('models/block/swashplate/plate_item.json', ring_item({'ring': 'create:block/brass_block', 'ball': 'create:block/industrial_iron_block',
                                                           'particle': 'create:block/brass_block'}, 12.5, 13))
write('models/block/swashplate_upper_ring/ring_item.json', ring_item({'ring': 'create:block/industrial_iron_block', 'ball': 'create:block/brass_block',
                                                                     'particle': 'create:block/industrial_iron_block'}, 1, 1.5))
write('models/block/swashplate_repeater_ring/lower_item.json', ring_item({'ring': 'create:block/brass_block', 'ball': 'create:block/industrial_iron_block',
                                                                         'particle': 'create:block/brass_block'}, 5, 5.5))
write('models/block/swashplate_repeater_ring/upper_item.json', ring_item({'ring': 'create:block/industrial_iron_block', 'ball': 'create:block/brass_block',
                                                                         'particle': 'create:block/industrial_iron_block'}, 8.5, 9))
write('models/item/swashplate_repeater_ring.json', {
    'parent': 'block/block', 'loader': 'neoforge:composite',
    'children': {'body': {'parent': 'aeroswashplate:block/swashplate_repeater_ring/body'},
                 'lower': {'parent': 'aeroswashplate:block/swashplate_repeater_ring/lower_item'},
                 'upper': {'parent': 'aeroswashplate:block/swashplate_repeater_ring/upper_item'}},
    'item_render_order': ['body', 'lower', 'upper']})

# blockstates: the model's top (+Y) points to the rotor side
ROT = {('y', 'false'): {}, ('y', 'true'): {'x': 180},
       ('x', 'false'): {'x': 90, 'y': 90}, ('x', 'true'): {'x': 90, 'y': 270},
       ('z', 'false'): {'x': 90, 'y': 180}, ('z', 'true'): {'x': 90}}
for block, model in [('swashplate', 'swashplate/body'), ('swashplate_upper_ring', 'swashplate_upper_ring/body'),
                     ('swashplate_repeater_ring', 'swashplate_repeater_ring/body')]:
    variants = {}
    for (axis, inv), rot in ROT.items():
        v = {'model': 'aeroswashplate:block/' + model}
        v.update(rot)
        variants['axis=%s,inverted=%s' % (axis, inv)] = v
    write('blockstates/%s.json' % block, {'variants': variants})
print('ok')
