#!/usr/bin/env python3
# version.json de una versión: lo que lee la app para saber que salió y para bajarla e instalarla ella misma
# (ZaxOficial.java). Va en la rama main del repositorio; el APK, en la release «v<nombre>» con este mismo nombre de
# archivo.   uso: hacer_version.py <apk> <código interno> <nombre> ["notas en español"] ["notes in English"] > version.json
import hashlib, json, os, sys
apk, code, name = sys.argv[1], int(sys.argv[2]), sys.argv[3]
es = sys.argv[4] if len(sys.argv) > 4 else 'Primera versión pública de MH4U-Project Zax.'
en = sys.argv[5] if len(sys.argv) > 5 else 'First public version of MH4U-Project Zax.'
archivo = 'MH4U-Project-Zax-%s.apk' % name
assert os.path.basename(apk) == archivo, 'el APK debe llamarse ' + archivo
datos = open(apk, 'rb').read()
print(json.dumps({'code': code, 'name': name, 'notes_es': es, 'notes_en': en,
                  'apk': 'https://github.com/ZaxParra22/MH4U-Project-Zax/releases/download/v%s/%s' % (name, archivo),
                  'sha256': hashlib.sha256(datos).hexdigest(), 'size': len(datos), 'engine': '0.1.0'}, ensure_ascii=False, indent=2))
