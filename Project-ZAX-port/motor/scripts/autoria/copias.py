# Show the windows of a Zax file that repeat three non-blank lines of khorne-hub's code (4u-native 1.0.2), with where.
import re, os, sys, zipfile, collections
zpath, motor, gestor = sys.argv[1:4]; targets = sys.argv[4:]
z = zipfile.ZipFile(zpath); names = [n for n in z.namelist() if not n.endswith('/')]; top = names[0].split('/')[0] + '/'
CODE = ('.cpp', '.h', '.c', '.inc', '.java', '.py', '.hpp', '.cc')
def L(b): return [l.rstrip() for l in b.replace(b'\r\n', b'\n').decode('utf-8', 'replace').split('\n')]
TRIV = re.compile(r'^(#\s*(include|pragma|if|ifdef|ifndef|endif|else|elif|define\s+\w+_H_?\b)|import\s|package\s|extern\s+"C"|[{}()\[\];,\s]*$|(return|break|continue)\b[^;]{0,12};\s*\}?$|\}?\s*else\s*\{?$|\}?\s*(try|finally)\s*\{$|/\*\*?$|\*/$|\*$|//.{0,10}$)')
def substantive(s):
    if isinstance(s, bytes): s = s.decode("utf-8", "replace")
    return len(s) >= 16 and not TRIV.match(s)
def windows(lines):
    nb = [i for i, l in enumerate(lines) if l.strip()]
    for a in range(len(nb) - 2):
        w = nb[a:a + 3]; t = tuple(lines[i].strip() for i in w)
        if sum(substantive(x) for x in t) >= 2: yield w, t
where = {}
for n in names:
    rel = n[len(top):]
    if rel.startswith(('app_native/', 'android/', 'mh4n/')) and rel.endswith(CODE) and '/third_party/' not in rel:
        for _, t in windows(L(z.read(n))): where.setdefault(t, rel)
for rel in targets:
    p = os.path.join(motor, rel) if os.path.exists(os.path.join(motor, rel)) else os.path.join(gestor, rel)
    lines = L(open(p, 'rb').read()); hit = set(); src = collections.Counter()
    for w, t in windows(lines):
        if t in where: hit.update(w); src[where[t]] += 1
    print(f'===== {rel}: {len(hit)} lines, from {dict(src.most_common(3))}')
    prev = -5
    for i in sorted(hit):
        if i > prev + 1: print('   ---')
        print(f'   {i + 1:4d}| {lines[i][:130]}'); prev = i
