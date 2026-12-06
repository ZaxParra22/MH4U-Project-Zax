#!/usr/bin/env python3
"""MH4U-Project Zax: el XML binario de Android (AndroidManifest.xml dentro de un APK), leído y escrito por nosotros.

    python3 zax_axml.py leer  AndroidManifest.xml          -> el XML en texto, con los atributos de android: por nombre
    python3 zax_axml.py hacer manifiesto.xml salida.bin    -> el binario que Android lee, desde nuestro texto

El texto que acepta `hacer` es XML corriente. Los valores de los atributos se escriben como en un manifiesto de Gradle:
  - "true"/"false"                    booleano
  - "@0x7f010000"                     referencia a un recurso por su número (resources.arsc)
  - "0x..." o un número               entero (con tipo:int si hace falta forzarlo; ver TIPOS)
  - cualquier otro texto              cadena
Los atributos de android: llevan su número de recurso del sistema (ANDROID_IDS), que es como Android los reconoce.
"""
import struct
import sys
import os
import xml.etree.ElementTree as ET

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

ANDROID_NS = 'http://schemas.android.com/apk/res/android'

# Los números de recurso de los atributos de android: (android.R.attr de API 35, sacados de android.jar)
from zax_android_attrs import ANDROID_IDS  # noqa: E402

# (los que android.jar no publica pero que aapt2 escribe en todo manifiesto: el SDK con que se compiló la app)
ANDROID_IDS = dict(ANDROID_IDS, compileSdkVersion=0x01010572, compileSdkVersionCodename=0x01010573)
RES_NAMES = {v: k for k, v in ANDROID_IDS.items()}

# Atributos que Android lee como entero aunque el texto parezca otra cosa, o enums con nombre
ENUMS = {
    'screenOrientation': {'unspecified': -1, 'landscape': 0, 'portrait': 1, 'user': 2, 'behind': 3, 'sensor': 4,
                          'nosensor': 5, 'sensorLandscape': 6, 'sensorPortrait': 7, 'reverseLandscape': 8,
                          'reversePortrait': 9, 'fullSensor': 10, 'userLandscape': 11, 'userPortrait': 12,
                          'fullUser': 13, 'locked': 14},
    'launchMode': {'standard': 0, 'singleTop': 1, 'singleTask': 2, 'singleInstance': 3, 'singleInstancePerTask': 4},
    'installLocation': {'auto': 0, 'internalOnly': 1, 'preferExternal': 2},
    'appCategory': {'game': 0, 'audio': 1, 'video': 2, 'image': 3, 'social': 4, 'news': 5, 'maps': 6, 'productivity': 7},
}
FLAGS = {
    'configChanges': {'mcc': 0x1, 'mnc': 0x2, 'locale': 0x4, 'touchscreen': 0x8, 'keyboard': 0x10,
                      'keyboardHidden': 0x20, 'navigation': 0x40, 'orientation': 0x80, 'screenLayout': 0x100,
                      'uiMode': 0x200, 'screenSize': 0x400, 'smallestScreenSize': 0x800, 'density': 0x1000,
                      'layoutDirection': 0x2000, 'colorMode': 0x4000, 'grammaticalGender': 0x8000,
                      'fontWeightAdjustment': 0x10000000, 'fontScale': 0x40000000},
    'foregroundServiceType': {'dataSync': 0x1, 'mediaPlayback': 0x2, 'phoneCall': 0x4, 'location': 0x8,
                              'connectedDevice': 0x10, 'mediaProjection': 0x20, 'camera': 0x40, 'microphone': 0x80,
                              'health': 0x100, 'remoteMessaging': 0x200, 'systemExempted': 0x400, 'shortService': 0x800,
                              'specialUse': 0x40000000},
    'windowSoftInputMode': {'stateUnspecified': 0, 'stateUnchanged': 1, 'stateHidden': 2, 'stateAlwaysHidden': 3,
                            'stateVisible': 4, 'stateAlwaysVisible': 5, 'adjustUnspecified': 0, 'adjustResize': 0x10,
                            'adjustPan': 0x20, 'adjustNothing': 0x30},
}

T_NULL, T_REF, T_STRING, T_FLOAT, T_DEC, T_HEX, T_BOOL = 0x00, 0x01, 0x03, 0x04, 0x10, 0x11, 0x12


# ---------------------------------------------------------------- leer

def _cadenas(b, off):
    hs = struct.unpack_from('<H', b, off + 2)[0]
    n, _, flags, inicio, _ = struct.unpack_from('<IIIII', b, off + 8)
    utf8 = bool(flags & 0x100)
    desp = struct.unpack_from('<%dI' % n, b, off + hs)
    out = []
    for o in desp:
        p = off + inicio + o
        if utf8:
            k = b[p]; p += 1
            if k & 0x80: p += 1
            m = b[p]; p += 1
            if m & 0x80: m = ((m & 0x7f) << 8) | b[p]; p += 1
            out.append(b[p:p + m].decode('utf8'))
        else:
            m = struct.unpack_from('<H', b, p)[0]; p += 2
            if m & 0x8000: m = ((m & 0x7fff) << 16) | struct.unpack_from('<H', b, p)[0]; p += 2
            out.append(b[p:p + 2 * m].decode('utf-16le'))
    return out


def leer(b):
    """El XML binario como texto (con sangría), y la lista de (elemento, atributos) para comprobar."""
    tipo, hs, total = struct.unpack_from('<HHI', b, 0)
    assert tipo == 0x0003, 'no es XML binario de Android'
    off, cad, mapa = hs, [], []
    lineas, nivel, nodos = [], 0, []
    while off < len(b):
        t, h, sz = struct.unpack_from('<HHI', b, off)
        if t == 0x0001:
            cad = _cadenas(b, off)
        elif t == 0x0180:
            mapa = list(struct.unpack_from('<%dI' % ((sz - h) // 4), b, off + h))
        elif t == 0x0102:
            ns, nombre = struct.unpack_from('<iI', b, off + 16)
            ainicio, atam, acuenta = struct.unpack_from('<HHH', b, off + 24)
            atrs = []
            for i in range(acuenta):
                a = off + 16 + ainicio + i * atam
                ans, anombre, cruda, vtam, _, vtipo, vdato = struct.unpack_from('<iIiHBBI', b, a)
                rid = mapa[anombre] if anombre < len(mapa) else None
                n = cad[anombre] or RES_NAMES.get(rid, '?')
                pref = 'android:' if ans >= 0 and cad[ans] == ANDROID_NS else ''
                if vtipo == T_STRING: v = cad[vdato]
                elif vtipo == T_BOOL: v = 'true' if vdato else 'false'
                elif vtipo == T_REF: v = '@0x%08x' % vdato
                elif vtipo == T_HEX: v = '0x%x' % vdato
                elif vtipo == T_DEC: v = str(struct.unpack('<i', struct.pack('<I', vdato))[0])
                else: v = 'tipo%d:0x%x' % (vtipo, vdato)
                atrs.append((pref + n, v))
            lineas.append('  ' * nivel + '<' + cad[nombre] + ''.join(' %s="%s"' % kv for kv in atrs) + '>')
            nodos.append((cad[nombre], atrs))
            nivel += 1
        elif t == 0x0103:
            nivel -= 1
            lineas.append('  ' * nivel + '</' + cad[struct.unpack_from('<iI', b, off + 16)[1]] + '>')
        off += sz
    return '\n'.join(lineas), nodos


# ---------------------------------------------------------------- hacer

# Atributos de android: que son texto aunque parezcan un número («15», «1»)
TEXTOS = {'name', 'versionName', 'compileSdkVersionCodename', 'process', 'taskAffinity', 'permission', 'authorities',
          'scheme', 'host', 'path', 'pathPrefix', 'pathPattern', 'mimeType', 'label', 'description'}


def _valor(nombre_local, es_android, texto):
    """(tipo, dato, cadena cruda o None) de un atributo, como los tipa aapt2."""
    if es_android and nombre_local in ENUMS and texto in ENUMS[nombre_local]:
        return T_DEC, ENUMS[nombre_local][texto] & 0xffffffff, None
    if es_android and nombre_local in FLAGS:
        partes = texto.split('|')
        if all(p in FLAGS[nombre_local] for p in partes):
            v = 0
            for p in partes: v |= FLAGS[nombre_local][p]
            return T_HEX, v, None
    if es_android and nombre_local in TEXTOS and not texto.startswith('@'):
        return T_STRING, None, texto
    if texto in ('true', 'false'):
        return T_BOOL, 0xffffffff if texto == 'true' else 0, None
    if texto.startswith('@0x'):
        return T_REF, int(texto[1:], 16), None
    if texto.startswith('0x'):
        return T_HEX, int(texto, 16), None
    if texto.lstrip('-').isdigit():
        return T_DEC, int(texto) & 0xffffffff, None
    return T_STRING, None, texto


def hacer(texto_xml):
    """Nuestro manifiesto en texto -> el XML binario de Android (cadenas en UTF-16, como las escribe aapt)."""
    raiz = ET.fromstring(texto_xml)
    # Las cadenas: primero los nombres de atributos de android: con número de recurso (en el orden del mapa), luego el resto
    con_id, resto = [], []

    def ver(e):
        for k in e.attrib:
            if k.startswith('{' + ANDROID_NS + '}'):
                n = k.split('}')[1]
                if n not in ANDROID_IDS: raise SystemExit('atributo de android: sin número conocido: ' + n)
                if n not in con_id: con_id.append(n)
        for h in e: ver(h)
    ver(raiz)
    con_id.sort(key=lambda n: ANDROID_IDS[n])
    cadenas = list(con_id)

    def idx(s):
        if s not in cadenas: cadenas.append(s)
        return cadenas.index(s)
    idx('android'); idx(ANDROID_NS)

    def recorrer(e):
        idx(e.tag)
        for k, v in e.attrib.items():
            if not k.startswith('{'): idx(k)
            n = k.split('}')[1] if k.startswith('{') else k
            t, d, s = _valor(n, k.startswith('{'), v)
            if t == T_STRING: idx(v)
        for h in e: recorrer(h)
    recorrer(raiz)

    trozos = []
    # namespace
    ns_ini = struct.pack('<HHIIIii', 0x0100, 16, 24, 1, 0xffffffff, idx('android'), idx(ANDROID_NS))
    trozos.append(ns_ini)
    linea = [2]

    def elemento(e):
        atrs = []
        for k, v in e.attrib.items():
            es_android = k.startswith('{' + ANDROID_NS + '}')
            n = k.split('}')[1] if k.startswith('{') else k
            t, d, s = _valor(n, es_android, v)
            if t == T_STRING: d = idx(v)
            atrs.append((idx(ANDROID_NS) if es_android else -1, idx(n), idx(v) if t == T_STRING else -1, t, d,
                         ANDROID_IDS.get(n, 0xffffffff) if es_android else 0xffffffff))
        # Android busca los atributos por su número de recurso: van ordenados por él (los que no tienen, después)
        atrs.sort(key=lambda a: (a[5], a[1]))
        cuerpo = struct.pack('<iIHHHHHH', -1, idx(e.tag), 20, 20, len(atrs), 0, 0, 0)
        for ans, an, cruda, t, d, _ in atrs:
            cuerpo += struct.pack('<iIiHBBI', ans, an, cruda, 8, 0, t, d & 0xffffffff)
        trozos.append(struct.pack('<HHIIi', 0x0102, 16, 16 + len(cuerpo), linea[0], -1) + cuerpo)
        linea[0] += 1
        for h in e: elemento(h)
        trozos.append(struct.pack('<HHIIiiI', 0x0103, 16, 24, linea[0], -1, -1, idx(e.tag)))
        linea[0] += 1

    elemento(raiz)
    trozos.append(struct.pack('<HHIIiii', 0x0101, 16, 24, linea[0], -1, idx('android'), idx(ANDROID_NS)))

    # el conjunto de cadenas (UTF-16)
    datos, desp = b'', []
    for s in cadenas:
        desp.append(len(datos))
        u = s.encode('utf-16le')
        n = len(u) // 2
        datos += (struct.pack('<HH', 0x8000 | (n >> 16), n & 0xffff) if n > 0x7fff else struct.pack('<H', n)) + u + b'\0\0'
    while len(datos) % 4: datos += b'\0'
    cab = 28 + 4 * len(cadenas)
    pool = struct.pack('<HHIIIIII', 0x0001, 28, cab + len(datos), len(cadenas), 0, 0, cab, 0)
    pool += b''.join(struct.pack('<I', o) for o in desp) + datos
    mapa = struct.pack('<HHI', 0x0180, 8, 8 + 4 * len(con_id)) + b''.join(struct.pack('<I', ANDROID_IDS[n]) for n in con_id)
    cuerpo = pool + mapa + b''.join(trozos)
    return struct.pack('<HHI', 0x0003, 8, 8 + len(cuerpo)) + cuerpo


if __name__ == '__main__':
    if sys.argv[1] == 'leer':
        print(leer(open(sys.argv[2], 'rb').read())[0])
    elif sys.argv[1] == 'hacer':
        open(sys.argv[3], 'wb').write(hacer(open(sys.argv[2], encoding='utf-8').read()))
    else:
        raise SystemExit(__doc__)
