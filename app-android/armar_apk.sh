#!/bin/sh
# MH4U-Project Zax 0.0.1, la versión pública (antes, las entregas internas 0.2.0-beta; Zax, 29-11-2026: «estamos regresando al alpha pero en este caso se llamará beta»): el alpha 0.4.75 con su motor, el Java de hoy y lo nuevo. Antes, 0.4.75 (Zax: «consigue el cero», «mejorando cada código»; antes 0.4.74: «quiero mi base apk»): el APK
# armado desde NUESTRA base, no reempaquetando uno anterior: nuestro manifiesto (base-apk/AndroidManifest.xml -> herramientas/zax_axml.py), nuestros
# recursos (herramientas/zax_arsc.py), el DEX solo de nuestras fuentes (estuche/src: todo en com.mh4u.projectzax) y
# del Java de SDL 3.4.18 con nuestros dos cambios (herramientas/zax_sdl_java.py), libmain.so (Motor Zax 0.1.0) con sus dos
# lanzadores (libzaxpy.so, libzaxzig.so) y los cuatro ganchos de libadrenotools compilados en la PC de Zax, el
# libSDL3.so que compilamos de SDL 3.4.18, y los assets nuestros con el recompilador (assets/recompilar). Prueba privada.
#   uso: armar_apk.sh <carpeta con los .so de build\motor de la PC>
set -e
# (0.0.1 · repositorio) W es la carpeta de este guion. La llave y las herramientas de fuera se dan por el entorno:
# ZAX_KEYSTORE, ZAX_KS_PASS, ZAX_KEY_ALIAS, ZAX_KEY_PASS (la firma) y APKSIGNER_JAR, ANDROID_JAR, D8_JAR (el SDK de Android).
W=${W:-$(cd "$(dirname "$0")" && pwd)}; OUT=${OUT:-$W/entrega}; LIBS="$1"; export W
APKSIGNER=${APKSIGNER_JAR:?falta APKSIGNER_JAR (build-tools/36.0.0/lib/apksigner.jar)}
KS=${ZAX_KEYSTORE:?falta ZAX_KEYSTORE (tu llave de firma)}; KS_PASS=${ZAX_KS_PASS:?falta ZAX_KS_PASS}
KEY_ALIAS=${ZAX_KEY_ALIAS:?falta ZAX_KEY_ALIAS}; KEY_PASS=${ZAX_KEY_PASS:-$KS_PASS}
VER=${VER:-$(sed -n 's/^#define ZAX_APP_VERSION "\(.*\)"/\1/p' "$W/../Project-ZAX-port/motor/app_native/zax_version.h")}; COD=${COD:-89}  # (0.0.2: by default the version the engine says, zax_version.h)
#  # (Zax, 6-12-2026: «todo el avance ahora pasa a ser MH4U-Project-Zax ver0.0.1»)
NAME=${NAME:-MH4U-Project-Zax-$VER}  # (0.0.1: el APK se llama como la versión, sin «beta» ni «prueba privada»)
[ -d "$LIBS" ] || { echo "uso: armar_apk.sh <carpeta con libmain.so, libzaxpy.so, libzaxzig.so y los ganchos>"; exit 1; }
mkdir -p $OUT
echo "== lo que la app pide llega al motor (herramientas/comprobar_conexiones.py)"
python3 $W/../herramientas/comprobar_conexiones.py
echo "== las librerías de la PC, comprobadas con su librerias.txt"
python3 - "$LIBS" <<'PY'
import hashlib, os, sys
d = sys.argv[1]
lista = dict(l.split()[:2] for l in open(os.path.join(d, 'librerias.txt'), encoding='latin-1') if len(l.split()) >= 2)
for n, h in sorted(lista.items()):
    real = hashlib.sha256(open(os.path.join(d, n), 'rb').read()).hexdigest()
    assert real == h.lower(), (n, real, h)
    print(' ', n, real[:16])
assert len(lista) == 7, lista
PY
# (0.5.0) el Java de SDL del DEX es el de la 3.4.20: su libSDL3.so es el que compila COMPILAR-MOTOR.bat (build\motor050),
# copiado a base-apk/lib; con el de la 3.4.18 la app no arrancaría (SDLActivity compara las dos versiones)
[ -f $W/base-apk/lib/libSDL3.so ] && strings $W/base-apk/lib/libSDL3.so | grep -q "SDL-release-3.4.20" || {
  echo "falta el libSDL3.so 3.4.20 en base-apk/lib: cópialo de build\motor050 de la PC (COMPILAR-MOTOR.bat)"; exit 1; }
cp $W/base-apk/lib/libSDL3.so "$LIBS/libSDL3.so"
echo "== el DEX"
sh $W/estuche/armar_dex.sh $W/outb020 >/dev/null
echo "== los assets: los del alpha (su recompilador, su id y sus licencias), con la versión de hoy en los créditos"
A=$W/outb020/assets; rm -rf $A; cp -r $W/base-apk/assets $A
python3 - $A/creditos.html "$VER" <<'PYC'
import sys,re
p,v=sys.argv[1:3]; s=open(p,encoding="utf-8").read()
n=len(re.findall(r"MH4U-Project Zax 0\.4\.75-alpha",s)); assert n>=1,n
open(p,"w",encoding="utf-8").write(s.replace("MH4U-Project Zax 0.4.75-alpha","MH4U-Project Zax "+v))
print("  créditos:",n,"menciones de la versión puestas al día")
PYC
echo "== el APK"
rm -f $OUT/$NAME-sin-firmar.apk $OUT/$NAME.apk
# (0.0.5, Zax: «en las versiones que subas al GitHub que no tenga telemetría ni el debug activo, ya que quita rendimiento
# en segundo plano») la app sale sin «depurable»: ZAX_DEPURABLE=1 solo para un APK de prueba que no se publica
DEPURABLE=""; [ "${ZAX_DEPURABLE:-0}" = "1" ] && DEPURABLE="--depurable"
python3 $W/herramientas/zax_apk.py $OUT/$NAME-sin-firmar.apk --version $VER --codigo $COD $DEPURABLE \
  --manifiesto $W/base-apk/AndroidManifest.xml --icono $W/base-apk/res/drawable/zax_app.png --dex $W/outb020/dex/classes.dex \
  --libs "$LIBS" --assets $A
echo "== firmar (la misma llave de siempre)"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
java -jar "$APKSIGNER" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --ks-key-alias "$KEY_ALIAS" --key-pass "pass:$KEY_PASS" --v4-signing-enabled false --out $OUT/$NAME.apk $OUT/$NAME-sin-firmar.apk
java -jar "$APKSIGNER" verify --verbose --print-certs $OUT/$NAME.apk | grep -E "Verified using|SHA-256 digest|Verifies" | head -8
rm -f $OUT/$NAME-sin-firmar.apk
echo "== lo que Android lee de él (aapt de Android 14)"
[ -x /tmp/aapt/aapt.sh ] && /tmp/aapt/aapt.sh dump badging $OUT/$NAME.apk | grep -E "^package|sdkVersion|application-label:|application-debuggable|launchable" || true
echo "== comprobaciones"
# (VERMOTOR: la versión que dice el motor por dentro; es la de la app salvo en una candidata de prueba armada con el motor
# aún sin compilar de nuevo)
python3 - "$OUT/$NAME.apk" "$LIBS" "${VERMOTOR:-$VER}" <<'PY'
import sys, zipfile, hashlib, os, subprocess, tempfile, re
sys.path.insert(0, os.path.join(os.environ['W'], 'herramientas'))
import dex_nativos, zax_axml
apk, libs, ver = sys.argv[1:4]
z = zipfile.ZipFile(apk)
assert z.testzip() is None
nombres = z.namelist()
d = z.read('classes.dex')
# 1) las librerías son las de la PC, y SDL el nuestro de siempre
for n in ('libmain.so', 'libzaxpy.so', 'libzaxzig.so', 'libhook_impl.so', 'libmain_hook.so', 'libfile_redirect_hook.so', 'libgsl_alloc_hook.so', 'libSDL3.so'):
    assert z.read('lib/arm64-v8a/' + n) == open(os.path.join(libs, n), 'rb').read(), n
assert not any(n.endswith(('libpyrun.so', 'libzigcc.so')) for n in nombres)
# 2) cada método native del DEX tiene su función en las librerías (de nombre, por readelf)
def exportados(datos):
    with tempfile.NamedTemporaryFile(suffix='.so', delete=False) as f: f.write(datos); p = f.name
    s = subprocess.run(['readelf', '-Ws', '--dyn-syms', p], capture_output=True, text=True).stdout; os.unlink(p)
    return {l.split()[7].split('@')[0] for l in s.splitlines() if len(l.split()) >= 8 and l.split()[6] != 'UND'}
hay = set()
for n in nombres:
    if n.startswith('lib/arm64-v8a/') and n.endswith('.so'): hay |= exportados(z.read(n))
with tempfile.NamedTemporaryFile(suffix='.dex', delete=False) as f: f.write(d); dp = f.name
nat = sorted({j for _, _, j in dex_nativos.natives(dp)}); os.unlink(dp)
# (SDL 3.4.20 no exporta sus Java_*: su JNI_OnLoad los registra con RegisterNatives; basta con que libSDL3.so exporte
# JNI_OnLoad y lleve la clase y el nombre de cada método en sus tablas)
sdl = z.read('lib/arm64-v8a/libSDL3.so'); assert 'JNI_OnLoad' in exportados(sdl)
def registrado_por_sdl(j):
    m = re.match(r'Java_org_libsdl_app_([A-Za-z]+)_(\w+)$', j)
    return bool(m) and b'org/libsdl/app/' + m.group(1).encode() + b'\0' in sdl and b'\0' + m.group(2).encode() + b'\0' in sdl
# (ZaxCaza.nativeRead es del motor propio: con este motor la app lo pide una vez, no lo halla y no dibuja esa capa; las
# barras y los números de caza los dibuja aquí el motor, como en el alpha)
SOLO_MOTOR_PROPIO = {'Java_com_mh4u_projectzax_ZaxCaza_nativeRead'}
# (ZaxGsState.nativeWeapon, 0.2.0-beta: «Botones vivos» lee del juego el estado del arma, port/src/zax_vivos.h. El motor
# lo trae desde que se compila con ese archivo. Una candidata armada con un motor compilado ANTES de ese archivo (el del
# alpha, VERMOTOR=0.4.75-alpha, o uno de la PC anterior, MOTOR_SIN_VIVOS=1) no lo tiene: la app lo pide una vez, no lo
# halla y sigue con lo que sabe por sí misma. Sin una de esas dos señas su falta detiene el armado: la entrega final
# tiene que traerlo.)
# (ZaxHudLayoutPanel.mapState, candidata 95: lo que el motor dice del mapa al editor del HUD, app_native/zax_opciones.cpp.
# Igual que la anterior: la app lo pide una vez, no lo halla y sigue sin él.)
TRAS_COMPILAR = {'Java_com_mh4u_projectzax_ZaxGsState_nativeWeapon', 'Java_com_mh4u_projectzax_ZaxHudLayoutPanel_mapState',
                 'Java_com_mh4u_projectzax_ZaxMandos_nativeConfig', 'Java_com_mh4u_projectzax_ZaxMandos_nativeVivo',
                 'Java_com_mh4u_projectzax_ZaxMandos_nativeNombre', 'Java_com_mh4u_projectzax_ZaxMandos_nativeProbar',
                 'Java_com_mh4u_projectzax_ZaxMandos_nativeVibrar',
                 'Java_com_mh4u_projectzax_ZaxMod_boxText'}
motor_anterior = ver == '0.4.75-alpha' or os.environ.get('MOTOR_SIN_VIVOS') == '1'
faltan = [j for j in nat if j not in hay and not registrado_por_sdl(j) and j not in SOLO_MOTOR_PROPIO]
pendientes = [j for j in faltan if motor_anterior and j in TRAS_COMPILAR]
faltan = [j for j in faltan if j not in pendientes]
print('métodos native del DEX:', len(nat), '| sin su función:', faltan); assert not faltan
if pendientes: print('  AVISO: este motor (compilado antes de zax_vivos.h) aún no trae', pendientes, '- la app sigue sin esa lectura')
elif motor_anterior and os.environ.get('MOTOR_SIN_VIVOS') == '1' and all(j in hay for j in TRAS_COMPILAR): raise SystemExit('MOTOR_SIN_VIVOS=1 pero este motor ya trae la lectura: ármalo sin esa seña')
assert b'UnsatisfiedLinkError' in d  # (la guarda de ZaxCaza)
# 3) el motor: Motor Zax 0.1.0, el paquete com.mh4u.projectzax; sin las imágenes hechas (FrameGen, 0.4.75) ni los textos
#    y la prueba de caídas que eran de la base
L = z.read('lib/arm64-v8a/libmain.so')
assert ver == '0.4.75-alpha' or b'0.4.75-alpha' not in z.read('lib/arm64-v8a/libmain.so'), 'el motor sigue diciendo 0.4.75-alpha'
for t in (('Motor Zax 0.1.0 (MH4U-Project Zax %s)' % ver).encode(), b'ZAX_PRUEBA_CAIDA', b'ZAX_RECALENTAR_TRAS', b'ZAX_CARPETA', b'topeDeCuadros', b'plazoDePresentacionNs', b'caidaDelMotor',
          b'buscandoEnLan', b'Java_com_mh4u_projectzax_ZaxJuego_nativoPanelOriginal', b'Java_com_mh4u_projectzax_ZaxJuego_nativoMemoriaBaja',
          b'com/mh4u/projectzax/ZaxKeyboardBridge$Request', b'zz.zax.ventana', b'opus_encode'):
    assert t in L, ('falta en libmain', t)
for t in (b'setFrameGen', b'setFrameCap', b'presentationDeadlineNs', b'crashReport', b'lanSearch',
          b'/home.txt', b'Motor Zax 0.2', b'github.com/khorne', b'MH4U for Android', b'MH4U_TEST_CRASH', b'MH4U_WARM_AFTER',
          b'MH4U_FRAMEGEN', b'ZAX_INTERP', b'frame interpolation', b'back in front after', b'the game stopped: the GPU',
          b'No game folder at', b'No code library at', b'the map entries by kind'):
    assert t not in L, ('sigue en libmain', t)
# (133) el paquete: cada función JNI que exporta es de com.mh4u.projectzax (o de SDL), y cada clase que nombra por su
#    ruta («com/…/…/Clase», no una dirección web como github.com/…) es nuestra: ningún otro paquete, ni el anterior
jni = sorted(x for x in exportados(L) if x.startswith('Java_'))
ajenas = [x for x in jni if not x.startswith(('Java_com_mh4u_projectzax_', 'Java_org_libsdl_app_'))]
print('funciones JNI de libmain:', len(jni), '| de otro paquete:', ajenas); assert jni and not ajenas
rutas = sorted({m.decode() for m in re.findall(rb'(?<![\w./])com/[a-z0-9_]+/[a-z0-9_]+/', L)})
print('rutas de clases en libmain:', rutas); assert rutas == ['com/mh4u/projectzax/'], rutas
# (khorne-hub: solo en los créditos que su licencia pide mientras su código siga en el runtime; ocultos en la prueba privada)
print('khorne-hub en libmain:', L.count(b'khorne-hub'), 'veces (la tarjeta de créditos)')
# 4) los lanzadores: programas de arm64, PIE, sin nada raro
for n in ('libzaxpy.so', 'libzaxzig.so'):
    b = z.read('lib/arm64-v8a/' + n)
    assert b[:4] == b'\x7fELF' and b[18] == 0xB7 and b[16] == 3, n  # (AArch64, ET_DYN: PIE)
    assert (b'ZAX_ZIG' in b) == (n == 'libzaxzig.so') and (b'Py_BytesMain' in b) == (n == 'libzaxpy.so'), n
# 5) el DEX: solo com.mh4u.projectzax y org.libsdl.app; nada de la base
clases = set(re.findall(rb'L([a-z][\w/]*)/[\w$]+;', d))
otros = sorted({c.decode() for c in clases if c.startswith((b'com/', b'org/')) and not c.startswith((b'com/mh4u/projectzax', b'org/libsdl/app', b'org/json', b'org/xmlpull', b'org/w3c', b'org/xml', b'com/android/tools/r8'))})  # (r8: la marca de los record que pone D8)
print('paquetes del DEX fuera de los nuestros y de SDL:', otros); assert not otros
for s in (b'GameActivity', b'BuilderService', b'BuilderTools', b'BuilderText', b'AppHome', b'phone_build', b'libpyrun', b'libzigcc', b'BUILDER_ZIG', b'khorne',
          'Creando el código del juego'.encode(), 'Descargar las herramientas'.encode(), 'Leer tus archivos del juego'.encode(),
          'La creación se detuvo'.encode(), 'No es un juego de 3DS'.encode()):
    assert s not in d, ('sigue en el DEX', s)
for s in (b'Lcom/mh4u/projectzax/ZaxJuego;', b'Lcom/mh4u/projectzax/ZaxRecompilador;', b'Lcom/mh4u/projectzax/ZaxCartucho;',
          b'Lcom/mh4u/projectzax/ZaxCarpetas;', b'Lcom/mh4u/projectzax/ZaxHerramientas;', b'Lcom/mh4u/projectzax/MainActivity;',
          b'Lcom/mh4u/projectzax/GameSettingsActivity;', b'libzaxpy.so', b'libzaxzig.so', b'zax/zax_recompilar.py', b'ZAX_ZIG', b'zaxTecladoMando',
          b'Recompilando tu juego', 'Compilación'.encode(),
          # (0.4.75, Zax: «no se permite jugar con los archivos preparados»; «texto en txt, no integrado»; 0.4.74's first proposal)
          b'rc_game_version', b'motor-detenido', b'copiarRegistro', b'java_crash.txt',  # (28-11: «Copiar registro»; nada en .txt)
          'Esta biblioteca se hizo con el juego '.encode(), 'Huellas guardadas en Descargas: '.encode(),
          'La biblioteca no se hizo con este juego y esta actualización'.encode()):
    assert s in d, ('falta en el DEX', s)
assert ' Lo que dijo: '.encode() not in d   # (what the tool said goes to the .txt, not to the page)
# 6) el manifiesto y los recursos: los nuestros, y las clases que nombra están en el DEX
texto, nodos = zax_axml.leer(z.read('AndroidManifest.xml'))
clases_manifiesto = [v for e, atrs in nodos for k, v in atrs if e in ('activity', 'service') and k == 'android:name']
print('manifiesto:', clases_manifiesto)
for c in clases_manifiesto:
    assert ('L' + c.replace('.', '/') + ';').encode() in d, c
import zax_arsc
paquetes = [v for e, atrs in nodos for k, v in atrs if e == 'manifest' and k == 'package']
print('paquete del manifiesto:', paquetes); assert paquetes == ['com.mh4u.projectzax'], paquetes
assert z.read('resources.arsc') == zax_arsc.tabla('com.mh4u.projectzax', 'MH4U-Project Zax')
i = z.getinfo('resources.arsc'); assert i.compress_type == 0 and (i.header_offset + 30 + len(i.filename) + len(i.extra)) % 4 == 0
# 7) el recompilador: sin la parte de la base, con nuestro guion, y el id que espera la app
t = zipfile.ZipFile(__import__('io').BytesIO(z.read('assets/recompilar/herramientas.zip')))
assert 'zax/zax_recompilar.py' in t.namelist() and not any(n.startswith('tools/android/') for n in t.namelist())
assert z.read('assets/code_library_id.txt').strip() == b'775bad2e95f15be4'
# (0.4.75) the launcher: the stop said once with «Guardar registro», the fingerprints to a .txt (no list in the page)
pagina, guion = z.read('assets/index.html').decode(), z.read('assets/archivo.js').decode()
assert 'id="saveLog"' in pagina and 'menu-iconos/copy_log.png' in pagina
assert 'copiarRegistro' in guion and "'motor-detenido'" in guion
assert 'assets/menu-iconos/copy_log.png' in nombres
assert not any(n.startswith('assets/builder/') for n in nombres)
lic = [n for n in nombres if n.startswith('assets/licenses/')]
for n in ('ZAX-CREDITS.txt', 'THIRD_PARTY_NOTICES.txt', 'Recompilar-herramientas.txt', 'MH4U-ADDITIONAL-TERMS.txt', 'MH4U-GPL-3.0.txt', 'Opus.txt', 'libadrenotools.txt', 'SDL3.txt'):
    assert 'assets/licenses/' + n in lic, n
assert 'assets/licenses/Builder-tools.txt' not in lic
# 7b) (0.0.5) el guion del recompilador del APK es el del repositorio (recompilar/zax), no otra copia
assert t.read('zax/zax_recompilar.py') == open(os.path.join(os.environ['W'], 'recompilar', 'zax', 'zax_recompilar.py'), 'rb').read(), 'el guion del recompilador no es el del repositorio'
# 7c) (0.0.5) sin «depurable» salvo que se pida (ZAX_DEPURABLE=1, nunca para publicar)
dep = [v for e, atrs in nodos for k, v in atrs if e == 'application' and k == 'android:debuggable']
quiere = os.environ.get('ZAX_DEPURABLE') == '1'
print('depurable:', dep, '(pedido)' if quiere else ''); assert dep in (['false'], []) or quiere, 'el APK sale depurable'
if quiere: print('  AVISO: APK depurable, solo para pruebas: no se publica')
# 8) nada del juego
malos = [n for n in nombres if n.lower().endswith(('.cia', '.3ds', '.cci', '.cxi', 'code.bin')) or 'mh4u_code' in n or n.startswith('assets/mods-integrados/')]
print('archivos:', len(nombres), '| del juego o mods dentro:', malos); assert not malos
datos = open(apk, 'rb').read(); print('SHA-256', hashlib.sha256(datos).hexdigest(), 'bytes', len(datos))
PY
ls -la $OUT/$NAME.apk
