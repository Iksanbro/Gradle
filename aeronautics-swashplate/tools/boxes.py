"""Elements of block models: boxes with textures laid out by their place in the block."""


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


def quad(side, along, across, depth, uv, texture, thick):
    """A thin box on a side face: along from the bottom, across from the left as seen from outside, depth out of the face."""
    (y0, y1), (l0, l1), (d0, d1) = along, across, depth
    if side == 'north':
        frm, to = [16 - l1, y0, -d1], [16 - l0, y1, -d0]
    elif side == 'south':
        frm, to = [l0, y0, 16 + d0], [l1, y1, 16 + d1]
    elif side == 'west':
        frm, to = [-d1, y0, l0], [-d0, y1, l1]
    else:
        frm, to = [16 + d0, y0, 16 - l1], [16 + d1, y1, 16 - l0]
    faces = {side: {'uv': uv, 'texture': texture}}
    if thick:
        opposite = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}[side]
        for f in ['north', 'south', 'west', 'east', 'up', 'down']:
            if f != side and f != opposite:
                faces[f] = {'uv': [0, 0, 5, 1], 'texture': texture}
    return {'from': frm, 'to': to, 'shade': True, 'faces': faces}
