#!/usr/bin/env python3
"""Keeps the version shown on this repository's page in step with version.json.

When version.json changes (a new version is published), this rewrites:
  - the pill of the Android button      media/android.png   «Available · X»
  - the pills of the cover              media/portada.png   «Version X», «Motor Zax Y»
  - the version written in README.md    (download name, status lines, credits heading)
  - the «What's new» lines of README.md (the notes of version.json, English and Spanish)

Run by .github/workflows/version.yml. By hand:  python3 tools/version_art.py [--force]
MH4U-Project Zax, by Zax (github.com/ZaxParra22).
"""
import json
import os
import re
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENGINE = '0.1.0'                     # Motor Zax's version when version.json has no "engine"
INK, PAPER, LINE = (245, 245, 245), (8, 8, 8), (102, 102, 102)
CARD = (25, 25, 25)                  # the Android button's own background
FONTS = (
    '/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF/Roboto-Bold.ttf',
    '/usr/share/fonts/truetype/roboto/hinted/Roboto-Bold.ttf',
    '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf',
)
H = 66                               # a pill's height in these pictures (they are drawn at twice their size)
PAD = 33                             # from a pill's edge to its text
GAP = 20                             # between two pills of a row
SIZE = 32                            # the text's size


def font():
    for path in FONTS:
        if os.path.isfile(path):
            return ImageFont.truetype(path, SIZE)
    raise SystemExit('no font found: install fonts-roboto-unhinted')


def pill(image, x, y, text, filled, face):
    """One pill at (x, y): white with dark text when filled, outlined otherwise. Returns where it ends."""
    width = int(round(ImageDraw.Draw(image).textlength(text, font=face))) + 2 * PAD
    k = 4                                                           # drawn four times larger, then reduced: clean edges
    shape = Image.new('RGBA', (width * k, H * k), (0, 0, 0, 0))
    ImageDraw.Draw(shape).rounded_rectangle(
        (0, 0, width * k - 1, H * k - 1), radius=H * k // 2,
        fill=INK if filled else PAPER, outline=INK if filled else LINE, width=3 * k)
    shape = shape.resize((width, H), Image.LANCZOS)
    image.paste(shape, (x, y), shape)
    ImageDraw.Draw(image).text((x + PAD, y + H // 2 + 1), text, font=face, fill=PAPER if filled else INK, anchor='lm')
    return x + width


def android(version, face):
    path = os.path.join(ROOT, 'media', 'android.png')
    image = Image.open(path).convert('RGBA')
    ImageDraw.Draw(image).rectangle((40, 264, 607, 344), fill=CARD + (255,))     # the old pill, away
    pill(image, 46, 272, 'Available · ' + version, True, face)
    image.save(path, optimize=True)


def cover(version, engine, face):
    path = os.path.join(ROOT, 'media', 'portada.png')
    image = Image.open(path).convert('RGB')
    ImageDraw.Draw(image).rectangle((704, 482, 1912, 564), fill=PAPER)            # the old row of pills, away
    x = pill(image, 712, 490, 'Version ' + version, True, face) + GAP
    # (12-12-2026, Zax: «no hagas mención al motor») the cover shows the port's version and its languages only
    pill(image, x, 490, 'English · Español', False, face)
    image.save(path, optimize=True)


NUMBER = r'\d+(?:\.\d+)+[a-z]?'  # (0.0.5a: a letter after the numbers is a version too)
README_RULES = (
    (r'(Available · )' + NUMBER, r'\g<1>{v}'),
    (r'(Android: available, )' + NUMBER, r'\g<1>{v}'),
    (r'(MH4U-Project-Zax-)' + NUMBER + r'(\.apk)', r'\g<1>{v}\g<2>'),
    (r'(MH4U-Project Zax )' + NUMBER + r'( · Motor Zax )' + NUMBER, r'\g<1>{v}\g<2>{e}'),
    (r'(alt="MH4U-Project Zax )' + NUMBER, r'\g<1>{v}'),
    (r'(\*\*Android\*\* disponible \()' + NUMBER + r'(\))', r'\g<1>{v}\g<2>'),
    (r"(What's new in )" + NUMBER, r'\g<1>{v}'),
    (r'(Novedades de la )' + NUMBER, r'\g<1>{v}'),
)
STATE = r'<!-- page: (.*?) -->'      # what the pictures show now: «version · engine»


def plain(note):
    """A note of version.json as one safe line of the README."""
    note = ' '.join(str(note or '').split())
    return note.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')


def readme(version, engine, notes):
    """Writes the version, the engine and the notes into README.md. Returns what the pictures showed before."""
    path = os.path.join(ROOT, 'README.md')
    with open(path, encoding='utf-8', newline='') as f:
        text = f.read()
    found = re.search(STATE, text)
    before = found.group(1) if found else ''
    for pattern, put in README_RULES:
        text = re.sub(pattern, put.format(v=version, e=engine), text)
    for tongue, note in notes.items():
        if note:
            text = re.sub(r'(<!--notes-%s-->).*?(<!--/notes-%s-->)' % (tongue, tongue),
                          lambda m, note=note: m.group(1) + plain(note) + m.group(2), text, flags=re.S)
    state = '<!-- page: %s · %s -->' % (version, engine)
    text = re.sub(STATE, state, text) if found else text.rstrip('\n') + '\n\n' + state + '\n'
    with open(path, 'w', encoding='utf-8', newline='') as f:
        f.write(text)
    return before


def main():
    with open(os.path.join(ROOT, 'version.json'), encoding='utf-8') as f:
        data = json.load(f)
    version = str(data['name']).strip()
    engine = str(data.get('engine') or ENGINE).strip()
    for what, value in (('name', version), ('engine', engine)):
        if not re.fullmatch(NUMBER, value):
            raise SystemExit('version.json: "%s" is not a version: %r' % (what, value))
    before = readme(version, engine, {'en': data.get('notes_en'), 'es': data.get('notes_es')})
    now = '%s · %s' % (version, engine)
    if before == now and '--force' not in sys.argv:
        print('the pictures already show', now)
        return
    face = font()
    android(version, face)
    cover(version, engine, face)
    print('the page shows', now, '(it showed %s)' % (before or 'none'))


if __name__ == '__main__':
    main()
