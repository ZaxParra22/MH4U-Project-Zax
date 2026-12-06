# autoria.py plus a copy check: Zax's lines that run three in a row (non-blank) as in khorne-hub's code (or
# CompaLarios18's, for the runtime) go to them, even when they sit in a new file or moved to another file.
import re, collections, difflib, json, os, sys, zipfile
zpath, motor, base, tip, gestor, out, hist = sys.argv[1:8]
import pickle
H = pickle.load(open(hist, 'rb'))
z = zipfile.ZipFile(zpath)
names = [n for n in z.namelist() if not n.endswith('/')]
top = names[0].split('/')[0] + '/'
UP = {n[len(top):]: n for n in names if n.startswith(top)}
CODE = {'.cpp', '.h', '.c', '.inc', '.hpp', '.cc', '.java', '.py', '.s', '.glsl', '.comp', '.frag', '.vert', '.geom', '.kt', '.inc'}
def L(b):
    b = b.replace(b'\r\n', b'\n'); x = b.split(b'\n')
    if x and x[-1] == b'': x.pop()
    return [l.rstrip() for l in x]
def rd(p):
    try: return L(open(p, 'rb').read())
    except OSError: return None
def comp(rel):
    if rel.startswith('app_native/pc/'): return 'pc'
    if rel.startswith('app_native/'): return 'nativa'
    if rel.startswith('android/'): return 'android'
    if rel.startswith('mh4n/'): return 'runtime'
    if rel.startswith('zax_motor/'): return 'motor_zax'  # (Motor Zax 0.2.0: ours, beside mh4n; judged against khorne-hub's runtime)
def skip(rel):
    r = '/' + rel
    return any(s in r for s in ('/third_party/', '/org/libsdl/', '/.git/', '/build/', '/.gradle/', '/.cxx/'))
TRIV = re.compile(r'^(#\s*(include|pragma|if|ifdef|ifndef|endif|else|elif|define\s+\w+_H_?\b)|import\s|package\s|extern\s+"C"|[{}()\[\];,\s]*$|(return|break|continue)\b[^;]{0,12};\s*\}?$|\}?\s*else\s*\{?$|\}?\s*(try|finally)\s*\{$|/\*\*?$|\*/$|\*$|//.{0,10}$)')
def substantive(s):
    if isinstance(s, bytes): s = s.decode("utf-8", "replace")
    return len(s) >= 16 and not TRIV.match(s)
def windows(lines):
    nb = [i for i, l in enumerate(lines) if l.strip()]
    for a in range(len(nb) - 2):
        w = nb[a:a + 3]; t = tuple(lines[i].strip() for i in w)
        if sum(substantive(x) for x in t) >= 2: yield w, t
def shingles(lines): return {t for _, t in windows(lines)}
KH = collections.defaultdict(set); CL = set()
for rel, nm in UP.items():
    c = comp(rel)
    if c and not skip(rel) and os.path.splitext(rel)[1].lower() in CODE:
        KH['runtime' if c == 'runtime' else 'app'] |= shingles(L(z.read(nm)))
for blob in H['data'].values():
    CL |= shingles([l.rstrip() for l in blob.replace(b'\r\n', b'\n').split(b'\n')])
def hits(a, b):
    if a is None: return set()
    if a == b: return set(range(len(b)))
    s = set()
    for bl in difflib.SequenceMatcher(None, a, b).get_matching_blocks(): s.update(range(bl.b, bl.b + bl.size))
    return s
tot = collections.defaultdict(collections.Counter); files = []
def account(c, rel, O, hc, hk, cls):
    n = len(O); zx = set(range(n)) - hc - hk; copied = set()
    if c == 'runtime':  # (a line CompaLarios18's history has had in this file is theirs, whoever's diff it came through)
        seen = H['lines'].get(rel[5:], ())
        moved = {i for i in hk | zx if substantive(O[i]) and O[i].strip() in seen}
        hc |= moved; hk -= moved; zx -= moved
    for w, t in windows(O):
        if not zx.intersection(w): continue
        if c in ('runtime', 'motor_zax') and t in CL: hc |= zx.intersection(w); zx -= hc  # (CompaLarios18's own idioms are theirs)
        elif t in KH['runtime' if c in ('runtime', 'motor_zax') else 'app']: copied |= zx.intersection(w); zx -= copied
    t = tot[c]; t['files'] += 1; t['lines'] += n; t['compalarios'] += len(hc); t['khorne'] += len(hk) + len(copied)
    t['khorne_copied'] += len(copied); t['zax'] += len(zx); t['files_khorne'] += bool(hk or copied); t['files_' + cls] += 1
    files.append(dict(rel=rel, comp=c, cls=cls, lines=n, compalarios=len(hc), khorne=len(hk) + len(copied), copied=len(copied), zax=len(zx)))
for d, ds, fs in os.walk(motor):
    ds[:] = [x for x in ds if x not in ('third_party', '.git', 'build', '.gradle', '.cxx')]
    for f in fs:
        rel = os.path.relpath(os.path.join(d, f), motor).replace(os.sep, '/')
        c = comp(rel)
        if not c or skip(rel) or os.path.splitext(f)[1].lower() not in CODE: continue
        O = rd(os.path.join(motor, rel)); K = L(z.read(UP[rel])) if rel in UP else None
        if c == 'runtime':
            r = rel[5:]; hc = hits(rd(os.path.join(base, r)), O) | hits(rd(os.path.join(tip, r)), O)
        else: hc = set()
        account(c, rel, O, hc, hits(K, O) - hc, 'nuevo' if K is None else ('igual' if K == O else 'cambiado'))
for d, ds, fs in os.walk(gestor):
    for f in fs:
        if f.endswith('.java'):
            p = os.path.join(d, f); account('gestor', os.path.relpath(p, gestor), rd(p), set(), set(), 'nuevo')
json.dump(dict(totals={k: dict(v) for k, v in tot.items()}, files=files), open(out, 'w'), indent=0)
for k, v in sorted(tot.items()): print(k, dict(v))
for f in sorted(files, key=lambda f: -f['copied'])[:14]: print('COPIED', f['copied'], 'of', f['lines'], f['rel'])
