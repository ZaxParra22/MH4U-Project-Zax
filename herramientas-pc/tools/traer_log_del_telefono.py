"""Copia a esta PC los registros de la app del telefono (log.txt y los de las dos sesiones anteriores), para que Claude
vea que paso en la partida: que piezas del mapa reconoce el motor, errores, avisos.

Solo lee del telefono por depuracion USB: no instala, no borra ni cambia nada. Los registros son texto de la app (sin
datos del juego) y van a build/traer-log/ del proyecto, con un resultado.txt que resume lo encontrado.

(beta 0.1.0) Sirve para las dos apps: la beta (com.motorzax.mh4u, primero) y la 0.4.75 (com.mh4u.projectzax). Con
las dos instaladas trae la beta; ZAX_PAQUETE=com.mh4u.projectzax trae la otra. Del motor de la beta trae tambien
sus archivos de caida (user/log/crash-*.txt, con la pila).
"""
import os
import shlex
import subprocess
import sys
from pathlib import Path

ADB = Path(os.environ.get("ZAX_ADB", r"C:\Program Files (x86)\Android\android-sdk\platform-tools\adb.exe"))
PACKAGES = ("com.motorzax.mh4u", "com.mh4u.projectzax")  # (la beta primero)
PACKAGE = PACKAGES[0]  # (el elegido; lo fija pick_package)
ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "build" / "traer-log"
NAMES = ("log.txt", "log_prev.txt", "log_prev2.txt", "java_crash.txt")  # (0.4.41b: el cierre de Java del juego)
# lo que se resume en resultado.txt (las lineas que dicen como va el mapa, la fijacion y los errores)
KEYS = ("hud map:", "quest map:", "lock-on", "error", "Error", "ERROR", "crash", "fatal", "MH4U-project Zax", "Shaders:",
        "Exception", "FATAL", "at com.", "ZaxShaderLoad", "MH4U-Project Zax", "Motor Zax", "frames:", ".so+", "signal",
        "[Warning]", "Zax.RomFS")

lines_out = []


def say(text=""):
    print(text, flush=True)
    lines_out.append(text)


def stop(text):
    say("")
    say("NO SE PUDO: " + text)
    DEST.mkdir(parents=True, exist_ok=True)
    (DEST / "resultado.txt").write_text("FALLO\n" + "\n".join(lines_out) + "\n", encoding="utf-8")
    sys.exit(1)


def adb(*args, serial=None, binary=False, timeout=120):
    cmd = [str(ADB)] + (["-s", serial] if serial else []) + list(args)
    run = subprocess.run(cmd, capture_output=True, timeout=timeout)
    return run if binary else subprocess.CompletedProcess(
        run.args, run.returncode, run.stdout.decode("utf-8", "replace"), run.stderr.decode("utf-8", "replace"))


def pick_device():
    if not ADB.is_file():
        stop("no esta adb en " + str(ADB) + ". Instala «Android SDK Platform-Tools» desde Android Studio.")
    adb("start-server", timeout=60)
    lines = adb("devices").stdout.splitlines()[1:]
    ready = [l.split("\t")[0] for l in lines if l.endswith("\tdevice")]
    waiting = [l.split("\t")[0] for l in lines if l.endswith("\tunauthorized")]
    if waiting and not ready:
        stop("el telefono pide permiso. Desbloquealo y acepta «¿Permitir depuracion por USB?»; luego vuelve a abrir este archivo.")
    if not ready:
        stop("no se ve ningun telefono. Conectalo por USB con «Depuracion por USB» activada (Opciones de desarrollador).")
    if len(ready) > 1:
        stop("hay mas de un dispositivo conectado (" + ", ".join(ready) + "). Deja conectado solo el telefono con el juego.")
    model = adb("shell", "getprop ro.product.model", serial=ready[0]).stdout.strip()
    say("Telefono: " + (model or "sin nombre") + " (" + ready[0] + ")")
    return ready[0]


def pick_package(serial):
    """La app de la que traer el registro: la de ZAX_PAQUETE, o la primera de PACKAGES instalada en el telefono."""
    global PACKAGE
    pedida = os.environ.get("ZAX_PAQUETE", "").strip()
    for name in ((pedida,) if pedida else PACKAGES):
        run = adb("shell", "pm path " + name, serial=serial)
        if run.returncode == 0 and "package:" in run.stdout:
            PACKAGE = name
            say("App: " + name)
            return
    stop("no esta instalada ninguna de las apps (" + ", ".join((pedida,) if pedida else PACKAGES) + ").")


def crash_files(serial):
    """(beta 0.1.0) Los archivos de caida del motor de la beta: files/motor/user/log/crash-*.txt (como la app, run-as)."""
    run = adb("shell", "run-as " + PACKAGE + " ls files/motor/user/log", serial=serial)
    if run.returncode != 0:
        return {}
    out = {}
    for name in run.stdout.split():
        if name.startswith("crash-") and name.endswith(".txt"):
            data = pull(serial, "files/motor/user/log", name)
            if data:
                out[name] = data
    return out


def folders(serial):
    """Donde puede estar la carpeta de la app: la del motor (files/motor, desde la 0.4.74), la que dice home.txt (si
    la movio, antes de la 0.4.74), y la externa de siempre."""
    found = ["files/motor"]
    moved = adb("shell", "run-as " + PACKAGE + " cat files/home.txt", serial=serial)
    if moved.returncode == 0 and moved.stdout.strip().startswith("/"):
        found.append(moved.stdout.strip().splitlines()[0])
    found.append("/sdcard/Android/data/" + PACKAGE + "/files")
    found.append("/storage/emulated/0/Android/data/" + PACKAGE + "/files")
    return found


def pull(serial, folder, name):
    """El archivo leido por el shell o, si el sistema no deja, como la app (run-as). None si no esta."""
    path = folder.rstrip("/") + "/" + name
    for cmd in ("cat " + shlex.quote(path), "run-as " + PACKAGE + " cat " + shlex.quote(path)):
        run = adb("exec-out", cmd, serial=serial, binary=True)
        if run.returncode == 0 and run.stdout and b"No such file" not in run.stdout[:200] \
                and b"Permission denied" not in run.stdout[:200]:
            return run.stdout
    return None


def android_crashes(serial):
    """(0.4.41b) Los cierres que el propio Android anoto (su registro de cierres, solo lectura: logcat -d no borra
    nada): un cierre al pulsar Jugar puede no dejar nada en log.txt. Solo las lineas de esta app."""
    run = adb("logcat", "-d", "-b", "crash", "-v", "time", serial=serial, timeout=60)
    if run.returncode != 0:
        return None
    keep, block = [], []
    for line in run.stdout.splitlines():
        if "FATAL EXCEPTION" in line or "Fatal signal" in line or "*** *** ***" in line:
            if block and any(PACKAGE in l for l in block):
                keep.extend(block + [""])
            block = []
        block.append(line)
    if block and any(PACKAGE in l for l in block):
        keep.extend(block)
    return "\n".join(keep[-600:]).encode("utf-8") if keep else None


def main():
    serial = pick_device()
    pick_package(serial)
    DEST.mkdir(parents=True, exist_ok=True)
    got = {}
    crashes = android_crashes(serial)
    if crashes:
        got["cierres-android.txt"] = crashes
        (DEST / "cierres-android.txt").write_bytes(crashes)
        say(f"Copiados los cierres que anoto Android ({len(crashes) // 1024} KB)")
    for folder in folders(serial):
        for name in NAMES:
            if name in got:
                continue
            data = pull(serial, folder, name)
            if data:
                got[name] = data
                (DEST / name).write_bytes(data)
                say(f"Copiado {name} ({len(data) // 1024} KB) de {folder}")
        if "log.txt" in got:
            break
    for name, data in crash_files(serial).items():
        got[name] = data
        (DEST / name).write_bytes(data)
        say(f"Copiado {name} ({len(data) // 1024} KB): el motor se cayo y dejo su pila")
    if not got:
        stop("no se encontro log.txt de la app en el telefono. Abre el juego una vez, juega un momento y vuelve a probar.")
    say("")
    say("Resumen (lineas del mapa, la fijacion y errores):")
    for name in ("cierres-android.txt",) + NAMES + tuple(sorted(n for n in got if n.startswith("crash-"))):
        if name not in got:
            continue
        text = got[name].decode("utf-8", "replace").splitlines()
        hits = [l for l in text if any(k in l for k in KEYS)]
        say(f"--- {name}: {len(text)} lineas, {len(hits)} de interes")
        for l in hits[:120]:
            say("  " + l[:300])
    # (171, Zax, 6-12-2026: «preparate para conseguir el mapeado de botones y hud general; ajustes graficos no») con el
    # registro vienen tambien los ajustes de la app de ahora (solo lectura), a build/traer-ajustes: asi el puente que ya
    # esta abierto los trae con «log», sin cerrarlo
    if PACKAGE == "com.mh4u.projectzax":
        try:
            import traer_ajustes_del_telefono
            say("")
            traer_ajustes_del_telefono.traer(serial, PACKAGE, say)
        except Exception as error:
            say("(los ajustes no se trajeron: %s)" % str(error)[:200])
    (DEST / "resultado.txt").write_text("OK\n" + "\n".join(lines_out) + "\n", encoding="utf-8")
    say("")
    say("Listo. Los registros estan en " + str(DEST) + ". Dile a Claude: «ya traje el log».")


if __name__ == "__main__":
    main()
