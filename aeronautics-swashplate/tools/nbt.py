"""Minimal NBT reader/writer (big endian, gzip) for structure files."""
import gzip, struct

TAG_END, TAG_BYTE, TAG_SHORT, TAG_INT, TAG_LONG, TAG_FLOAT, TAG_DOUBLE, TAG_BYTE_ARRAY, TAG_STRING, TAG_LIST, TAG_COMPOUND, TAG_INT_ARRAY, TAG_LONG_ARRAY = range(13)

class Int(int): pass
class Byte(int): pass
class Short(int): pass
class Long(int): pass
class Float(float): pass
class Double(float): pass
class IntList(list): pass   # list of ints (TAG_LIST of TAG_INT)
class TypedList(list):
    def __init__(self, tag, items=()):
        super().__init__(items); self.tag = tag

def _read(f, tag):
    if tag == TAG_BYTE: return Byte(struct.unpack('>b', f.read(1))[0])
    if tag == TAG_SHORT: return Short(struct.unpack('>h', f.read(2))[0])
    if tag == TAG_INT: return Int(struct.unpack('>i', f.read(4))[0])
    if tag == TAG_LONG: return Long(struct.unpack('>q', f.read(8))[0])
    if tag == TAG_FLOAT: return Float(struct.unpack('>f', f.read(4))[0])
    if tag == TAG_DOUBLE: return Double(struct.unpack('>d', f.read(8))[0])
    if tag == TAG_STRING:
        n = struct.unpack('>H', f.read(2))[0]; return f.read(n).decode('utf-8')
    if tag == TAG_LIST:
        t = f.read(1)[0]; n = struct.unpack('>i', f.read(4))[0]
        return TypedList(t, [_read(f, t) for _ in range(n)])
    if tag == TAG_COMPOUND:
        d = {}
        while True:
            t = f.read(1)[0]
            if t == TAG_END: return d
            n = struct.unpack('>H', f.read(2))[0]; name = f.read(n).decode('utf-8')
            d[name] = _read(f, t)
    if tag == TAG_INT_ARRAY:
        n = struct.unpack('>i', f.read(4))[0]; return list(struct.unpack('>%di' % n, f.read(4*n)))
    raise ValueError(tag)

def read(path):
    import io
    data = gzip.open(path).read(); f = io.BytesIO(data)
    t = f.read(1)[0]; n = struct.unpack('>H', f.read(2))[0]; f.read(n)
    return _read(f, t)

def _tag(v):
    if isinstance(v, Byte): return TAG_BYTE
    if isinstance(v, Short): return TAG_SHORT
    if isinstance(v, Long): return TAG_LONG
    if isinstance(v, Float): return TAG_FLOAT
    if isinstance(v, Double): return TAG_DOUBLE
    if isinstance(v, bool): return TAG_BYTE
    if isinstance(v, int): return TAG_INT
    if isinstance(v, float): return TAG_DOUBLE
    if isinstance(v, str): return TAG_STRING
    if isinstance(v, (list, tuple)): return TAG_LIST
    if isinstance(v, dict): return TAG_COMPOUND
    raise ValueError(type(v))

def _write(f, tag, v):
    if tag == TAG_BYTE: f.write(struct.pack('>b', int(v)))
    elif tag == TAG_SHORT: f.write(struct.pack('>h', v))
    elif tag == TAG_INT: f.write(struct.pack('>i', v))
    elif tag == TAG_LONG: f.write(struct.pack('>q', v))
    elif tag == TAG_FLOAT: f.write(struct.pack('>f', v))
    elif tag == TAG_DOUBLE: f.write(struct.pack('>d', v))
    elif tag == TAG_STRING:
        b = v.encode('utf-8'); f.write(struct.pack('>H', len(b))); f.write(b)
    elif tag == TAG_LIST:
        t = v.tag if isinstance(v, TypedList) else (_tag(v[0]) if v else TAG_END)
        f.write(bytes([t])); f.write(struct.pack('>i', len(v)))
        for x in v: _write(f, t, x)
    elif tag == TAG_COMPOUND:
        for k, x in v.items():
            t = _tag(x); f.write(bytes([t])); b = k.encode('utf-8'); f.write(struct.pack('>H', len(b))); f.write(b); _write(f, t, x)
        f.write(bytes([TAG_END]))
    else: raise ValueError(tag)

def write(path, root):
    import io
    f = io.BytesIO(); f.write(bytes([TAG_COMPOUND])); f.write(struct.pack('>H', 0)); _write(f, TAG_COMPOUND, root)
    with gzip.open(path, 'wb') as g: g.write(f.getvalue())
