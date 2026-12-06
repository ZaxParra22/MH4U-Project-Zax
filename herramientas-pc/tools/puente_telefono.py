"""El puente con el telefono: mientras esta ventana siga abierta, Claude puede manejar MH4U-Project Zax en el telefono
conectado por depuracion USB, y solo eso. Zax lo pidio el 25-11-2026 («ejecuta la app y capta», «hazlo tu, permiso
concedido»).

Claude deja una orden en build/puente/pedido-NNNN.json (desde su maquina virtual, que solo ve la carpeta del proyecto);
este programa, que corre en la PC, la cumple y deja la respuesta en build/puente/resp-NNNN.json. Cada orden se ve en la
ventana y queda en build/puente/registro.txt. Se termina cerrando la ventana.

Lo unico que cumple (cualquier otra cosa la rechaza):
  captura                         una captura de la pantalla, solo con la app al frente (build/puente/cap-NNNN.png)
  toque x y                       un toque en la pantalla        } solo con MH4U-Project Zax al frente:
  desliza x1 y1 x2 y2 ms          un deslizamiento (o mantener)  } fuera de la app no toca nada
  tecla NOMBRE / mando NOMBRE     una tecla de la lista          }
  abrir / cerrar / frente         abrir la app, cerrarla, decir que app esta al frente
  log                             traer los registros de la app (tools/traer_log_del_telefono.py)
  ajustes                         (171) traer los ajustes de la app para la base de fabrica: botones, HUD, menus, Menu
                                  radial, anadidos; los graficos no (tools/traer_ajustes_del_telefono.py, solo lee)
  registro-app [lineas]           los mensajes de Android de los procesos de la app, solo esos (build/puente/registro-app-NNNN.txt)
  vistas                          que hay en la pantalla de la app, vista por vista (dumpsys de su actividad: build/puente/vistas-NNNN.txt)
  leer RUTA / escribir RUTA       un archivo de texto de la carpeta de la app: solo motor/sonda*.txt y motor/*.txt de registro
                                  (y leer motor/pacing.bin: la traza de ritmo de una medida, 0.2.0-beta 135)
  instalar build/NNNN-entrega/X.apk   instalar un APK armado del proyecto (el de la propia app)
  compilar                        COMPILAR-MOTOR.bat
  compilar 0475                   COMPILAR-MOTOR-0475.bat (el motor de la 0.2.0-beta, com.mh4u.projectzax)
  app beta | app 0475             con cual de las dos apps del proyecto trabajar (beta: com.motorzax.mh4u)
  listar [carpeta]                los nombres y tamanos de lo que hay en la carpeta del motor (files/motor[/carpeta])
  preparado                       si ya esta hecha en esta PC la biblioteca del juego para la beta (solo la mira)
  preparar                        PREPARAR-JUEGO-BETA.bat (la biblioteca del juego para la beta, en esta PC)
  colocar-biblioteca CARPETA      pone esa biblioteca y su .id en la carpeta del telefono donde esta el juego (/sdcard/CARPETA);
                                  los .so/.id que hubiera ahi no se borran: pasan a CARPETA/respaldo-0.4.x
  copiar-shaders                  (0.2.0-beta 135) la lista de shaders de la app de antes del cambio de paquete
                                  (com.projectzax.estuche) a la de ahora (com.mh4u.projectzax): las dos cerradas, y lo que
                                  tenia la de ahora guardado antes en build/puente/shaders-antes-NNNN
  medir [segundos]                solo lee, 1 vez por segundo: la CPU de cada hilo de la app, las frecuencias, la GPU
                                  y cuando llego cada cuadro a la pantalla (build/puente/medida-NNNN.txt)
  fin                             terminar
No instala otra cosa, no borra nada del telefono, no entra en otras apps ni en los ajustes del sistema.

(beta 0.1.0, 28-11-2026: Zax, «solucionar, depuracion y encargate») Desde la beta hay dos apps del proyecto: la beta,
com.motorzax.mh4u, con su motor propio, y la 0.4.75, com.mh4u.projectzax. El puente trabaja con la beta si esta
instalada (o con la que diga ZAX_PAQUETE); «app» cambia de una a otra. Las dos son del proyecto: ninguna otra.
"""
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ADB = Path(os.environ.get("ZAX_ADB", r"C:\Program Files (x86)\Android\android-sdk\platform-tools\adb.exe"))
PACKAGES = {"beta": "com.motorzax.mh4u", "0475": "com.mh4u.projectzax", "estuche": "com.projectzax.estuche"}  # (estuche: la 0475 hasta la 132)
PACKAGE = PACKAGES["beta"]  # (el elegido al abrir: choose_package)
ROOT = Path(__file__).resolve().parents[1]
PREPARADO = Path(os.environ.get("USERPROFILE", str(Path.home()))) / "MH4U-juego-preparado-beta" / "para-el-telefono"
PAR = ("libmh4u_code_projectzax.so", "libmh4u_code_projectzax.id")  # (134: los nombres en el telefono)
PAR_ANTES = ("libmh4u_code_native.so", "libmh4u_code_native.id")    # (los de una biblioteca preparada antes)


def preparado(i):
    """El archivo i del par preparado en la PC: con su nombre de ahora o, si se preparo antes, con el de entonces."""
    nuevo = PREPARADO / PAR[i]
    return nuevo if nuevo.is_file() else PREPARADO / PAR_ANTES[i]


DIR = ROOT / "build" / "puente"
KEYS = {"ATRAS": 4, "ARRIBA": 19, "ABAJO": 20, "IZQUIERDA": 21, "DERECHA": 22, "CENTRO": 23, "A": 96, "B": 97, "X": 99,
        "Y": 100, "L": 102, "R": 103, "START": 108, "SELECT": 109}
IDLE_HOURS = 6


def say(text):
    line = time.strftime("%H:%M:%S ") + text
    try:
        print(line, flush=True)
    except Exception:
        pass
    try:
        with open(DIR / "registro.txt", "a", encoding="utf-8") as f:
            f.write(line + "\n")
    except OSError:
        pass


def kill_tree(proc):
    subprocess.run(["taskkill", "/F", "/T", "/PID", str(proc.pid)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                   stdin=subprocess.DEVNULL)


def run_out(cmd, timeout, data=None):
    """Un programa con limite de tiempo de verdad. Su salida va a archivos temporales, no a tuberias: si adb arranca su
    servidor en ese momento, el servidor hereda la salida y, con tuberias, la lectura no acababa nunca (asi se quedo
    quieto el primer puente, el 25-11-2026 a las 23:12). Pasado el limite se mata con todo lo que haya lanzado."""
    with tempfile.TemporaryFile() as out, tempfile.TemporaryFile() as err:
        proc = subprocess.Popen(cmd, stdin=subprocess.PIPE if data is not None else subprocess.DEVNULL, stdout=out, stderr=err)
        try:
            if data is not None:
                try:
                    proc.stdin.write(data)
                    proc.stdin.close()
                except OSError:
                    pass
            proc.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            kill_tree(proc)
            raise ValueError("tardo mas de %d s: %s" % (timeout, " ".join(str(c) for c in cmd[1:4])))
        out.seek(0)
        err.seek(0)
        return proc.returncode, out.read(), err.read()


def server():
    """El servidor de adb en marcha, arrancado sin nada nuestro que heredar."""
    proc = subprocess.Popen([str(ADB), "start-server"], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL)
    try:
        proc.wait(timeout=40)
    except subprocess.TimeoutExpired:
        kill_tree(proc)
        raise ValueError("adb no arranca su servidor")


def adb(*args, binary=False, timeout=60):
    code, out, err = run_out([str(ADB)] + list(args), timeout)
    if binary:
        return code, out, err.decode("utf-8", "replace")
    return code, out.decode("utf-8", "replace"), err.decode("utf-8", "replace")


def front():
    """El paquete de la ventana que tiene el foco."""
    code, out, _ = adb("shell", "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'")
    found = re.findall(r"([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+", out)
    return found[0] if found else out.strip()[:120]


def screen():
    code, out, _ = adb("shell", "wm size")
    m = re.search(r"(\d+)x(\d+)", out)
    return (int(m.group(1)), int(m.group(2))) if m else (0, 0)


def ints(args, n):
    if len(args) != n or not all(re.fullmatch(r"\d{1,5}", str(a)) for a in args):
        raise ValueError("pide %d numeros" % n)
    return [int(a) for a in args]


def in_app():
    now = front()
    if now != PACKAGE:
        raise ValueError("la app no esta al frente (al frente: %s): no toco nada" % now)


def app_path(relative):
    # (beta 0.1.0) tambien un nivel o dos por debajo de motor/: user/log/crash-NNNN.txt, la carpeta del juego (info.txt,
    # source.txt). Solo texto: nada del juego es .txt
    # (0.2.0-beta 135) y la traza de ritmo de una medida (motor/pacing.bin: tiempos de los hilos del motor, nada del juego)
    if relative == "motor/pacing.bin":
        return "files/" + relative
    if not re.fullmatch(r"motor/(?:[A-Za-z0-9_.-]+/){0,3}[A-Za-z0-9_.-]+\.txt", relative) or ".." in relative:
        raise ValueError("solo archivos de texto de motor/")
    return "files/" + relative


def installed(package):
    code, out, _ = adb("shell", "pm path " + package)
    return code == 0 and "package:" in out


def choose_package():
    """La beta si esta instalada; si no, la 0.4.75. ZAX_PAQUETE manda (solo una de las dos)."""
    global PACKAGE
    pedida = os.environ.get("ZAX_PAQUETE", "").strip()
    if pedida in PACKAGES.values():
        PACKAGE = pedida
    else:
        PACKAGE = PACKAGES["beta"] if installed(PACKAGES["beta"]) or not installed(PACKAGES["0475"]) else PACKAGES["0475"]
    os.environ["ZAX_PAQUETE"] = PACKAGE  # (la herramienta del registro trae el de esta misma app)


def _hilos(text):
    """Las lineas de /proc/<pid>/task/<tid>/stat: {tid: (nombre, ticks de CPU, nucleo)}."""
    hilos = {}
    for line in text.splitlines():
        a, b = line.find("("), line.rfind(")")
        if a < 0 or b < a:
            continue
        rest = line[b + 2:].split()
        if len(rest) < 37:
            continue
        try:
            hilos[int(line[:a].strip())] = (line[a + 1:b], int(rest[11]) + int(rest[12]), int(rest[36]))
        except ValueError:
            continue
    return hilos


def medir(number, args):
    """(133, Zax: «busca la causa real de los tirones») Solo lee, N segundos, una vez por segundo: la CPU de cada hilo de
    la app y en que nucleo va, las frecuencias del procesador, la GPU (reloj y carga), la temperatura de la bateria, y
    cuando llego cada cuadro de la app a la pantalla (SurfaceFlinger). Todo a build/puente/medida-NNNN.txt."""
    secs = ints(args, 1)[0] if args else 30
    secs = max(3, min(secs, 300))
    code, out, err = adb("shell", "ps", "-A", "-o", "PID,NAME")
    procs = [l.split()[:2] for l in out.splitlines()[1:] if len(l.split()) >= 2 and l.split()[1].startswith(PACKAGE)]
    if not procs:
        raise ValueError("la app no esta abierta")
    code, out, err = adb("shell", "dumpsys", "SurfaceFlinger", "--list")
    capas = [l.strip() for l in out.splitlines() if PACKAGE in l and l.strip().startswith("SurfaceView") and
             "Background" not in l and "'" not in l]
    tareas = " ".join("/proc/%s/task/*/stat" % p for p, _ in procs)
    sonda = ("cat " + tareas + " 2>/dev/null; echo @F; for c in /sys/devices/system/cpu/cpu[0-9]*; do "
             "cat $c/cpufreq/scaling_cur_freq 2>/dev/null || echo 0; done; echo @G; "
             "cat /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null; echo @B; "
             "cat /sys/class/power_supply/battery/temp 2>/dev/null")
    usa_run_as = False
    cuadros = {}
    periodo = [0]

    def superficie():
        for capa in capas[:2]:
            code, out, err = adb("shell", "dumpsys SurfaceFlinger --latency '" + capa + "'", timeout=20)
            lineas = out.split("\n")
            if lineas and lineas[0].strip().isdigit():
                periodo[0] = int(lineas[0].strip())
            for l in lineas[1:]:
                p = l.split()
                if len(p) == 3 and all(x.isdigit() for x in p):
                    d, a, r = (int(x) for x in p)
                    if 0 < a < (1 << 62):
                        cuadros[a] = (d, r)

    muestras = []
    antes, t_antes = None, None
    inicio = time.time()
    for i in range(secs + 1):
        t = time.time()
        if usa_run_as:
            code, out, err = adb("shell", "run-as", PACKAGE, "sh", "-c", "'" + sonda + "'", timeout=20)
        else:
            code, out, err = adb("shell", sonda, timeout=20)
        partes = out.split("@F")
        hilos = _hilos(partes[0])
        if not hilos and not usa_run_as and i == 0:
            usa_run_as = True
            code, out, err = adb("shell", "run-as", PACKAGE, "sh", "-c", "'" + sonda + "'", timeout=20)
            partes = out.split("@F")
            hilos = _hilos(partes[0])
        resto = partes[1] if len(partes) > 1 else ""
        frec = resto.split("@G")[0].split()
        gpu = resto.split("@G")[1].split("@B")[0].split() if "@G" in resto else []
        bat = resto.split("@B")[1].split() if "@B" in resto else []
        if antes is not None:
            dt = max(0.05, t - t_antes)
            uso = []
            for tid, (nombre, ticks, nucleo) in hilos.items():
                if tid in antes:
                    pct = (ticks - antes[tid][1]) / dt  # (ticks de 10 ms: % de un nucleo)
                    if pct >= 3:
                        uso.append((pct, nombre, nucleo))
            uso.sort(reverse=True)
            muestras.append("%6.1f s  cpu %s  gpu %s  bat %s  | %s" % (
                t - inicio, "/".join(str(int(f) // 1000) for f in frec if f.isdigit()),
                "/".join(gpu), (str(int(bat[0]) / 10) + "C") if bat and bat[0].lstrip("-").isdigit() else "-",
                "  ".join("%s %d%%@%d" % (n, p, c) for p, n, c in uso[:12])))
        antes, t_antes = hilos, t
        if i % 1 == 0:
            superficie()
        espera = inicio + i + 1 - time.time()
        if espera > 0:
            time.sleep(espera)
    superficie()
    lineas = ["medida de %s, %d s, procesos %s, capas %s" % (PACKAGE, secs, procs, capas[:2]),
              "periodo de la pantalla %.2f ms" % (periodo[0] / 1e6), ""] + muestras + [""]
    tiempos = sorted(cuadros)
    if len(tiempos) > 2:
        t0 = tiempos[0]
        gaps = [(tiempos[k] - tiempos[k - 1], tiempos[k] - t0) for k in range(1, len(tiempos))]
        ord_ = sorted(g for g, _ in gaps)
        med = ord_[len(ord_) // 2]
        lineas.append("cuadros en pantalla: %d en %.1f s; intervalo mediano %.2f ms; >1.5x: %d; >2.5x: %d; >50 ms: %d" % (
            len(tiempos), (tiempos[-1] - t0) / 1e9, med / 1e6, sum(g > 1.5 * med for g, _ in gaps),
            sum(g > 2.5 * med for g, _ in gaps), sum(g > 50e6 for g, _ in gaps)))
        porseg = {}
        for g, at in gaps:
            if g > 1.5 * med:
                porseg.setdefault(int(at / 1e9), []).append(g / 1e6)
        for s in sorted(porseg):
            lineas.append("  s %3d: %s" % (s, " ".join("%.0f" % v for v in porseg[s][:20])))
        lineas.append("")
        lineas.append("los 30 mas largos (ms @ s): " + "  ".join("%.1f@%.1f" % (g / 1e6, at / 1e9)
                                                              for g, at in sorted(gaps, reverse=True)[:30]))
    name = "medida-%04d.txt" % number
    (DIR / name).write_text("\n".join(lineas) + "\n", encoding="utf-8")
    return {"archivo": name, "muestras": len(muestras), "cuadros": len(cuadros), "capas": capas[:2]}


def copiar_shaders(number):
    """(0.2.0-beta 135, Zax: «la precarga de shaders dura muy poco») Con la 133 la app cambio de paquete y empezo con su
    lista de shaders vacia (765 claves; la de antes tenia 12.771). Esto pasa a la de ahora la de la app de antes: sus
    claves, sus fuentes de vertices, su SPIR-V y el blob del controlador (user/cache/pipelines). Las dos apps se cierran
    (cada una escribe su lista al salir) y lo que tenia la de ahora se guarda antes en esta PC: nada se pierde."""
    origen, destino = PACKAGES["estuche"], PACKAGES["0475"]
    rel = "files/motor/user/cache/pipelines"
    patron = r"(?:keys|vertex|spirv)\.bin|driver-[0-9A-Za-z_-]+\.bin"
    if not installed(origen):
        raise ValueError("no esta instalada la app de antes (" + origen + ")")
    code, out, err = adb("shell", "run-as", origen, "ls", rel)
    if code != 0:
        raise ValueError("la app de antes no deja leer su carpeta: " + (err or out)[:200])
    nombres = [n for n in out.split() if re.fullmatch(patron, n)]
    if "keys.bin" not in nombres:
        raise ValueError("la app de antes no tiene lista de shaders: " + " ".join(out.split())[:200])
    adb("shell", "am", "force-stop", origen)
    adb("shell", "am", "force-stop", destino)
    time.sleep(1.0)
    respaldo = DIR / ("shaders-antes-%04d" % number)
    respaldo.mkdir(exist_ok=True)
    code, out, err = adb("shell", "run-as", destino, "ls", rel)
    guardados = {}
    for n in out.split() if code == 0 else []:
        if re.fullmatch(patron, n):
            c, data, e = adb("exec-out", "run-as", destino, "cat", rel + "/" + n, binary=True, timeout=600)
            if c != 0:
                raise ValueError("no se pudo guardar " + n + " de la app de ahora: " + e[:200])
            (respaldo / n).write_bytes(data)
            guardados[n] = len(data)
    copiados = {}
    for n in nombres:
        c, data, e = adb("exec-out", "run-as", origen, "cat", rel + "/" + n, binary=True, timeout=600)
        if c != 0 or not data:
            raise ValueError("no se pudo leer " + n + " de la app de antes: " + e[:200])
        destino_n = rel + "/" + n
        c2, o2, e2 = run_out([str(ADB), "shell", "run-as", destino, "sh", "-c",
                              "'mkdir -p " + rel + " && cat > " + destino_n + ".tmp && mv " + destino_n + ".tmp " + destino_n + "'"],
                             600, data)
        if c2 != 0:
            raise ValueError("no se pudo escribir " + n + ": " + e2.decode("utf-8", "replace")[:200])
        copiados[n] = len(data)
    return {"copiados": copiados, "guardados_antes": guardados, "respaldo": respaldo.name}


def do(number, verb, args):
    global PACKAGE  # (lo cambia «app»)
    if verb == "captura":
        in_app()   # (nunca una captura de otra app: una notificacion abierta, un mensaje)
        code, data, err = adb("exec-out", "screencap", "-p", binary=True, timeout=30)
        if code != 0 or len(data) < 1000:
            raise ValueError("no hubo captura: " + err[:200])
        name = "cap-%04d.png" % number
        (DIR / name).write_bytes(data)
        return {"archivo": name, "bytes": len(data), "frente": front()}
    if verb == "toque":
        x, y = ints(args, 2)
        in_app()
        adb("shell", "input", "tap", str(x), str(y))
        return {}
    if verb == "desliza":
        x1, y1, x2, y2, ms = ints(args, 5)
        if ms > 15000:
            raise ValueError("a lo sumo 15 segundos")
        in_app()
        adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms), timeout=30)
        return {}
    if verb in ("tecla", "mando"):
        if len(args) != 1 or args[0] not in KEYS:
            raise ValueError("teclas: " + " ".join(KEYS))
        in_app()
        adb("shell", "input", *(["gamepad"] if verb == "mando" else []), "keyevent", str(KEYS[args[0]]))
        return {}
    if verb == "abrir":
        adb("shell", "monkey", "-p", PACKAGE, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(1.5)
        return {"frente": front()}
    if verb == "cerrar":
        adb("shell", "am", "force-stop", PACKAGE)
        return {}
    if verb == "frente":
        return {"frente": front(), "pantalla": screen()}
    if verb == "app":
        if len(args) != 1 or args[0] not in PACKAGES:
            raise ValueError("app beta | app 0475")
        PACKAGE = PACKAGES[args[0]]
        os.environ["ZAX_PAQUETE"] = PACKAGE
        return {"app": PACKAGE, "instalada": installed(PACKAGE)}
    if verb == "listar":
        sub = args[0] if args else ""
        if sub and (not re.fullmatch(r"(?:[A-Za-z0-9_.-]+/){0,3}[A-Za-z0-9_.-]+", sub) or ".." in sub):
            raise ValueError("una carpeta dentro de motor/")
        code, out, err = adb("shell", "run-as", PACKAGE, "ls", "-la", "files/motor" + ("/" + sub if sub else ""), timeout=60)
        if code != 0:
            raise ValueError("no se pudo listar: " + (err or out)[:200])
        return {"lista": out[-3000:]}
    if verb == "preparado":
        out = {"carpeta": str(PREPARADO)}
        for i, name in enumerate(PAR):
            f = preparado(i)
            if f.is_file():
                out[name] = {"bytes": f.stat().st_size, "fecha": time.strftime("%Y-%m-%d %H:%M", time.localtime(f.stat().st_mtime))}
        if preparado(1).is_file():
            out["id"] = preparado(1).read_text(encoding="ascii", errors="replace").strip()[:80]
        estado = ROOT / "build" / "preparar-beta" / "resultado.txt"
        if estado.is_file():
            out["resultado"] = estado.read_text(encoding="utf-8", errors="replace")[:800]
        return out
    if verb == "preparar":
        proc = subprocess.Popen(["cmd", "/c", str(ROOT / "PREPARAR-JUEGO-BETA.bat")], stdin=subprocess.DEVNULL, cwd=str(ROOT),
                                creationflags=getattr(subprocess, "CREATE_NEW_CONSOLE", 0))
        try:
            proc.wait(timeout=3 * 3600)
        except subprocess.TimeoutExpired:
            kill_tree(proc)
            raise ValueError("la preparacion paso de tres horas")
        estado = ROOT / "build" / "preparar-beta" / "resultado.txt"
        return {"resultado": estado.read_text(encoding="utf-8", errors="replace")[:1500] if estado.is_file() else "sin resultado.txt"}
    if verb == "colocar-biblioteca":
        if len(args) != 1 or not re.fullmatch(r"[A-Za-z0-9 _.-]{1,60}", args[0]) or ".." in args[0]:
            raise ValueError("pide la carpeta del juego en el telefono, como MH4U")
        for i, name in enumerate(PAR):
            if not preparado(i).is_file():
                raise ValueError("no esta hecha la biblioteca de la beta (" + name + "): primero «preparar»")
        if not preparado(1).read_text(encoding="ascii", errors="replace").strip().startswith("mh4dc-"):
            raise ValueError("el .id de " + str(PREPARADO) + " no es el de la beta")
        carpeta = "/sdcard/" + args[0]
        code, out, _ = adb("shell", "ls '" + carpeta + "'")
        if code != 0:
            raise ValueError("no esta la carpeta " + carpeta)
        hay = out.split()
        respaldo = carpeta + "/respaldo-0.4.x"
        movidos = []
        if any(n in hay for n in PAR + PAR_ANTES):
            code, out, _ = adb("shell", "ls '" + respaldo + "' 2>/dev/null")
            if any(n in out.split() for n in PAR + PAR_ANTES):
                raise ValueError("ya hay un respaldo en " + respaldo + ": no se pisa; dile a Zax que lo mire")
            adb("shell", "mkdir -p '" + respaldo + "'")
            for n in PAR + PAR_ANTES:
                if n in hay:
                    code, out, err = adb("shell", "mv '" + carpeta + "/" + n + "' '" + respaldo + "/" + n + "'")
                    if code != 0:
                        raise ValueError("no se pudo apartar " + n + ": " + (err or out)[:200])
                    movidos.append(n)
        for i, n in enumerate(PAR):
            code, out, err = adb("push", str(preparado(i)), carpeta + "/" + n, timeout=900)
            if code != 0:
                raise ValueError("no se pudo copiar " + n + ": " + (err or out)[-300:])
        return {"colocados": list(PAR), "en": carpeta, "apartados_a": respaldo if movidos else "", "apartados": movidos}
    if verb == "log":
        py = sys.executable
        code, out, err = run_out([py, "-B", str(ROOT / "tools" / "traer_log_del_telefono.py")], 300)
        return {"salida": out.decode("utf-8", "replace")[-1500:]}
    if verb == "ajustes":
        # (171, Zax, 6-12-2026: «preparate para conseguir el mapeado de botones y hud general; ajustes graficos no»)
        py = sys.executable
        code, out, err = run_out([py, "-B", str(ROOT / "tools" / "traer_ajustes_del_telefono.py")], 300)
        result = ROOT / "build" / "traer-ajustes" / "resultado.txt"
        return {"salida": out.decode("utf-8", "replace")[-1200:],
                "resultado": result.read_text(encoding="utf-8", errors="replace")[:300] if result.is_file() else ""}
    if verb == "registro-app":
        lines = ints(args, 1)[0] if args else 600
        code, out, err = adb("shell", "ps", "-A", "-o", "PID,NAME")
        pids = [l.split()[0] for l in out.splitlines()[1:] if len(l.split()) >= 2 and l.split()[1].startswith(PACKAGE)]
        text = ""
        for pid in pids:
            code, out, err = adb("logcat", "-d", "-v", "time", "-t", str(max(10, min(lines, 5000))), "--pid=" + pid)
            text += "== proceso " + pid + "\n" + out + "\n"
        name = "registro-app-%04d.txt" % number
        (DIR / name).write_text(text, encoding="utf-8")
        return {"archivo": name, "procesos": len(pids)}
    if verb == "vistas":
        code, out, err = adb("shell", "dumpsys", "activity", "top")
        keep, kept = False, []
        for line in out.splitlines():
            head = line.lstrip()
            if line.startswith("TASK") or head.startswith("ACTIVITY "):
                keep = PACKAGE in line
            if keep:
                kept.append(line)
        name = "vistas-%04d.txt" % number
        (DIR / name).write_text("\n".join(kept) + "\n", encoding="utf-8")
        return {"archivo": name, "lineas": len(kept)}
    if verb == "leer":
        if len(args) != 1:
            raise ValueError("pide una ruta")
        path = app_path(args[0])
        code, data, err = adb("exec-out", "run-as", PACKAGE, "cat", path, binary=True, timeout=60)
        if code != 0:
            raise ValueError("no se pudo leer: " + err[:200])
        name = "app-" + args[0].replace("/", "-")
        (DIR / name).write_bytes(data)
        return {"archivo": name, "bytes": len(data)}
    if verb == "escribir":
        if len(args) != 2 or not re.fullmatch(r"[A-Za-z0-9_.-]+\.txt", args[1]):
            raise ValueError("pide la ruta en la app y un archivo de build/puente")
        path = app_path(args[0])
        if not re.fullmatch(r"motor/sonda[A-Za-z0-9_.-]*\.txt", args[0]):
            raise ValueError("solo se escribe motor/sonda*.txt")
        data = (DIR / args[1]).read_bytes()
        if len(data) > 65536:
            raise ValueError("a lo sumo 64 KB")
        code, out, err = run_out([str(ADB), "shell", "run-as", PACKAGE, "sh", "-c", "'cat > " + path + "'"], 60, data)
        if code != 0:
            raise ValueError("no se pudo escribir: " + err.decode("utf-8", "replace")[:200])
        return {"bytes": len(data)}
    if verb == "instalar":
        if len(args) != 1 or not re.fullmatch(r"build/(?:\d{4}|beta-[0-9.]+)-entrega/MH4U-Project-Zax-[A-Za-z0-9_.-]+\.apk", args[0]):
            raise ValueError("solo un APK del proyecto: build/NNNN-entrega/MH4U-Project-Zax-....apk")
        apk = ROOT / args[0]
        if not apk.is_file():
            raise ValueError("no esta " + args[0])
        code, out, err = adb("install", "-r", str(apk), timeout=600)
        if code != 0 or "Success" not in out:
            raise ValueError("no se instalo: " + (out + err)[-300:])
        return {"instalado": args[0]}
    if verb == "compilar":
        # (0.2.0-beta 135) «compilar 0475»: el motor de la 0.2.0-beta (COMPILAR-MOTOR-0475.bat, su resultado en build/motor)
        if args and args != ["0475"]:
            raise ValueError("compilar | compilar 0475")
        bat, carpeta = ("COMPILAR-MOTOR-0475.bat", "motor") if args else ("COMPILAR-MOTOR.bat", "motor050")
        # (en su propia ventana, para que Zax vea compilar; su «pause» del final no espera a nadie: sin teclado)
        proc = subprocess.Popen(["cmd", "/c", str(ROOT / bat)], stdin=subprocess.DEVNULL, cwd=str(ROOT),
                                creationflags=getattr(subprocess, "CREATE_NEW_CONSOLE", 0))
        try:
            proc.wait(timeout=3600)
        except subprocess.TimeoutExpired:
            kill_tree(proc)
            raise ValueError("la compilacion paso de una hora")
        result = ROOT / "build" / carpeta / "resultado.txt"  # (beta 0.1.0: el motor propio en motor050; la 0475 en motor)
        return {"resultado": result.read_text(encoding="utf-8", errors="replace")[:800] if result.is_file() else "sin resultado.txt"}
    if verb == "copiar-shaders":
        return copiar_shaders(number)
    if verb == "medir":
        return medir(number, args)
    raise ValueError("orden desconocida")


def quiet_console():
    """Un clic en la ventana no detiene el programa (la «edicion rapida» de la consola lo dejaba esperando)."""
    try:
        import ctypes
        kernel = ctypes.windll.kernel32
        handle = kernel.GetStdHandle(-10)
        mode = ctypes.c_uint()
        if kernel.GetConsoleMode(handle, ctypes.byref(mode)):
            kernel.SetConsoleMode(handle, (mode.value & ~0x0040) | 0x0080)
    except Exception:
        pass


def beat_write(text):
    """El latido, sin que un archivo ocupado un instante (lo lee la maquina virtual) detenga nada."""
    try:
        tmp = DIR / "vivo.tmp"
        tmp.write_text(text, encoding="utf-8")
        os.replace(tmp, DIR / "vivo.txt")
    except OSError:
        try:
            (DIR / "vivo.txt").write_text(text, encoding="utf-8")
        except OSError:
            pass


def only_one():
    """Un solo puente a la vez: dos cumplirian cada orden dos veces. El candado se suelta al cerrar la ventana."""
    try:
        import msvcrt
        lock = open(DIR / "candado.txt", "a+")
        lock.seek(0)
        msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        return lock
    except OSError:
        return None
    except ImportError:
        return True


def main():
    DIR.mkdir(parents=True, exist_ok=True)
    quiet_console()
    lock = only_one()
    if lock is None:
        print("Ya hay un puente abierto en otra ventana. Cierra una de las dos.")
        return 1
    if not ADB.is_file():
        print("No esta adb en", ADB, "- dile a Claude: «no hay adb».")
        return 1
    server()
    code, out, _ = adb("devices")
    ready = [l.split("\t")[0] for l in out.splitlines()[1:] if l.endswith("\tdevice")]
    if len(ready) != 1:
        print("Tiene que haber un telefono conectado y autorizado (veo %d). Conectalo, acepta la depuracion y abre esto otra vez." % len(ready))
        return 1
    model = adb("shell", "getprop ro.product.model")[1].strip()
    choose_package()
    for old in list(DIR.glob("pedido-*.json")):   # (ordenes de una vez anterior: no se cumplen)
        try:
            old.unlink()
        except OSError:
            pass
    say("Puente abierto con %s (app: %s). Claude puede manejar MH4U-Project Zax en este telefono mientras esta ventana siga abierta." % (model, PACKAGE))
    say("Para terminar, cierra esta ventana.")
    last = time.time()
    beat = 0
    try:
        size = "x".join(map(str, screen()))
    except Exception:
        size = "0x0"
    while True:
        if time.time() - beat > 2:
            beat_write("%d %s %s\n" % (time.time(), model, size))
            beat = time.time()
        try:
            orders = sorted(DIR.glob("pedido-*.json"))
        except OSError:
            orders = []
        if not orders:
            if time.time() - last > IDLE_HOURS * 3600:
                say("Sin ordenes en %d horas: el puente se cierra." % IDLE_HOURS)
                return 0
            time.sleep(0.25)
            continue
        order = orders[0]
        last = time.time()
        m = re.fullmatch(r"pedido-(\d{4,6})\.json", order.name)
        answer = {"ok": False}
        number = int(m.group(1)) if m else 0
        try:
            time.sleep(0.05)
            data = json.loads(order.read_text(encoding="utf-8"))
            verb, args = str(data.get("verbo", "")), [str(a) for a in data.get("args", [])]
            if verb == "fin":
                say("orden %d: fin" % number)
                order.unlink()
                (DIR / ("resp-%04d.json" % number)).write_text(json.dumps({"ok": True}), encoding="utf-8")
                return 0
            say("orden %d: %s %s" % (number, verb, " ".join(args)))
            if verb != "compilar":
                server()
            answer = do(number, verb, args)
            answer["ok"] = True
        except Exception as error:   # (la orden falla; el puente sigue)
            answer = {"ok": False, "error": str(error)[:400]}
            say("   no: " + answer["error"])
        for attempt in range(20):   # (la orden se quita si o si: una que se quedara se cumpliria otra vez)
            try:
                order.unlink()
                break
            except FileNotFoundError:
                break
            except OSError:
                time.sleep(0.1)
        for attempt in range(20):
            try:
                tmp = DIR / ("resp-%04d.tmp" % number)
                tmp.write_text(json.dumps(answer, ensure_ascii=False), encoding="utf-8")
                os.replace(tmp, DIR / ("resp-%04d.json" % number))
                break
            except OSError:
                time.sleep(0.1)
        beat = 0


if __name__ == "__main__":
    sys.exit(main() or 0)
