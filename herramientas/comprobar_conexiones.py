#!/usr/bin/env python3
"""(0.0.5, Zax: «que no se desconecten ciertas cosas en cada update») Comprueba que lo que la app pide llega al motor.

  1. Las acciones del mando: el orden de ZaxMandos.java (A_*) y el de zax_mandos.h (enum Accion) es el mismo.
  2. Cada ajuste del menú (zax_radial_settings.h) tiene su clave atendida en el motor.
  3. Cada clave «en vivo» (zax_opciones.cpp live_keys) la atiende el motor.
  4. Cada método nativo de Java tiene su función JNI en el motor.

Sale con 1 y la lista de lo que falta si algo no está conectado (armar_apk.sh no arma el APK entonces).
"""
import os, re, sys

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = os.path.join(RAIZ, "app-android", "estuche", "src", "com", "mh4u", "projectzax")
MOTOR = os.path.join(RAIZ, "Project-ZAX-port", "motor")
APP = os.path.join(MOTOR, "app_native")
PORT = os.path.join(MOTOR, "mh4n", "port")


def leer(p):
    with open(p, encoding="utf-8", errors="replace") as f:
        return f.read()


def fuentes(carpeta, ext):
    for d, _, fs in os.walk(carpeta):
        if "third_party" in d:
            continue
        for f in fs:
            if f.endswith(ext):
                yield os.path.join(d, f)


faltas = []

# 1. las acciones del mando
java = leer(os.path.join(JAVA, "ZaxMandos.java"))
j = {m.group(1): int(m.group(2)) for m in re.finditer(r"\bA_([A-Z_]+)=(\d+)", java)}
cpp = leer(os.path.join(APP, "zax_mandos.h"))
enum = re.search(r"enum Accion \{(.*?)kAcciones", cpp, re.S).group(1)
enum = re.sub(r"//[^\n]*", "", enum)
c = [x.strip()[2:] for x in enum.split(",") if x.strip().startswith("A_")]
for i, n in enumerate(c):
    if j.get(n) != i:
        faltas.append(f"mando: la acción A_{n} es la {i} en el motor y la {j.get(n)} en la app")
m = re.search(r"ACCIONES=(\d+)", java)
if m and int(m.group(1)) != len(c):
    faltas.append(f"mando: la app tiene {m.group(1)} acciones y el motor {len(c)}")

# lo que el motor atiende: cada texto entre comillas de sus fuentes (sin contar la tabla del menú)
atendidas = set()
for carpeta in (APP, os.path.join(PORT, "src"), os.path.join(PORT, "app")):
    for p in list(fuentes(carpeta, ".cpp")) + list(fuentes(carpeta, ".h")) + list(fuentes(carpeta, ".inc")):
        if os.path.basename(p) in ("zax_radial_settings.h", "zax_opciones.cpp"):
            continue
        atendidas.update(re.findall(r'"([A-Za-z0-9_]+)"', leer(p)))

# 2. los ajustes del menú (las piezas del HUD van por su nombre: hud_<pieza>, hooks.cpp HUD_KEYS)
hud = re.findall(r'"([a-z_]+)"', re.search(r"HUD_KEYS\[HUD_PART_COUNT\]\s*=\s*\{(.*?)\}", leer(os.path.join(PORT, "src", "hooks.cpp")), re.S).group(1))
radial = leer(os.path.join(APP, "zax_radial_settings.h"))
for m in re.finditer(r'\{\s*"([a-z0-9_]+)"\s*,\s*Kind::(\w+)\s*,\s*"([A-Za-z0-9_]+)"', radial):
    ident, tipo, clave = m.groups()
    if tipo.startswith("Offset"):
        if clave[4:] not in hud:
            faltas.append(f"menú: «{ident}» mueve la pieza «{clave[4:]}», que el HUD no tiene")
    elif clave not in atendidas:
        faltas.append(f"menú: «{ident}» escribe la clave «{clave}», que el motor no atiende")

# 2b. lo que la app lee y escribe del menú por su nombre (nativeRead/nativeWrite) existe en la tabla
ids = set(re.findall(r'\{\s*"([a-z0-9_]+)"\s*,\s*Kind::', radial))
for p in fuentes(JAVA, ".java"):
    for m in re.finditer(r'native(?:Read|Write)\(\s*"([a-z0-9_]+)"', leer(p)):
        if m.group(1) not in ids:
            faltas.append(f"menú: {os.path.basename(p)} usa «{m.group(1)}», que no está en la tabla del motor")

# 3. las claves en vivo
op = leer(os.path.join(APP, "zax_opciones.cpp"))
vivas = re.search(r"live_keys\(\)\s*\{.*?\{(.*?)\};", op, re.S).group(1)
for clave in re.findall(r'"([A-Za-z0-9_]+)"', vivas):
    if clave not in atendidas:
        faltas.append(f"en vivo: «{clave}» se manda al momento pero los hooks no la atienden")

# 4. los métodos nativos
exportadas = set()
for p in list(fuentes(APP, ".cpp")) + list(fuentes(APP, ".h")) + list(fuentes(os.path.join(PORT, "src"), ".cpp")):
    exportadas.update(re.findall(r"Java_com_mh4u_projectzax_(\w+?)_(\w+)\s*\(", leer(p)))
for p in fuentes(JAVA, ".java"):
    clase = os.path.basename(p)[:-5]
    for m in re.finditer(r"\bnative\s+[\w<>\[\]]+\s+(\w+)\s*\(", leer(p)):
        if (clase, m.group(1).replace("_", "_1")) not in exportadas:
            faltas.append(f"JNI: {clase}.{m.group(1)} no tiene su función en el motor")

if faltas:
    print("Conexiones que faltan:")
    for f in faltas:
        print("  -", f)
    sys.exit(1)
print(f"conexiones: {len(c)} acciones del mando, {len(re.findall(r'Kind::', radial)) - 1} ajustes, todo conectado")
