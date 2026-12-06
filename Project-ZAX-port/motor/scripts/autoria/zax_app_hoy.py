#!/usr/bin/env python3
# «La app del Motor Zax hoy»: de quién es cada línea de lo que va en el APK, con el método de zax_autoria.py (0.4.63):
#  - un archivo con el mismo nombre que en 4u-native 1.0.2: las líneas que siguen como las dejó khorne-hub son suyas
#    (difflib, línea por línea); lo añadido o reescrito dentro es nuestro;
#  - copia: tres líneas seguidas (no vacías, al menos dos de código de verdad) iguales a las de khorne-hub, en cualquier
#    archivo suyo de la app, cuentan como suyas aunque estén en un archivo nuestro;
#  - todas las líneas cuentan (comentarios y vacías también), como en los gráficos anteriores.
# Qué entra: C/C++ = lo que forma libmain.so (los fuentes del objetivo main de app_native/CMakeLists.txt y el chat,
# siguiendo sus #include "…", como zax_origen.py --apk) más los dos lanzadores (zax_lanzador.c); Java = el de la app.
# Uso: python3 zax_app_hoy.py <4u-native-1.0.2.zip> <motor/app_native> <java de la app> <salida.json>
import collections, difflib, json, os, re, sys, zipfile
zpath, native, java, out = sys.argv[1:5]
z = zipfile.ZipFile(zpath)
names = [n for n in z.namelist() if not n.endswith('/')]
top = names[0].split('/')[0] + '/'
UP = {n[len(top):]: n for n in names if n.startswith(top)}
CODE = {'.cpp', '.h', '.c', '.inc', '.hpp', '.cc', '.java', '.py', '.s', '.glsl', '.comp', '.frag', '.vert', '.geom', '.kt'}
def L(b):
    b = b.replace(b'\r\n', b'\n'); x = b.split(b'\n')
    if x and x[-1] == b'': x.pop()
    return [l.rstrip().decode('utf-8', 'replace') for l in x]
TRIV = re.compile(r'^(#\s*(include|pragma|if|ifdef|ifndef|endif|else|elif|define\s+\w+_H_?\b)|import\s|package\s|extern\s+"C"|[{}()\[\];,\s]*$|(return|break|continue)\b[^;]{0,12};\s*\}?$|\}?\s*else\s*\{?$|\}?\s*(try|finally)\s*\{$|/\*\*?$|\*/$|\*$|//.{0,10}$)')
def substantive(s): return len(s) >= 16 and not TRIV.match(s)
def windows(lines):
    nb = [i for i, l in enumerate(lines) if l.strip()]
    for a in range(len(nb) - 2):
        w = nb[a:a + 3]; t = tuple(lines[i].strip() for i in w)
        if sum(substantive(x) for x in t) >= 2: yield w, t
# lo de khorne-hub: su app (app_native y su Java), sin bibliotecas de terceros ni el Java de SDL
KH = set()
for rel, nm in UP.items():
    r = '/' + rel
    if not (rel.startswith('app_native/') or rel.startswith('android/')): continue
    if any(s in r for s in ('/third_party/', '/org/libsdl/')) or os.path.splitext(rel)[1].lower() not in CODE: continue
    KH |= {t for _, t in windows(L(z.read(nm)))}

def cuenta(lineas, suyo):
    n = len(lineas)
    if suyo is None: kh = set()
    elif suyo == lineas: kh = set(range(n))
    else:
        kh = set()
        for bl in difflib.SequenceMatcher(None, suyo, lineas, autojunk=False).get_matching_blocks():
            kh.update(range(bl.b, bl.b + bl.size))
    zx = set(range(n)) - kh; copia = set()
    for w, t in windows(lineas):
        if zx.intersection(w) and t in KH: copia |= zx.intersection(w); zx -= copia
    return n, len(kh), len(copia), len(zx)

# C/C++: el conjunto de zax_origen.py --apk, más los lanzadores
cm = open(os.path.join(native, 'CMakeLists.txt'), encoding='utf-8').read()
srcs = re.search(r'add_library\(main SHARED(.*?)\)', cm, re.S).group(1).split()
chat = re.search(r'set\(CHAT_SRC(.*?)\)', cm, re.S)
if chat: srcs += chat.group(1).split()
srcs += [s for s in re.findall(r'add_executable\(\$\{lanzador\}\s+(\S+)\)', cm)]
seen, todo = set(), [s for s in srcs if 'third_party' not in s and not s.startswith('$')]
while todo:
    f = todo.pop()
    if f in seen or not os.path.exists(os.path.join(native, f)): continue
    seen.add(f)
    text = open(os.path.join(native, f), encoding='utf-8', errors='replace').read()
    for inc in re.findall(r'#include\s+"([^"]+)"', text):
        for cand in (os.path.normpath(os.path.join(os.path.dirname(f), inc)), inc):
            if os.path.exists(os.path.join(native, cand)) and 'third_party' not in cand:
                todo.append(cand.replace(os.sep, '/')); break
tot = collections.defaultdict(collections.Counter); files = []
for f in sorted(seen):
    lineas = L(open(os.path.join(native, f), 'rb').read())
    rel = 'app_native/' + f
    suyo = L(z.read(UP[rel])) if rel in UP else None
    n, kh, cp, zx = cuenta(lineas, suyo)
    t = tot['nativa']; t['archivos'] += 1; t['lineas'] += n; t['khorne'] += kh + cp; t['copia'] += cp; t['zax'] += zx
    files.append(dict(grupo='nativa', rel=rel, lineas=n, khorne=kh + cp, copia=cp, zax=zx))
for d, _, fs in os.walk(java):
    for f in sorted(fs):
        if not f.endswith('.java'): continue
        p = os.path.join(d, f); lineas = L(open(p, 'rb').read())
        n, kh, cp, zx = cuenta(lineas, None)
        t = tot['java']; t['archivos'] += 1; t['lineas'] += n; t['khorne'] += kh + cp; t['copia'] += cp; t['zax'] += zx
        files.append(dict(grupo='java', rel=os.path.relpath(p, java).replace(os.sep, '/'), lineas=n, khorne=kh + cp, copia=cp, zax=zx))
json.dump(dict(totales={k: dict(v) for k, v in tot.items()}, archivos=files), open(out, 'w'), indent=0)
for k, v in sorted(tot.items()): print(k, dict(v))
for f in sorted(files, key=lambda f: -f['khorne'])[:12]:
    if f['khorne']: print('KHORNE', f['khorne'], 'de', f['lineas'], '(copia %d)' % f['copia'], f['rel'])
