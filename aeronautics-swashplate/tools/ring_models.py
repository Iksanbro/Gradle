"""Writes the ring block models (casing on one end, sleeve, open end with the ring) and their blockstates."""
import json, os, sys
from boxes import body, box, quad
from orient import side_of_turn, variant
# Run from the project folder: python3 tools/ring_models.py src/main/resources/assets/aeroswashplate
A = sys.argv[1]  # assets/aeroswashplate

def write(path, data):
    with open(os.path.join(A, path), 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')

# the signs of the inputs: a brass plate with a "+" or a "-" in the dark red of Create's threshold switch (the renderer
# draws it lit up by the signal)
PLATE = 0.25
SIGN = 0.35

def sign(side, plus, along, across, height):
    """A plate with its sign in the middle of (along, across)."""
    h = height / 2
    out = [quad(side, (along - h, along + h), (across - 2.5, across + 2.5), (0, PLATE), [5, 5, 10, 5 + height], '#plate', True),
           quad(side, (along - 0.5, along + 0.5), (across - 1.5, across + 1.5), (PLATE, SIGN), [6, 5, 9, 6], '#sign', False)]
    if plus:
        out.append(quad(side, (along + 0.5, along + 1.5), (across - 0.5, across + 0.5), (PLATE, SIGN), [7, 4, 8, 5], '#sign', False))
        out.append(quad(side, (along - 1.5, along - 0.5), (across - 0.5, across + 0.5), (PLATE, SIGN), [7, 6, 8, 7], '#sign', False))
    return out

SIGNS = {'plate': 'create:block/brass_block', 'sign': 'create:block/threshold_switch/level_0'}
# in one model the "+" is in the north, in the other in the east: turned, the two give all 24 ways a ring can stand
PLUS = {'north': 'south', 'east': 'west'}

# the tilt ring: casing at the bottom (away from the rotor), the sleeve up to the top, where its ring meets the thrust ring
tilt = body({'casing': 'create:block/brass_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/brass_block',
             'particle': 'create:block/brass_casing'}, [
    box([0, 0, 0], [16, 6, 16], '#casing', '#casing', '#opening', cull_down='down', uv_side=[0, 10, 16, 16]),
    box([5.5, 6, 5.5], [10.5, 16, 10.5], '#sleeve', '#sleeve', '#sleeve', cull_up='up'),
])
write('models/block/swashplate/body.json', tilt)

# the thrust ring: casing at the top (towards the rotor), the sleeve down to the bottom, where its ring rides on the tilt ring
def thrust(plus):
    return body({'casing': 'create:block/copper_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/industrial_iron_block',
                 'particle': 'create:block/copper_casing', **SIGNS}, [
        box([0, 10, 0], [16, 16, 16], '#casing', '#opening', '#casing', cull_up='up', uv_side=[0, 0, 16, 6]),
        box([5.5, 0, 5.5], [10.5, 10, 10.5], '#sleeve', '#sleeve', '#sleeve', cull_down='down'),
    ] + sign(plus, True, 13, 8, 5) + sign(PLUS[plus], False, 13, 8, 5))
write('models/block/swashplate_upper_ring/body.json', thrust('north'))
write('models/block/swashplate_upper_ring/body_side.json', thrust('east'))

# the repeater: thin caps on both ends, its two rings between them
# (the "+" on the upper cap, where the ring goes, the "-" on the lower one)
def repeater(plus):
    return body({'casing': 'create:block/railway_casing', 'opening': 'create:block/brass_gearbox', 'sleeve': 'create:block/industrial_iron_block',
                 'particle': 'create:block/railway_casing', **SIGNS}, [
        box([0, 0, 0], [16, 3, 16], '#casing', '#casing', '#opening', cull_down='down', uv_side=[0, 13, 16, 16]),
        box([0, 13, 0], [16, 16, 16], '#casing', '#opening', '#casing', cull_up='up', uv_side=[0, 0, 16, 3]),
        box([5.5, 3, 5.5], [10.5, 13, 10.5], '#sleeve', '#sleeve', '#sleeve'),
    ] + [e for x in (3.5, 12.5) for e in sign(plus, True, 14.5, x, 3) + sign(PLUS[plus], False, 1.5, x, 3)])
write('models/block/swashplate_repeater_ring/body.json', repeater('north'))
write('models/block/swashplate_repeater_ring/body_side.json', repeater('east'))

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
variants = {}
for (axis, inv), rot in ROT.items():
    variants['axis=%s,inverted=%s' % (axis, inv)] = {'model': 'aeroswashplate:block/swashplate/body', **rot}
write('blockstates/swashplate.json', {'variants': variants})
# the rings with inputs also know which side face is the "+" (counted about the positive axis)
TOP = {('y', 'false'): 'up', ('y', 'true'): 'down', ('x', 'false'): 'east', ('x', 'true'): 'west', ('z', 'false'): 'south', ('z', 'true'): 'north'}
for block in ['swashplate_upper_ring', 'swashplate_repeater_ring']:
    models = {'north': 'aeroswashplate:block/%s/body' % block, 'east': 'aeroswashplate:block/%s/body_side' % block}
    variants = {}
    for (axis, inv), top in TOP.items():
        for turn in range(4):
            plus = side_of_turn(TOP[(axis, 'false')], turn)
            variants['axis=%s,inverted=%s,turn=%d' % (axis, inv, turn)] = variant(models, top, plus)
    assert len(variants) == 24
    write('blockstates/%s.json' % block, {'variants': variants})
print('ok')
