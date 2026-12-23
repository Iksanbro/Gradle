"""Blockstate rotations of blocks that are turned about their axis: which model, x and y put its top and its marked side where they belong."""

VEC = {'up': (0, 1, 0), 'down': (0, -1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}
NAME = {v: k for k, v in VEC.items()}
OPPOSITE = {'up': 'down', 'down': 'up', 'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}


def turned(side, x, y):
    """Where a blockstate rotation (first x, then y) brings a direction of the model."""
    a, b, c = VEC[side]
    for _ in range(x // 90):
        # up -> north -> down -> south
        a, b, c = a, c, -b
    for _ in range(y // 90):
        # north -> east -> south -> west
        a, b, c = -c, b, a
    return NAME[(a, b, c)]


def next_side(axis, side):
    """The direction a right-handed quarter turn about axis brings side to (QuarterTurns.next)."""
    a, d = VEC[axis], VEC[side]
    return NAME[(a[1] * d[2] - a[2] * d[1], a[2] * d[0] - a[0] * d[2], a[0] * d[1] - a[1] * d[0])]


def side_of_turn(axis, turn):
    """QuarterTurns.side"""
    side = 'north' if axis in ('up', 'down') else 'up'
    for _ in range(turn):
        side = next_side(axis, side)
    return side


def variant(models, top, mark):
    """
    models: {marked side in the model: model}, the model stands on its bottom
    returns the blockstate variant whose top points to top and whose marked side to mark
    """
    for model_mark, model in models.items():
        for y in (0, 90, 180, 270):
            for x in (0, 90, 180, 270):
                if turned('up', x, y) == top and turned(model_mark, x, y) == mark:
                    v = {'model': model}
                    if x:
                        v['x'] = x
                    if y:
                        v['y'] = y
                    return v
    raise AssertionError('no rotation for %s, %s' % (top, mark))


# the rotations known to be right in the game: the top of a model turned by x 90 points north, y turns it clockwise from above
assert turned('up', 90, 0) == 'north' and turned('up', 90, 90) == 'east' and turned('up', 90, 180) == 'south' and turned('up', 90, 270) == 'west'
assert turned('north', 0, 90) == 'east' and turned('up', 180, 0) == 'down' and turned('north', 180, 0) == 'south'
