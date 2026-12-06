#!/usr/bin/env python3
# Motor Zax: cuanto del motor sigue siendo de 4u-native (khorne-hub). Compara motor/ con el zip guardado en
# upstream/ y lista, por archivo, si esta igual, cambiado o es nuevo (de Zax). La reescritura termina cuando
# app_native/ y el Java de la base (android/) no tienen ningun archivo "igual" ni "cambiado".
# Uso: python3 motor/scripts/zax_origen.py [ruta-del-zip]   (desde Project-ZAX-port)
import collections, os, sys, zipfile
zpath = sys.argv[1] if len(sys.argv) > 1 else '../upstream/4u-native-1.0.1.1.zip'
z = zipfile.ZipFile(zpath); top = z.namelist()[0].split('/')[0] + '/'
up = {n[len(top):]: n for n in z.namelist() if n.startswith(top) and not n.endswith('/')}
NL = b'\n'; cuenta = collections.Counter(); lineas = collections.Counter()
for base in ('app_native', 'android'):
    for d, _, fs in os.walk(os.path.join('motor', base)):
        if 'third_party' in d or 'org/libsdl' in d.replace(os.sep, '/'): continue
        for f in fs:
            rel = os.path.relpath(os.path.join(d, f), 'motor').replace(os.sep, '/')
            if os.path.splitext(f)[1] not in ('.cpp', '.h', '.c', '.inc', '.java'): continue
            data = open(os.path.join('motor', rel), 'rb').read()
            if rel not in up: estado = 'nuevo'
            elif z.read(up[rel]).replace(b'\r\n', NL) == data.replace(b'\r\n', NL): estado = 'igual'
            else: estado = 'cambiado'
            cuenta[estado] += 1; lineas[estado] += data.count(NL)
            if estado != 'nuevo': print('%6d %-8s %s' % (data.count(NL), estado, rel))
print('\narchivos:', dict(cuenta), ' lineas:', dict(lineas))
print('LISTO: nada de 4u-native en la app' if not (cuenta['igual'] or cuenta['cambiado']) else 'Falta reescribir lo de arriba.')


# (0.4.66) --apk: lo que entra en libmain.so de Android, no todo el árbol: los fuentes del objetivo main de
# app_native/CMakeLists.txt (y el chat) y los encabezados que incluyen desde app_native, siguiendo cada #include "...".
# Así se ve cuánto de khorne queda en el motor que se instala, aunque la edición de PC (pc/) aún lo use en el árbol.
if '--apk' in sys.argv:
    import re
    root = os.path.join('motor', 'app_native')
    cm = open(os.path.join(root, 'CMakeLists.txt'), encoding='utf-8').read()
    srcs = re.search(r'add_library\(main SHARED(.*?)\)', cm, re.S).group(1).split()
    chat = re.search(r'set\(CHAT_SRC(.*?)\)', cm, re.S)
    if chat: srcs += chat.group(1).split()
    seen, todo = set(), [s for s in srcs if 'third_party' not in s]
    while todo:
        f = todo.pop()
        if f in seen or not os.path.exists(os.path.join(root, f)): continue
        seen.add(f)
        text = open(os.path.join(root, f), encoding='utf-8', errors='replace').read()
        for inc in re.findall(r'#include\s+"([^"]+)"', text):
            for cand in (os.path.normpath(os.path.join(os.path.dirname(f), inc)), inc):
                if os.path.exists(os.path.join(root, cand)) and 'third_party' not in cand:
                    todo.append(cand.replace(os.sep, '/')); break
    # (0.4.70, Zax: «todos los añadidos que hicimos es de nosotros») in a file of the base that we changed, each line is
    # whose it is: the lines still as khorne wrote them are his; what we added or rewrote in it is ours (difflib, line by line)
    import difflib
    apk = collections.Counter(); apk_l = collections.Counter(); filas = []; suyas = nuestras_dentro = 0
    for f in sorted(seen):
        rel = 'app_native/' + f
        data = open(os.path.join('motor', rel), 'rb').read()
        if rel not in up: estado = 'nuevo'
        elif z.read(up[rel]).replace(b'\r\n', NL) == data.replace(b'\r\n', NL): estado = 'igual'
        else: estado = 'cambiado'
        apk[estado] += 1; apk_l[estado] += data.count(NL); filas.append((data.count(NL), estado, rel))
        if estado == 'cambiado':
            a = z.read(up[rel]).replace(b'\r\n', NL).split(NL); b = data.replace(b'\r\n', NL).split(NL)
            igual = sum(m.size for m in difflib.SequenceMatcher(None, a, b, autojunk=False).get_matching_blocks())
            suyas += igual; nuestras_dentro += max(0, data.count(NL) - igual)
    print('\nEn libmain.so de Android (--apk):')
    for n, e, r in sorted(filas, reverse=True):
        if e != 'nuevo': print('%6d %-8s %s' % (n, e, r))
    print('archivos:', dict(apk), ' lineas:', dict(apk_l))
    base = apk_l['igual'] + apk_l['cambiado']
    print('por archivo: nuestras %d contra %d de la base: %s' % (apk_l['nuevo'], base, 'GANAMOS' if apk_l['nuevo'] > base else 'falta %d' % (base - apk_l['nuevo'] + 1)))
    zax = apk_l['nuevo'] + nuestras_dentro; khorne = apk_l['igual'] + suyas
    print('por línea (lo nuestro dentro de sus archivos es nuestro): Zax %d contra khorne %d: %s' %
          (zax, khorne, 'GANAMOS' if zax > khorne else 'falta %d' % (khorne - zax + 1)))
