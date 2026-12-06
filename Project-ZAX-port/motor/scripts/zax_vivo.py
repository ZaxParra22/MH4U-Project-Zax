#!/usr/bin/env python3
"""zax_vivo.py (MH4U-Project Zax): what of the phone's engine can ever run.

The engine's libmain.so is linked from objects built with one section per function (the NDK's -ffunction-sections), so
every call or address taken is a relocation from one section to another. This follows them as the linker's
--gc-sections would, from what the phone really calls into:

  - Java's native methods (Java_*, JNI_OnLoad) and SDL's entry (SDL_main);
  - the static constructors and destructors (.init_array, .fini_array);
  - whatever the game's runtime libraries (mh4n, adrenotools) ask of these objects (externos: their undefined symbols).

Everything not reached can never run on the phone, whatever its file says. Functions are told by their sections and
placed in the sources by their DWARF (RelWithDebInfo): file, first line and, by the braces, last line.

  python3 zax_vivo.py <main.dir> <externos.txt> <app_native> [--json out.json] [--quiet]

<main.dir>: the CMake objects folder of target main; the objects are those of add_library(main ...) in
<app_native>/CMakeLists.txt. <externos.txt>: one symbol per line (nm -u of the static libraries linked in).
"""
import collections
import json
import os
import re
import subprocess
import sys

from elftools.elf.elffile import ELFFile
from elftools.elf.relocation import RelocationSection
from elftools.elf.sections import SymbolTableSection

# (pyelftools knows R_AARCH64_PREL32 but not PREL64, 260, which clang's DWARF uses)
try:
    from elftools.elf import relocation as _rel
    _h = _rel.RelocationHandler
    _r = dict(_h._RELOCATION_RECIPES_AARCH64)
    if 260 not in _r:
        _kind = type(next(iter(_r.values())))
        _r[260] = _kind(bytesize=8, has_addend=True, calc_func=_rel._reloc_calc_sym_plus_addend_pcrel)
        _h._RELOCATION_RECIPES_AARCH64 = _r
except Exception:  # (a newer pyelftools may know it)
    pass

SKIP_PREFIX = ('.debug', '.rela.debug', '.eh_frame', '.rela.eh_frame', '.llvm_addrsig', '.comment', '.note',
               '.group', '.symtab', '.strtab', '.shstrtab', '.rela', '.stack_sizes', '.llvm.')
ROOT_SECTIONS = ('.init_array', '.fini_array', '.preinit_array', '.ctors', '.dtors')
ROOT_SYMBOLS = re.compile(r'^(Java_\w+|JNI_OnLoad|JNI_OnUnload|SDL_main)$')


def cmake_sources(app):
    s = open(os.path.join(app, 'CMakeLists.txt'), encoding='utf-8').read()
    m = re.search(r'add_library\(main SHARED(.*?)\)', s, re.S)
    return m.group(1).split()


class Obj:
    def __init__(self, path, src):
        self.path, self.src = path, src
        self.f = open(path, 'rb')
        self.elf = ELFFile(self.f)
        self.secs = [(s.name, s['sh_type'], s['sh_flags'], s['sh_size']) for s in self.elf.iter_sections()]
        self.symtab = self.elf.get_section_by_name('.symtab')
        self.syms = []
        for sym in self.symtab.iter_symbols():
            self.syms.append((sym.name, sym['st_shndx'], sym['st_info']['bind'], sym['st_info']['type'],
                              sym['st_size'], sym['st_value']))
        self.relocs = collections.defaultdict(list)  # section index -> [symbol index]
        for s in self.elf.iter_sections():
            if isinstance(s, RelocationSection) and not s.name.startswith(('.rela.debug', '.rela.eh_frame')):
                target = s['sh_info']
                self.relocs[target].extend(r['r_info_sym'] for r in s.iter_relocations())
        self.groups = []
        for s in self.elf.iter_sections():
            if s['sh_type'] == 'SHT_GROUP':
                data = s.data()
                n = len(data) // 4
                words = [int.from_bytes(data[i * 4:i * 4 + 4], 'little') for i in range(n)]
                self.groups.append(words[1:])


def demangle(names):
    if not names:
        return {}
    try:
        out = subprocess.run(['c++filt'], input='\n'.join(names), capture_output=True, text=True).stdout.split('\n')
        return dict(zip(names, out))
    except OSError:
        return {n: n for n in names}


def dwarf_places(o):
    """linkage or plain name -> (file, line) for every concrete function of the object."""
    places = {}
    if not o.elf.has_dwarf_info():
        return places
    dw = o.elf.get_dwarf_info()
    for cu in dw.iter_CUs():
        lp = dw.line_program_for_CU(cu)
        files = []
        if lp:
            dirs = [d.decode() if isinstance(d, bytes) else d for d in lp['include_directory']]
            for fe in lp['file_entry']:
                name = fe.name.decode() if isinstance(fe.name, bytes) else fe.name
                d = dirs[fe.dir_index - 1] if fe.dir_index > 0 and fe.dir_index - 1 < len(dirs) else ''
                files.append(os.path.join(d, name) if d else name)
        offsets = {die.offset: die for die in cu.iter_DIEs()}

        def attr(die, name, depth=0):
            if die is None or depth > 4:
                return None
            if name in die.attributes:
                return die.attributes[name].value
            for via in ('DW_AT_specification', 'DW_AT_abstract_origin'):
                if via in die.attributes:
                    ref = die.attributes[via].value + cu.cu_offset
                    v = attr(offsets.get(ref), name, depth + 1)
                    if v is not None:
                        return v
            return None

        for die in offsets.values():
            if die.tag != 'DW_TAG_subprogram' or 'DW_AT_low_pc' not in die.attributes:
                continue
            link = attr(die, 'DW_AT_linkage_name') or attr(die, 'DW_AT_MIPS_linkage_name') or attr(die, 'DW_AT_name')
            if link is None:
                continue
            link = link.decode() if isinstance(link, bytes) else link
            fi, line = die.attributes.get('DW_AT_decl_file'), die.attributes.get('DW_AT_decl_line')
            fi = fi.value if fi else attr(die, 'DW_AT_decl_file')
            line = line.value if line else attr(die, 'DW_AT_decl_line')
            if fi is None or line is None:
                continue
            fname = files[fi - 1] if 0 < fi <= len(files) else '?'
            places.setdefault(link, (fname.replace('\\', '/'), line))
    return places


def body_end(lines, start):
    """The line where the function starting at `start` (1-based) closes its body: braces, strings and comments told."""
    depth, opened, i = 0, False, start - 1
    in_block = False
    while i < len(lines):
        s, j = lines[i], 0
        in_str = None
        while j < len(s):
            c = s[j]
            if in_block:
                if s.startswith('*/', j):
                    in_block = False
                    j += 2
                    continue
                j += 1
                continue
            if in_str:
                if c == '\\':
                    j += 2
                    continue
                if c == in_str:
                    in_str = None
                j += 1
                continue
            if s.startswith('//', j):
                break
            if s.startswith('/*', j):
                in_block = True
                j += 2
                continue
            if c == 'R' and s.startswith('R"', j):  # (raw strings: R"delim( ... )delim")
                k = s.find('(', j)
                delim = ')' + s[j + 2:k] + '"'
                rest = s[k + 1:]
                e = rest.find(delim)
                if e >= 0:
                    j = k + 1 + e + len(delim)
                    continue
                # (spans lines)
                i += 1
                while i < len(lines) and delim not in lines[i]:
                    i += 1
                s = lines[i] if i < len(lines) else ''
                j = s.find(delim) + len(delim)
                continue
            if c in '"\'':
                in_str = c
                j += 1
                continue
            if c == '{':
                depth += 1
                opened = True
            elif c == '}':
                depth -= 1
                if opened and depth == 0:
                    return i + 1
            elif c == ';' and not opened and depth == 0:
                return i + 1  # (a declaration, no body)
            j += 1
        i += 1
    return start


def main():
    args = []
    skip = False
    for a in sys.argv[1:]:
        if skip:
            skip = False
            continue
        if a in ('--why', '--json'):
            skip = True
            continue
        if not a.startswith('--'):
            args.append(a)
    quiet = '--quiet' in sys.argv
    out_json = None
    if '--json' in sys.argv:
        out_json = sys.argv[sys.argv.index('--json') + 1]
    objdir, externos, app = args[:3]
    srcs = cmake_sources(app)
    objs = []
    for src in srcs:
        p = os.path.join(objdir, src + '.o')
        if not os.path.exists(p):
            print('missing object:', p, file=sys.stderr)
            continue
        objs.append(Obj(p, src))
    wanted = set(l.strip() for l in open(externos, encoding='utf-8', errors='replace') if l.strip())

    # global definitions
    defs = collections.defaultdict(list)
    for oi, o in enumerate(objs):
        for si, (name, shndx, bind, typ, size, value) in enumerate(o.syms):
            if bind in ('STB_GLOBAL', 'STB_WEAK') and isinstance(shndx, int) and shndx > 0:
                defs[name].append((oi, shndx))

    live = set()
    work = []
    parent = {}
    current = [None]

    def mark(node):
        if node not in live:
            live.add(node)
            work.append(node)
            parent[node] = current[0]

    roots_why = collections.Counter()
    for oi, o in enumerate(objs):
        for si, (name, typ, flags, size) in enumerate(o.secs):
            if name.startswith(ROOT_SECTIONS):
                mark((oi, si))
                roots_why['constructors'] += 1
        for name, shndx, bind, typ, size, value in o.syms:
            if bind in ('STB_GLOBAL', 'STB_WEAK') and isinstance(shndx, int) and shndx > 0:
                if ROOT_SYMBOLS.match(name):
                    mark((oi, shndx))
                    roots_why['java/sdl'] += 1
                elif name in wanted:
                    mark((oi, shndx))
                    roots_why['runtime'] += 1

    group_of = {}
    for oi, o in enumerate(objs):
        for g in o.groups:
            for s in g:
                group_of[(oi, s)] = [(oi, x) for x in g]

    while work:
        oi, si = work.pop()
        current[0] = (oi, si)
        for x in group_of.get((oi, si), ()):
            mark(x)
        o = objs[oi]
        for symi in o.relocs.get(si, ()):
            name, shndx, bind, typ, size, value = o.syms[symi]
            if typ == 'STT_SECTION' or (bind == 'STB_LOCAL' and isinstance(shndx, int) and shndx > 0):
                if isinstance(shndx, int) and shndx > 0:
                    mark((oi, shndx))
                continue
            for d in defs.get(name, ()):
                mark(d)

    # what each file holds, live or not
    report = {}
    all_funcs = []
    for oi, o in enumerate(objs):
        for name, shndx, bind, typ, size, value in o.syms:
            if typ == 'STT_FUNC' and isinstance(shndx, int) and shndx > 0 and o.secs[shndx][0].startswith('.text'):
                all_funcs.append((oi, name, shndx, size, bind))
    # (a weak or inline function lives where any of its copies does)
    live_names = set(n for oi, n, sh, sz, b in all_funcs if b != 'STB_LOCAL' and (oi, sh) in live)
    dem = demangle(sorted(set(n for _, n, _, _, _ in all_funcs)))
    for oi, o in enumerate(objs):
        places = dwarf_places(o)
        src_lines = None
        srcpath = os.path.join(app, o.src)
        if os.path.exists(srcpath):
            src_lines = open(srcpath, encoding='utf-8', errors='replace').read().split('\n')
        funcs = []
        for (oj, name, shndx, size, bind) in all_funcs:
            if oj != oi:
                continue
            alive = (oi, shndx) in live or (bind != 'STB_LOCAL' and name in live_names)
            f, line = places.get(name, ('?', 0))
            end = 0
            here = f.endswith('/' + o.src) or f.endswith(o.src)
            if here and src_lines and line:
                end = body_end(src_lines, line)
            funcs.append({'name': name, 'demangled': dem.get(name, name), 'size': size, 'live': alive,
                          'file': f, 'line': line, 'end': end, 'here': here})
        report[o.src] = funcs

    whys = [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == '--why']
    if whys:
        def label(node):
            oi, si = node
            o = objs[oi]
            names = [n for (n, sh, b, t, sz, v) in o.syms if sh == si and t in ('STT_FUNC', 'STT_OBJECT')]
            nm = dem.get(names[0], names[0]) if names else o.secs[si][0]
            return '%s: %s' % (o.src, nm[:110])
        for w in whys:
            hits = [(oi, sh) for (oi, n, sh, sz, b) in all_funcs if w in dem.get(n, n) and (oi, sh) in live]
            for h in hits[:6]:
                print('why', w)
                node, k = h, 0
                while node is not None and k < 30:
                    print('   <-', label(node))
                    node = parent.get(node)
                    k += 1
    if out_json:
        json.dump(report, open(out_json, 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
    if not quiet:
        print('roots:', dict(roots_why))
        print('%-48s %6s %6s %9s %9s %7s' % ('file', 'funcs', 'live', 'live B', 'dead B', 'dead L'))
        for src, funcs in report.items():
            here = [f for f in funcs if f['here']]
            lv = [f for f in here if f['live']]
            dd = [f for f in here if not f['live']]
            dead_lines = sum(max(0, f['end'] - f['line'] + 1) for f in dd if f['end'])
            print('%-48s %6d %6d %9d %9d %7d' % (src, len(here), len(lv), sum(f['size'] for f in lv),
                                                 sum(f['size'] for f in dd), dead_lines))


if __name__ == '__main__':
    main()
