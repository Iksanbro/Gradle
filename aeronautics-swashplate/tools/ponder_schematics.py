"""Writes the structure files of the Ponder scenes (src/main/resources/assets/aeroswashplate/ponder/*.nbt).

Run from the project folder: python3 tools/ponder_schematics.py
The scenes themselves are in src/main/java/.../client/ponder/AeroPonderScenes.java and use the same positions.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import nbt  # noqa: E402

OUT = os.path.join('src', 'main', 'resources', 'assets', 'aeroswashplate', 'ponder')
DATA_VERSION = 3955  # 1.21.1

HORIZONTAL = ['north', 'east', 'south', 'west']
STEP = {'north': (0, -1), 'south': (0, 1), 'east': (1, 0), 'west': (-1, 0)}


OPPOSITE = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}


def ccw(side):
    return {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'}[side]


def cw(side):
    return {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north'}[side]


class Schematic:
    def __init__(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        self.blocks = {}
        for x in range(sx):
            for z in range(sz):
                self.set(x, 0, z, 'minecraft:white_concrete' if (x + z) % 2 == 0 else 'minecraft:snow_block')

    def set(self, x, y, z, name, **props):
        self.blocks[(x, y, z)] = (name, tuple(sorted(props.items())))

    def save(self, name):
        palette = []
        index = {}
        blocks = []
        for pos, state in sorted(self.blocks.items(), key=lambda e: (e[0][1], e[0][2], e[0][0])):
            if state not in index:
                index[state] = len(palette)
                entry = {'Name': state[0]}
                if state[1]:
                    entry['Properties'] = {k: v for k, v in state[1]}
                palette.append(entry)
            blocks.append({'pos': nbt.TypedList(nbt.TAG_INT, [nbt.Int(c) for c in pos]), 'state': nbt.Int(index[state])})
        root = {
            'DataVersion': nbt.Int(DATA_VERSION),
            'size': nbt.TypedList(nbt.TAG_INT, [nbt.Int(c) for c in self.size]),
            'palette': nbt.TypedList(nbt.TAG_COMPOUND, palette),
            'blocks': nbt.TypedList(nbt.TAG_COMPOUND, blocks),
            'entities': nbt.TypedList(nbt.TAG_COMPOUND, []),
        }
        os.makedirs(OUT, exist_ok=True)
        nbt.write(os.path.join(OUT, name + '.nbt'), root)


def rotor(s, x, y, z, length, edge):
    """A rotor mount with a blade of `length` sails on every side and a connector on the given edge of the tip."""
    s.set(x, y, z, 'aeroswashplate:rotor_mount', facing='up', assembled='false', powered='false')
    for side in HORIZONTAL:
        dx, dz = STEP[side]
        for r in range(1, length + 1):
            s.set(x + dx * r, y, z + dz * r, 'simulated:white_symmetric_sail', axis='y')
        e = edge(side)
        ex, ez = STEP[e]
        s.set(x + dx * length + ex, y, z + dz * length + ez, 'aeroswashplate:link_connector', facing=e)


def motor(s, x, y, z):
    s.set(x, y, z, 'create:creative_motor', facing='up')


def ring(s, x, y, z, name, **props):
    # the rotor is above: casing turned to the positive end
    s.set(x, y, z, 'aeroswashplate:' + name, axis='y', inverted='false', **props)


# the side face with the "+" of a ring with inputs (QuarterTurns about the vertical)
TURN = {'north': '0', 'west': '1', 'south': '2', 'east': '3'}


def analog_lever(s, x, y, z, side):
    """Redstone wire at x, y, z for a block on its far side, and an analog lever on the side away from that block."""
    dx, dz = STEP[side]
    wire = {side: 'side', OPPOSITE[side]: 'side'}
    s.set(x, y, z, 'minecraft:redstone_wire', power='0', **{d: wire.get(d, 'none') for d in HORIZONTAL})
    s.set(x + dx, y, z + dz, 'create:analog_lever', face='floor', facing=side)
    for below in range(1, y):
        s.set(x, below, z, 'create:andesite_casing')
        s.set(x + dx, below, z + dz, 'create:andesite_casing')


# 1) rotor mount, blades, connectors and links
s = Schematic(7, 5, 7)
motor(s, 3, 1, 3)
ring(s, 3, 2, 3, 'swashplate')
rotor(s, 3, 3, 3, 2, ccw)
s.save('rotor_mount')

# 2) the two rings
s = Schematic(5, 6, 5)
motor(s, 2, 1, 2)
ring(s, 2, 2, 2, 'swashplate')
ring(s, 2, 3, 2, 'swashplate_upper_ring', turn=TURN['west'])
analog_lever(s, 1, 3, 2, 'west')
analog_lever(s, 3, 3, 2, 'east')
s.set(2, 4, 2, 'aeroswashplate:rotor_mount', facing='up', assembled='false', powered='false')
s.save('swashplate_rings')

# 3) coaxial rotors: the repeater ring reverses the shaft, the upper rotor is the mirror image of the lower one; two
#    shafts keep the rotors four blocks apart
s = Schematic(7, 10, 7)
motor(s, 3, 1, 3)
ring(s, 3, 2, 3, 'swashplate')
ring(s, 3, 3, 3, 'swashplate_upper_ring', turn=TURN['west'])
rotor(s, 3, 4, 3, 2, ccw)
s.set(3, 5, 3, 'create:shaft', axis='y', waterlogged='false')
s.set(3, 6, 3, 'create:shaft', axis='y', waterlogged='false')
ring(s, 3, 7, 3, 'swashplate_repeater_ring', turn=TURN['west'])
rotor(s, 3, 8, 3, 2, cw)
s.save('coaxial')

# 4) the analog bearing with a rudder on it, an analog lever for each of the two faces that take a signal. The plate and what
#    is on it stand one block higher here, the scene moves them down onto the bearing (as Simulated's own scenes do it)
s = Schematic(5, 5, 5)
s.set(2, 1, 2, 'aeroswashplate:compact_analog_bearing', facing='up', turn='0', assembled='false', powered='false')
s.set(2, 2, 2, 'simulated:swivel_bearing_link_block', facing='up')
for z in range(3):
    for y in (3, 4):
        s.set(2, y, z, 'simulated:white_symmetric_sail', axis='x')
analog_lever(s, 1, 1, 2, 'west')
analog_lever(s, 3, 1, 2, 'east')
s.save('analog_bearing')
print('written to', OUT)
