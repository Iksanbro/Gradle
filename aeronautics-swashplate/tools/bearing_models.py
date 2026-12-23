"""Writes the models of the compact analog bearing: what is on its casing (gauges, rest mark), its item and its blockstate.

The casing is Create's clockwork bearing, the plate that of Simulated's swivel bearing; the renderer fills the gauges and draws
the pointer on the plate (AnalogBearingRenderer).
"""
import json, os, sys
from boxes import body, quad
from orient import OPPOSITE, next_side, side_of_turn, variant
# Run from the project folder: python3 tools/bearing_models.py src/main/resources/assets/aeroswashplate
A = sys.argv[1]  # assets/aeroswashplate
NAME = 'compact_analog_bearing'

def write(path, data):
    path = os.path.join(A, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')

FRAME = 0.25
GAUGE = 0.3

def details(mark):
    """
    Of a bearing that faces up: a gauge in a brass frame on the two faces that take a signal, the empty gauge of Create's
    threshold switch, and the mark the pointer of the plate stands at without a signal.
    """
    elements = []
    port = next_side('up', mark)
    for side in (port, OPPOSITE[port]):
        elements.append(quad(side, (0, 12), (5, 11), (0, FRAME), [5, 2, 11, 14], '#frame', True))
        elements.append(quad(side, (1, 11), (6, 10), (FRAME, GAUGE), [6, 3, 10, 13], '#gauge', False))
    elements.append(quad(mark, (9.5, 12), (7, 9), (0, FRAME), [7, 4, 9, 6.5], '#gauge', True))
    return body({'frame': 'create:block/brass_block', 'gauge': 'create:block/threshold_switch/level_0', 'particle': 'create:block/brass_block'}, elements)

write('models/block/%s/details.json' % NAME, details('north'))
write('models/block/%s/details_side.json' % NAME, details('east'))

# in the inventory: the pointer and the ends of the shaft, which the renderer draws in the world
def solid(frm, to, uv, texture, ends=None):
    faces = {}
    for f in ['north', 'south', 'west', 'east', 'up', 'down']:
        faces[f] = {'uv': uv, 'texture': texture}
        if ends and f in ('up', 'down'):
            faces[f] = {'uv': ends[0], 'texture': ends[1]}
    return {'from': frm, 'to': to, 'faces': faces}

write('models/block/%s/item_parts.json' % NAME, body(
    {'pointer': 'create:block/threshold_switch/level_5', 'shaft': 'create:block/axis', 'shaft_end': 'create:block/axis_top', 'particle': 'create:block/axis'}, [
        solid([7, 12.5, -0.35], [9, 15.5, 0.1], [7, 4, 9, 7], '#pointer'),
        solid([6, 15, 6], [10, 16, 10], [6, 0, 10, 1], '#shaft', ([6, 6, 10, 10], '#shaft_end')),
        solid([6, 0, 6], [10, 1, 10], [6, 15, 10, 16], '#shaft', ([6, 6, 10, 10], '#shaft_end')),
    ]))
write('models/item/%s.json' % NAME, {
    'parent': 'block/block', 'loader': 'neoforge:composite',
    'children': {'casing': {'parent': 'create:block/clockwork_bearing'},
                 'details': {'parent': 'aeroswashplate:block/%s/details' % NAME},
                 'plate': {'parent': 'simulated:block/swivel_bearing/bearing_plate'},
                 'parts': {'parent': 'aeroswashplate:block/%s/item_parts' % NAME}},
    'item_render_order': ['casing', 'details', 'plate', 'parts']})

# blockstate: the casing and the plate only know where the bearing faces, the details also know the side of the mark
# (as Simulated turns the plate block that takes the place of the plate once the bearing is assembled)
FACING = {'up': {}, 'down': {'x': 180}, 'north': {'x': 90}, 'east': {'x': 90, 'y': 90}, 'south': {'x': 90, 'y': 180}, 'west': {'x': 90, 'y': 270}}
DETAILS = {'north': 'aeroswashplate:block/%s/details' % NAME, 'east': 'aeroswashplate:block/%s/details_side' % NAME}
parts = []
for facing, rotation in FACING.items():
    parts.append({'when': {'facing': facing}, 'apply': {'model': 'create:block/clockwork_bearing', **rotation}})
    parts.append({'when': {'facing': facing, 'assembled': 'false'}, 'apply': {'model': 'simulated:block/swivel_bearing/bearing_plate', **rotation}})
    for turn in range(4):
        parts.append({'when': {'facing': facing, 'turn': str(turn)}, 'apply': variant(DETAILS, facing, side_of_turn(facing, turn))})
write('blockstates/%s.json' % NAME, {'multipart': parts})
# the marks of AnalogBearingBlock, checked in the game
assert [side_of_turn('up', t) for t in range(4)] == ['north', 'west', 'south', 'east']
assert [side_of_turn('west', t) for t in range(4)] == ['up', 'north', 'down', 'south']
print('written')
