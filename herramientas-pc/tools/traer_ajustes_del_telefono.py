"""Trae a esta PC los ajustes de MH4U-Project Zax que Zax dejo acomodados en su telefono, para que sirvan de base de
fabrica del APK: el mapeado de botones, el HUD de caza, las piezas de los menus, el Menu radial, los anadidos, los
tipos de control y el mando. (171, Zax, 6-12-2026: «preparate para conseguir el mapeado de botones y hud general;
ajustes graficos no, eso respeta, pero todos si».)

Solo lee del telefono por depuracion USB: no instala, no borra ni cambia nada, no toca la pantalla. Lee los archivos de
ajustes de la propia app (run-as): nada del juego, ni la partida, ni la red ni los amigos.

Deja en build/traer-ajustes/:
  crudo/            los archivos tal cual (solo los que hacen falta)
  base-zax.json     lo que pasa a la base: todo menos los graficos y lo que es de cada telefono
  resultado.txt     que se tomo, que se respeto (graficos) y que queda por revisar, clave por clave
  base-zax-anterior.json   la base de la vez anterior, para comparar

Lo que NO pasa a la base, nunca: resolucion, escala, FPS y su contador, calidad y efectos, shaders, ajustes del
telefono, idioma, carpeta del juego, red, amigos, capturas.
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = Path(os.environ.get("ZAX_ADB", r"C:\Program Files (x86)\Android\android-sdk\platform-tools\adb.exe"))
PACKAGE = os.environ.get("ZAX_PAQUETE", "").strip() or "com.mh4u.projectzax"
ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "build" / "traer-ajustes"

# Las preferencias de la app que pasan a la base (shared_prefs/NOMBRE.xml) y que es cada una
PREFS_BASE = {
    "val_habar": "botones en pantalla (lugar, tamano, opacidad, palanca, carrera, camara)",
    "tipos_control": "tipos de control y botones creados",
    "radial": "menu del juego: HUD, piezas de los menus, Menu radial, anadidos",
    "mandos": "mando fisico",
    "mods_interfaz": "interruptores de la interfaz",
    "zax-voz": "voz",
}
# Las que no se traen, y por que
PREFS_NO = {
    "zax-calidad": "graficos",
    "zax-frame-meter": "graficos (medidor de cuadros)",
    "zax_device": "ajustes de cada telefono",
    "zax-idioma": "idioma: cada quien el suyo",
    "zax-red": "red: personal",
    "zax-amigos": "amigos: personal",
    "MainActivity": "carpeta del juego de cada telefono",
    "capture": "capturas",
    "zax-inicio": "avisos ya vistos",
}
INIS = (("mh4u.ini", "files/motor/user/mh4u.ini"), ("mh4u-app.ini", "files/motor/mh4u-app.ini"))
# Una clave es de graficos (se respeta: cada telefono la suya) si su nombre lleva una de estas palabras
GRAFICOS = re.compile(
    r"(?i)render|fps|frame|resol|vsync|shader|bloom|aniso|textur|filter|shadow|msaa|fxaa|smaa|quality|calidad|vulkan|"
    r"opengl|backend|thread|hilo|nucleo|gpu|cpu|upscal|gamma|bright|brillo|pacing|precarga|pipeline|cache|aspect|"
    r"fullscreen|display|reduce_fx|auto_level|auto_rule|engine_|build_set|battery|telemetry|keep_awake|orientation|"
    r"sample|^perf_|frame_meter")
# Y de cada telefono o persona (tampoco pasa)
PROPIAS = re.compile(r"(?i)^(nick|nombre|name|host|hosting|addr|port|room|invite|people|privacy_seen|ultima_carpeta|"
                     r"export_destino|biblioteca|path|id|message|error|estado|state|ok|ping|lan|net_hud)$")


class NoSePudo(Exception):
    pass


def adb(*args, serial=None, binary=False, timeout=120):
    cmd = [str(ADB)] + (["-s", serial] if serial else []) + list(args)
    run = subprocess.run(cmd, capture_output=True, timeout=timeout, stdin=subprocess.DEVNULL)
    if binary:
        return run
    return subprocess.CompletedProcess(run.args, run.returncode, run.stdout.decode("utf-8", "replace"),
                                       run.stderr.decode("utf-8", "replace"))


def pick_device():
    if not ADB.is_file():
        raise NoSePudo("no esta adb en " + str(ADB))
    adb("start-server", timeout=60)
    lines = adb("devices").stdout.splitlines()[1:]
    ready = [l.split("\t")[0] for l in lines if l.endswith("\tdevice")]
    if any(l.endswith("\tunauthorized") for l in lines) and not ready:
        raise NoSePudo("el telefono pide permiso: desbloquealo y acepta «¿Permitir depuracion por USB?»")
    if not ready:
        raise NoSePudo("no se ve ningun telefono: conectalo por USB con la depuracion USB activada")
    if len(ready) > 1:
        raise NoSePudo("hay mas de un dispositivo conectado: deja solo el telefono con el juego")
    return ready[0]


def leer(serial, package, path):
    """Un archivo de la app, leido como la app (run-as). None si no esta."""
    run = adb("exec-out", "run-as", package, "cat", path, serial=serial, binary=True)
    head = run.stdout[:200]
    if run.returncode != 0 or not run.stdout or b"No such file" in head or b"Permission denied" in head \
            or b"run-as:" in head:
        return None
    return run.stdout


def prefs_xml(data):
    """Las claves de un shared_prefs/*.xml: {clave: {"t": tipo, "v": valor}}."""
    out = {}
    root = ET.fromstring(data.decode("utf-8", "replace"))
    for node in root:
        key = node.get("name")
        if key is None:
            continue
        if node.tag == "string":
            out[key] = {"t": "string", "v": node.text or ""}
        elif node.tag == "boolean":
            out[key] = {"t": "boolean", "v": node.get("value") == "true"}
        elif node.tag in ("int", "long"):
            out[key] = {"t": node.tag, "v": int(node.get("value", "0"))}
        elif node.tag == "float":
            out[key] = {"t": "float", "v": float(node.get("value", "0"))}
        elif node.tag == "set":
            out[key] = {"t": "set", "v": sorted((s.text or "") for s in node)}
    return out


def ini_claves(data):
    """Las claves de un .ini, en orden: [(seccion, clave, valor)]."""
    out, section = [], ""
    for raw in data.decode("utf-8", "replace").splitlines():
        line = raw.strip()
        if not line or line[0] in "#;":
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip()
            continue
        if "=" in line:
            key, value = line.split("=", 1)
            out.append((section, key.strip(), value.strip()))
    return out


def clase(key):
    """base | graficos | propia."""
    if key.lower().startswith(("hud_", "rueda", "menu", "perfil")):
        return "base"
    if GRAFICOS.search(key):
        return "graficos"
    if PROPIAS.search(key):
        return "propia"
    return "base"


def corto(value, n=110):
    text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False)
    text = text.replace("\n", " ")
    return text if len(text) <= n else text[:n] + "… (%d caracteres)" % len(text)


def piezas(text):
    """Un perfil de controles (JSON) dicho pieza por pieza."""
    try:
        obj = json.loads(text)
    except ValueError:
        return []
    lines = []
    for name in sorted(obj):
        p = obj[name]
        if isinstance(p, dict) and "x" in p and "y" in p:
            lines.append("      %-22s x %.3f  y %.3f  tamano %s  opacidad %s  toque %s" % (
                name, float(p["x"]), float(p["y"]), p.get("s", "-"), p.get("o", "-"), p.get("toque", "-")))
        else:
            lines.append("      %-22s %s" % (name, corto(p, 150)))
    return lines


def traer(serial, package, say):
    """Trae los ajustes y deja la base. Devuelve {"base": claves, "graficos": claves, "propias": claves}."""
    crudo = DEST / "crudo"
    crudo.mkdir(parents=True, exist_ok=True)
    run = adb("shell", "run-as", package, "ls", "shared_prefs", serial=serial)
    if run.returncode != 0:
        raise NoSePudo("la app no deja leer sus ajustes (%s): %s" % (package, (run.stderr or run.stdout).strip()[:160]))
    hay = sorted(n[:-4] for n in run.stdout.split() if n.endswith(".xml"))
    base = {"hecha": time.strftime("%Y-%m-%d %H:%M:%S"), "app": package, "prefs": {}, "ini": {}}
    report = ["Ajustes de %s traidos el %s" % (package, base["hecha"]), ""]
    count = {"base": 0, "graficos": 0, "propia": 0}
    for name in hay:
        if name not in PREFS_BASE:
            report.append("NO se trae %s.xml: %s" % (name, PREFS_NO.get(name, "no es de la base (por revisar)")))
    report.append("")
    for name, what in PREFS_BASE.items():
        if name not in hay:
            report.append("== %s.xml (%s): no existe en el telefono (sin tocar todavia)" % (name, what))
            continue
        data = leer(serial, package, "shared_prefs/" + name + ".xml")
        if data is None:
            report.append("== %s.xml: no se pudo leer" % name)
            continue
        (crudo / (name + ".xml")).write_bytes(data)
        try:
            keys = prefs_xml(data)
        except ET.ParseError as error:
            report.append("== %s.xml: no se entiende (%s)" % (name, error))
            continue
        report.append("== %s.xml (%s): %d claves" % (name, what, len(keys)))
        kept = {}
        for key in sorted(keys):
            kind = clase(key)
            count[kind] += 1
            if kind == "base":
                kept[key] = keys[key]
            report.append("   [%s] %s = %s" % ({"base": "BASE", "graficos": "graficos: se respeta", "propia": "de cada telefono"}[kind],
                                              key, corto(keys[key]["v"])))
            if kind == "base" and keys[key]["t"] == "string" and keys[key]["v"].startswith("{") and \
                    key in ("perfilControles",):
                report.extend(piezas(keys[key]["v"]))
        if kept:
            base["prefs"][name] = kept
        report.append("")
    for name, path in INIS:
        data = leer(serial, package, path)
        if data is None:
            report.append("== %s: no existe en el telefono" % name)
            continue
        (crudo / name).write_bytes(data)
        keys = ini_claves(data)
        report.append("== %s: %d claves" % (name, len(keys)))
        kept = []
        for section, key, value in keys:
            kind = clase(key)
            count[kind] += 1
            if kind == "base":
                kept.append([section, key, value])
            report.append("   [%s] %s%s = %s" % ({"base": "BASE", "graficos": "graficos: se respeta", "propia": "de cada telefono"}[kind],
                                                ("[" + section + "] ") if section else "", key, corto(value)))
        if kept:
            base["ini"][name] = kept
        report.append("")
    report.insert(1, "A la base: %d claves. Graficos (se respetan): %d. De cada telefono: %d." % (
        count["base"], count["graficos"], count["propia"]))
    destino = DEST / "base-zax.json"
    if destino.is_file():
        try:
            os.replace(destino, DEST / "base-zax-anterior.json")
        except OSError:
            pass
    destino.write_text(json.dumps(base, ensure_ascii=False, indent=1, sort_keys=True), encoding="utf-8")
    (DEST / "resultado.txt").write_text("OK\n" + "\n".join(report) + "\n", encoding="utf-8")
    say("Ajustes traidos a %s: %d claves a la base, %d de graficos respetadas, %d de cada telefono." % (
        DEST, count["base"], count["graficos"], count["propia"]))
    return count


def main():
    def say(text=""):
        print(text, flush=True)
    try:
        serial = pick_device()
        model = adb("shell", "getprop ro.product.model", serial=serial).stdout.strip()
        say("Telefono: " + (model or "sin nombre"))
        run = adb("shell", "pm path " + PACKAGE, serial=serial)
        if run.returncode != 0 or "package:" not in run.stdout:
            raise NoSePudo("no esta instalada la app " + PACKAGE)
        traer(serial, PACKAGE, say)
        say("")
        say("Listo. Dile a Claude: «ya traje los ajustes».")
        return 0
    except NoSePudo as error:
        say("")
        say("NO SE PUDO: " + str(error))
        DEST.mkdir(parents=True, exist_ok=True)
        (DEST / "resultado.txt").write_text("FALLO\n" + str(error) + "\n", encoding="utf-8")
        return 1


if __name__ == "__main__":
    sys.exit(main())
