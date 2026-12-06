#!/usr/bin/env python3
"""Lista los métodos `native` de un classes.dex con su nombre JNI (Java_paquete_Clase_metodo), para comprobar que
el libmain que los implementa los exporta todos (un nombre que falte es un UnsatisfiedLinkError al llamarlo)."""
import struct, sys

def uleb(d, i):
    r = s = 0
    while True:
        b = d[i]; i += 1
        r |= (b & 0x7f) << s; s += 7
        if b < 0x80: return r, i

def mutf8(d, off):
    n, i = uleb(d, off)
    j = d.index(b'\0', i)
    return d[i:j].decode('utf-8', 'replace')

def jni_escape(s):
    out = []
    for ch in s:
        if ch == '/' or ch == '.': out.append('_')
        elif ch == '_': out.append('_1')
        elif ch == ';': out.append('_2')
        elif ch == '[': out.append('_3')
        elif ch.isascii() and ch.isalnum(): out.append(ch)
        else: out.append('_0%04x' % ord(ch))
    return ''.join(out)

def natives(path):
    d = open(path, 'rb').read()
    (string_ids_size, string_ids_off, type_ids_size, type_ids_off, proto_ids_size, proto_ids_off, field_ids_size,
     field_ids_off, method_ids_size, method_ids_off, class_defs_size, class_defs_off) = struct.unpack_from('<12I', d, 0x38)
    strings = [mutf8(d, struct.unpack_from('<I', d, string_ids_off + 4 * k)[0]) for k in range(string_ids_size)]
    types = [strings[struct.unpack_from('<I', d, type_ids_off + 4 * k)[0]] for k in range(type_ids_size)]
    methods = []
    for k in range(method_ids_size):
        cls, proto, name = struct.unpack_from('<HHI', d, method_ids_off + 8 * k)
        methods.append((types[cls], strings[name]))
    res = []
    for c in range(class_defs_size):
        (cls, flags, sup, ifaces, src, ann, data_off, static_off) = struct.unpack_from('<8I', d, class_defs_off + 32 * c)
        if not data_off: continue
        i = data_off
        sf, i = uleb(d, i); inf, i = uleb(d, i); dm, i = uleb(d, i); vm, i = uleb(d, i)
        for _ in range(sf + inf):
            _, i = uleb(d, i); _, i = uleb(d, i)
        for count in (dm, vm):
            idx = 0
            for _ in range(count):
                diff, i = uleb(d, i); acc, i = uleb(d, i); _, i = uleb(d, i)
                idx += diff
                if acc & 0x100:
                    t, n = methods[idx]
                    res.append((t, n, 'Java_' + jni_escape(t[1:-1]) + '_' + jni_escape(n)))
    return res

if __name__ == '__main__':
    for t, n, j in natives(sys.argv[1]):
        print(j)
