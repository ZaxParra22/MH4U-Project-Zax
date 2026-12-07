#!/usr/bin/env python3
"""Writes version.json from a published release: what the app reads to know that a version is out and to fetch it.

Given the folder where the release was fetched (release.json, from «gh release view», and its .apk), it takes:
  - code and name     from the APK itself (its manifest: versionCode and versionName)
  - sha256 and size   from the APK's bytes
  - apk               the address of that file in the release
  - notes_en / _es    from the release's text: the first line under «English» and under «Español» (or a line
                      «EN: …» and a line «ES: …», or its first two paragraphs)
  - engine            «Motor Zax X» in the release's text, or the one version.json already had

Run by .github/workflows/version.yml. By hand:  python3 tools/version_json.py <folder>
MH4U-Project Zax, by Zax (github.com/ZaxParra22).
"""
import hashlib
import json
import os
import re
import struct
import sys
import urllib.parse
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REPOSITORY = os.environ.get('GITHUB_REPOSITORY') or 'ZaxParra22/MH4U-Project-Zax'
PACKAGE = 'com.mh4u.projectzax'
ENGINE = '0.1.0'                     # Motor Zax's version when nothing else says it
NUMBER = r'\d+(?:\.\d+)+[a-z]?'  # (0.0.5a: a letter after the numbers is a version too)
LONGEST = 160                        # the app shows this much of a note
TONGUES = {'en': 'en', 'english': 'en', 'es': 'es', 'español': 'es', 'espanol': 'es', 'spanish': 'es'}


def manifest(apk):
    """versionCode, versionName and package, read from the APK's own (binary) AndroidManifest.xml."""
    with zipfile.ZipFile(apk) as z:
        raw = z.read('AndroidManifest.xml')

    def u16(at):
        return struct.unpack_from('<H', raw, at)[0]

    def u32(at):
        return struct.unpack_from('<I', raw, at)[0]

    if u16(0) != 0x0003:
        raise SystemExit('AndroidManifest.xml is not binary XML')
    strings, ids, out = [], [], {}
    at = u16(2)
    while at + 8 <= len(raw):
        kind, head, size = u16(at), u16(at + 2), u32(at + 4)
        if size < 8:
            break
        if kind == 0x0001:                                           # the strings
            count, flags, start = u32(at + 8), u32(at + 16), u32(at + 20)
            for i in range(count):
                p = at + start + u32(at + head + 4 * i)
                if flags & 0x100:                                    # UTF-8
                    p += 2 if raw[p] & 0x80 else 1
                    n = raw[p]
                    if n & 0x80:
                        n, p = ((n & 0x7f) << 8) | raw[p + 1], p + 1
                    p += 1
                    strings.append(raw[p:p + n].decode('utf-8', 'replace'))
                else:                                                # UTF-16
                    n = u16(p)
                    p += 2
                    if n & 0x8000:
                        n, p = ((n & 0x7fff) << 16) | u16(p), p + 2
                    strings.append(raw[p:p + 2 * n].decode('utf-16-le', 'replace'))
        elif kind == 0x0180:                                         # the attributes' own numbers
            ids = [u32(at + head + 4 * i) for i in range((size - head) // 4)]
        elif kind == 0x0102:                                         # an element opens
            ext = at + head
            if strings[u32(ext + 4)] == 'manifest':
                first, each, count = u16(ext + 8), u16(ext + 10), u16(ext + 12)
                for i in range(count):
                    a = ext + first + each * i
                    name, text, sort, data = u32(a + 4), u32(a + 8), raw[a + 15], u32(a + 16)
                    number = ids[name] if name < len(ids) else 0
                    label = strings[name] if name < len(strings) else ''
                    value = strings[data] if sort == 0x03 else (strings[text] if text != 0xffffffff else str(data))
                    if number == 0x0101021b or label == 'versionCode':
                        out['code'] = int(data if sort != 0x03 else value)
                    elif number == 0x0101021c or label == 'versionName':
                        out['name'] = value.strip()
                    elif label == 'package':
                        out['package'] = value.strip()
                return out
        at += size
    return out


def clean(text):
    """A paragraph of the release's text as one plain line, no longer than the app shows."""
    text = re.sub(r'[*_`#>]+', '', text)
    text = re.sub(r'^\s*[-+]\s+', '', text)
    text = ' '.join(text.split())
    if len(text) > LONGEST:
        text = text[:LONGEST - 1].rsplit(' ', 1)[0].rstrip(' ,;:') + '…'
    return text


def notes(body):
    """The notes in English and in Spanish, from the release's text."""
    body = body.replace('\r', '')
    found, tongue = {}, ''
    for line in body.split('\n'):
        marked = re.match(r'(?i)^\W*(EN|ES)\W*:\s*(.+)$', line)
        if marked:
            found.setdefault(marked.group(1).lower(), clean(marked.group(2)))
            continue
        text = clean(line)
        if text.lower().rstrip(':') in TONGUES:                      # a heading: «English», «Español»
            tongue = TONGUES[text.lower().rstrip(':')]
        elif text and tongue and tongue not in found:                # the first line under that heading
            found[tongue] = text
    if not found:
        paragraphs = [p for p in (clean(b) for b in re.split(r'\n\s*\n', body)) if p]
        if paragraphs:
            found = {'en': paragraphs[0], 'es': paragraphs[1] if len(paragraphs) > 1 else paragraphs[0]}
    return found.get('en') or found.get('es') or '', found.get('es') or found.get('en') or ''


def main():
    folder = sys.argv[1]
    with open(os.path.join(folder, 'release.json'), encoding='utf-8') as f:
        release = json.load(f)
    tag = release['tagName']
    if release.get('isDraft') or release.get('isPrerelease'):
        print(tag, 'is a draft or a pre-release: version.json stays as it is')
        return
    apks = sorted(n for n in os.listdir(folder) if n.lower().endswith('.apk'))
    if len(apks) != 1:
        raise SystemExit('%s must carry exactly one .apk (it has %d)' % (tag, len(apks)))
    apk = os.path.join(folder, apks[0])
    inside = manifest(apk)
    if not inside.get('code') or not re.fullmatch(NUMBER, inside.get('name', '')):
        raise SystemExit('%s: no versionCode / versionName in its manifest: %r' % (apks[0], inside))
    if inside.get('package', PACKAGE) != PACKAGE:
        raise SystemExit('%s is another app: %s' % (apks[0], inside['package']))

    path = os.path.join(ROOT, 'version.json')
    old = {}
    if os.path.isfile(path):
        with open(path, encoding='utf-8') as f:
            old = json.load(f)
    if inside['code'] < int(old.get('code') or 0):
        raise SystemExit('%s is older (code %d) than the published one (code %d): version.json stays'
                         % (apks[0], inside['code'], old['code']))

    with open(apk, 'rb') as f:
        data = f.read()
    body = release.get('body') or ''
    en, es = notes(body)
    if not en and old.get('name') == inside['name']:
        en, es = old.get('notes_en', ''), old.get('notes_es', '')
    engine = re.search(r'Motor Zax\s+v?(' + NUMBER + ')', body)
    new = {
        'code': inside['code'],
        'name': inside['name'],
        'notes_es': es or 'Versión %s.' % inside['name'],
        'notes_en': en or 'Version %s.' % inside['name'],
        'apk': 'https://github.com/%s/releases/download/%s/%s'
               % (REPOSITORY, urllib.parse.quote(tag), urllib.parse.quote(apks[0])),
        'sha256': hashlib.sha256(data).hexdigest(),
        'size': len(data),
        'engine': engine.group(1) if engine else str(old.get('engine') or ENGINE),
    }
    with open(path, 'w', encoding='utf-8', newline='') as f:
        f.write(json.dumps(new, ensure_ascii=False, indent=2) + '\n')
    print('version.json: %s, code %d, %d bytes, %s' % (new['name'], new['code'], new['size'], new['sha256']))


if __name__ == '__main__':
    main()
