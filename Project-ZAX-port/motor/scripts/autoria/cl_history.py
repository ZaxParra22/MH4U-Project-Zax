# Every version, on every branch and commit, of MH4UltimateDC's runtime files (config, native, port, tools): per path the
# lines it has ever had, and the 3-line windows of all of them. Output: a pickle for autoria3.py.
import collections, pickle, re, subprocess, sys
repo, out = sys.argv[1:3]
CODE = ('.cpp', '.h', '.c', '.inc', '.hpp', '.cc', '.java', '.py', '.s', '.glsl', '.comp', '.frag', '.vert', '.geom')
git = lambda *a: subprocess.run(['git', '-C', repo, *a], capture_output=True, check=True).stdout
blobs = collections.defaultdict(set)
# every blob each path has had: one pass over the whole history (--raw lists the new blob of every change; -m also the
# changes merges bring), plus the root commits' trees
log = git('log', '--all', '-m', '--raw', '--no-abbrev', '--no-renames', '--format=', '--', 'config', 'native', 'port', 'tools')
for line in log.splitlines():
    if not line.startswith(b':'): continue
    meta, path = line.split(b'\t', 1)
    blob = meta.split()[3].decode(); path = path.decode('utf-8', 'replace')
    if blob.strip('0') and path.lower().endswith(CODE) and '/third_party/' not in '/' + path: blobs[path].add(blob)
for root in git('rev-list', '--all', '--max-parents=0').split():
    for line in git('ls-tree', '-r', root.decode(), '--', 'config', 'native', 'port', 'tools').splitlines():
        meta, path = line.split(b'\t', 1); path = path.decode('utf-8', 'replace')
        if path.lower().endswith(CODE) and '/third_party/' not in '/' + path: blobs[path].add(meta.split()[2].decode())
uniq = sorted({b for s in blobs.values() for b in s})
import tempfile
with tempfile.TemporaryFile() as ids:  # (stdin from a file: a pipe both ways would stall once its buffer is full)
    ids.write(('\n'.join(uniq) + '\n').encode()); ids.seek(0)
    p = subprocess.Popen(['git', '-C', repo, 'cat-file', '--batch'], stdin=ids, stdout=subprocess.PIPE)
    data = {}
    for b in uniq:
        head = p.stdout.readline().split(); size = int(head[2]); data[b] = p.stdout.read(size); p.stdout.read(1)
    p.wait()
lines = {path: set() for path in blobs}
for path, bs in blobs.items():
    for b in bs: lines[path].update(l.strip() for l in data[b].replace(b'\r\n', b'\n').split(b'\n'))
pickle.dump(dict(lines=lines, blobs={k: sorted(v) for k, v in blobs.items()}, data={b: data[b] for b in uniq}), open(out, 'wb'))
print(len(blobs), 'paths,', len(uniq), 'versions,', sum(len(v) for v in data.values()) >> 20, 'MiB')
