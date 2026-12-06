#!/usr/bin/env python3
"""Añade <uses-permission android:name="PERMISO"/> a un AndroidManifest.xml binario (AXML), junto a los demás permisos.
MH4U-Project Zax 0.4.72 (el micrófono del chat de voz). Uso: poner_permiso.py entrada.xml salida.xml PERMISO"""
import struct, sys

def u16(b, o): return struct.unpack_from('<H', b, o)[0]
def u32(b, o): return struct.unpack_from('<I', b, o)[0]

def strings(b, off):
    count, styles, flags, ss, sts = struct.unpack_from('<IIIII', b, off + 8)
    assert styles == 0 and not (flags & 0x100), 'solo UTF-16 sin estilos'
    out = []
    for i in range(count):
        p = off + ss + u32(b, off + 28 + 4 * i)
        n = u16(b, p); p += 2
        if n & 0x8000: n = ((n & 0x7fff) << 16) | u16(b, p); p += 2
        out.append(b[p:p + 2 * n].decode('utf-16le'))
    return out

def add_permission(data, perm):
    """The binary manifest `data` with <uses-permission android:name=perm/> (as it was if it has it already)."""
    b = bytearray(data)
    assert u16(b, 0) == 0x0003
    sp = u16(b, 2)
    assert u16(b, sp) == 0x0001
    names = strings(b, sp)
    if perm in names: return bytes(b)
    csz = u32(b, sp + 4); count, styles, flags, ss, sts = struct.unpack_from('<IIIII', b, sp + 8)
    # the new string at the pool's end: one more offset (+4), its UTF-16 with its length and its end
    data = struct.pack('<H', len(perm)) + perm.encode('utf-16le') + b'\x00\x00'
    old_data_len = csz - ss
    new_off = old_data_len
    pool = bytearray(b[sp:sp + csz])
    offsets_end = 28 + 4 * count
    pool[offsets_end:offsets_end] = struct.pack('<I', new_off)
    pool += data
    while len(pool) % 4: pool += b'\x00'
    struct.pack_into('<I', pool, 4, len(pool))
    struct.pack_into('<I', pool, 8, count + 1)
    struct.pack_into('<I', pool, 20, ss + 4)
    new_index = count
    out = bytearray(b[:sp]) + pool + b[sp + csz:]
    # the uses-permission elements: copy the last one that has only its name, with the new name
    off = u16(out, 2); last = None
    while off < len(out):
        t, hs, sz = struct.unpack_from('<HHI', out, off)
        if t == 0x0102 and names[u32(out, off + 20)] == 'uses-permission' and u16(out, off + 28) == 1:
            # (one with its name alone: never one with maxSdkVersion) its end element follows
            e = off + sz
            assert u16(out, e) == 0x0103
            last = (off, sz, e, u32(out, e + 4))
        off += sz
    assert last, 'no hay uses-permission'
    so, ssz, eo, esz = last
    start = bytearray(out[so:so + ssz]); end = bytearray(out[eo:eo + esz])
    acount = u16(start, 28); astart = 16 + u16(start, 24); asize = u16(start, 26)
    changed = False
    for i in range(acount):
        a = astart + i * asize
        if names[u32(start, a + 4)] == 'name':
            struct.pack_into('<I', start, a + 8, new_index)          # raw value
            assert start[a + 15] == 0x03                              # a string
            struct.pack_into('<I', start, a + 16, new_index)          # its data
            changed = True
    assert changed
    out[eo + esz:eo + esz] = start + end
    struct.pack_into('<I', out, 4, len(out))
    return bytes(out)

if __name__ == '__main__':
    src, dst, perm = sys.argv[1:4]
    data = open(src, 'rb').read()
    out = add_permission(data, perm)
    open(dst, 'wb').write(out)
    print('añadido' if out != data else 'ya estaba', perm, 'tamaño', len(data), '->', len(out))
