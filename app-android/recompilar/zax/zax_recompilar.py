#!/usr/bin/env python3
"""MH4U-Project Zax: el código del juego, creado EN EL TELÉFONO (Zax, 0.4.74: «quiero mi base apk»).

    zax_recompilar.py --actualizacion UPDATE.cia [--juego GAME.cci] [--mods CARPETA]
                      --trabajo CARPETA --destino CARPETA --cc COMPILADOR
                      [--compiladores N] [--id ID] [--limpiar]

Lo corre ZaxRecompilador.java con el Python que bajó (python.org) y el Zig que bajó (PyPI, ziglang 0.13.0), a través de
los lanzadores nuestros del APK (app_native/zax_lanzador.c): --cc es libzaxzig.so. Dirige el recompilador, que no es
nuestro: tools/build_game.py de mh4n (de CompaLarios18, con los cambios de khorne-hub), con los mismos argumentos que en
una PC (--native --android, los shaders del juego con --romfs, los mods de código de la carpeta del juego con
--game-mods), así que lo que el recompilador acepta y comprueba en una PC lo acepta y lo comprueba aquí.

Avisos para la app, en líneas que empiezan con «#zax » (el resto es lo que dice el recompilador, para el registro):
    #zax proceso PID                 el primer proceso de la recompilación (la app le manda sus señales)
    #zax id ID                       el id de librería que dan estas herramientas
    #zax etapa ETAPA [DETALLE]       leer, traducir, compilar, instalar
    #zax avance ETAPA HECHOS TOTAL   cuánto va de traducir (funciones) o de compilar (archivos)
    #zax fallo CLASE TEXTO           por qué paró: espacio, destino, herramientas, leer, memoria, traducir, compilar, instalar
    #zax listo RUTA                  la librería está en su sitio, con su .id al lado

Seguir donde se quedó: la carpeta de trabajo se conserva entre una vez y otra. El recompilador escribe el C solo donde
cambia y compila otra vez un objeto solo si su C es más nuevo, así que una vez cortada (la app cerrada, el teléfono
caliente, sin batería) sigue desde los objetos ya hechos; un objeto que el corte dejó a medias se encuentra aquí y se
hace de nuevo. Además, lo de antes de compilar (leer los archivos, los mods, el análisis y la traducción a C, los
sombreadores: minutos de todos los núcleos en un teléfono) se rehace solo si cambió algo de lo que sale: al terminarlo,
entradas.txt guarda una huella de lo que entró (la actualización, el juego, los mods, estas herramientas y el Python) y
otra de lo que salió (el C); con las dos iguales, va directo a compilar lo que falte (build_game.py --compile-only).

Todo lo que se escribe sale del juego del propio jugador y se queda en su teléfono.
"""
from __future__ import annotations

import argparse
import errno
import gc
import hashlib
import io
import os
import re
import shutil
import struct
import sys
import threading
import time
import traceback

AQUI = os.path.dirname(os.path.abspath(__file__))
RAIZ = os.path.dirname(AQUI)                       # (la carpeta donde se abrió herramientas.zip)
sys.path.insert(0, os.path.join(RAIZ, "tools"))

import build_game  # noqa: E402

# (0.2.0-beta 134, Zax: «que salga con ese nombre») la librería del juego, y su .id, se llaman así en la carpeta del juego;
# el recompilador la deja con su propio nombre en su carpeta de trabajo (SALIDA) y aquí se copia con este
LIBRERIA = "libmh4u_code_projectzax.so"
SALIDA = "libmh4u_code_native.so"
# lo que necesita la carpeta de trabajo: el C traducido (~330 MB), sus objetos (~140 MB) y las copias de Zig (~140 MB)
ESPACIO = 800 << 20
ENTRADAS = "entradas.txt"
_salida = sys.stdout


def avisar(*partes) -> None:
    """Una línea «#zax» para la app, siempre a la salida de verdad (sys.stdout puede estar desviada)."""
    _salida.write("#zax " + " ".join(str(p) for p in partes) + "\n")
    _salida.flush()


# ---- las huellas, para saber si lo de antes de compilar sirve todavía

TODO_ENTERO = 128 << 20   # un archivo hasta este tamaño entra en la huella entero (la actualización: 48 MB, menos de 1 s)...
PUNTAS = 1 << 20          # ...uno mayor (el juego: GB) por su tamaño, su fecha y sus dos puntas
PEQUENO = 64 << 10        # en los mods: los archivos de código enteros, y los pequeños (un orden, un interruptor)
DE_CODIGO = {"code.bin", "code.ips", "code.bps", "exheader.bin"}
CARPETAS_HERRAMIENTAS = ("tools", "config", "zax")
SIN_CARPETAS = {"__pycache__", "ghidra", "native", "harness", "tests"}
SIN_EXTENSIONES = (".pyc", ".exe", ".dll", ".so")


def huella_archivo(ruta: str) -> str:
    st = os.stat(ruta)
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        if st.st_size <= TODO_ENTERO:
            for trozo in iter(lambda: f.read(1 << 20), b""):
                h.update(trozo)
            return f"{st.st_size} {h.hexdigest()}"
        h.update(f.read(PUNTAS))
        f.seek(-PUNTAS, os.SEEK_END)
        h.update(f.read(PUNTAS))
    return f"{st.st_size} {st.st_mtime_ns} {h.hexdigest()}"


def huella_carpeta(arriba: str | None, entero=lambda nombre, tam: True, sin_carpetas=(), sin_extensiones=()) -> str:
    """Cada carpeta y archivo debajo de `arriba`, en orden: los bytes de un archivo si entero(nombre, tamaño), si no su
    tamaño."""
    if not arriba or not os.path.isdir(arriba):
        return "ninguna"
    h = hashlib.sha256()
    for donde, carpetas, nombres in os.walk(arriba):
        carpetas[:] = sorted(c for c in carpetas if c not in sin_carpetas)
        rel = os.path.relpath(donde, arriba).replace(os.sep, "/")
        h.update(f"c {rel}\n".encode("utf-8", "surrogateescape"))
        for n in sorted(nombres):
            if sin_extensiones and n.endswith(sin_extensiones):
                continue
            ruta = os.path.join(donde, n)
            tam = os.path.getsize(ruta)
            h.update(f"a {rel}/{n} {huella_archivo(ruta) if entero(n, tam) else tam}\n".encode("utf-8", "surrogateescape"))
    return h.hexdigest()


def huella_mods(carpeta: str | None) -> str:
    return huella_carpeta(carpeta, lambda nombre, tam: nombre.lower() in DE_CODIGO or tam <= PEQUENO)


def huella_herramientas() -> str:
    return hashlib.sha256("".join(f"{c} {huella_carpeta(os.path.join(RAIZ, c), sin_carpetas=SIN_CARPETAS, sin_extensiones=SIN_EXTENSIONES)}\n"
                                  for c in CARPETAS_HERRAMIENTAS).encode()).hexdigest()


def lo_que_salio(salida: str) -> str:
    """Lo que dejó lo de antes de compilar: el C (out/recomp/src, nombres y tamaños) y el exheader del juego."""
    src = os.path.join(salida, "recomp", "src")
    nombres = sorted(os.listdir(src)) if os.path.isdir(src) else []
    if "funcs.h" not in nombres or "table.c" not in nombres:
        return "nada"
    h = hashlib.sha256()
    for n in nombres:
        h.update(f"{n} {os.path.getsize(os.path.join(src, n))}\n".encode("utf-8", "surrogateescape"))
    exheader = os.path.join(salida, "dump", "exheader.bin")
    h.update(huella_archivo(exheader).encode() if os.path.isfile(exheader) else b"sin exheader")
    return h.hexdigest()


def leer_entradas(trabajo: str) -> tuple[str, str]:
    try:
        with open(os.path.join(trabajo, ENTRADAS), encoding="utf-8", errors="replace") as f:
            primera = f.readline().split()
        return (primera[0], primera[1]) if len(primera) >= 2 else ("", "")
    except OSError:
        return "", ""


def guardar_entradas(trabajo: str, entro: str, salio: str, lineas: list[str]) -> None:
    ruta = os.path.join(trabajo, ENTRADAS)
    with open(ruta + ".parte", "w", encoding="utf-8", errors="replace") as f:
        f.write(f"{entro} {salio}\n" + "\n".join(lineas) + "\n")
    os.replace(ruta + ".parte", ruta)


def quitar(ruta: str) -> None:
    try:
        os.remove(ruta)
    except OSError:
        pass


# ---- lo que dice el recompilador, convertido en etapas

class Etapas(io.TextIOBase):
    """La salida de build_game.py pasa tal cual (al registro), y de sus líneas salen las etapas y el avance."""

    SENALES = [
        (re.compile(r"^extracting "), "leer", "extraer"),
        (re.compile(r"^version: "), "leer", "version"),
        (re.compile(r"^code mods: "), "leer", "mods"),
        (re.compile(r"^recompiling"), "traducir", "analizar"),
        (re.compile(r"^geometry shaders"), "traducir", "sombreadores"),
        (re.compile(r"^compiling with "), "compilar", "compilar"),
        (re.compile(r"^linked "), "compilar", "enlazar"),
    ]
    ANALIZADAS = re.compile(r"analysed (\d+)/(\d+)")
    # Los pasos de la traducción y la parte de su tiempo que toma cada uno (medido en un teléfono de 4 GB y en una PC:
    # la escritura del C y el primer análisis son casi todo); el avance de «traducir» va por ellos
    PASOS = (("primero", 0.30), ("cobertura", 0.06), ("punteros", 0.06), ("segundo", 0.12), ("escribir", 0.44),
             ("sombreadores", 0.02))

    def __init__(self):
        super().__init__()
        self.etapa, self.detalle = "leer", ""
        self.pendiente = ""
        self.al_cambiar = None
        self.hecho = {}       # (cada paso de la traducción, de 0 a 1)
        self.funciones = 0
        self.dicho = None

    def writable(self):
        return True

    def write(self, s):
        _salida.write(s)
        self.pendiente += s
        while "\n" in self.pendiente:
            linea, self.pendiente = self.pendiente.split("\n", 1)
            self.linea(linea.strip())
        return len(s)

    def flush(self):
        _salida.flush()

    def linea(self, texto: str) -> None:
        for senal, etapa, detalle in self.SENALES:
            if senal.search(texto) and (etapa, detalle) != (self.etapa, self.detalle):
                self.poner(etapa, detalle)
        m = self.ANALIZADAS.search(texto)
        if m:
            self.paso("segundo", int(m.group(1)) / max(1, int(m.group(2))), int(m.group(2)))

    def poner(self, etapa: str, detalle: str = "") -> None:
        self.etapa, self.detalle = etapa, detalle
        avisar("etapa", etapa, detalle) if detalle else avisar("etapa", etapa)
        if self.al_cambiar:
            self.al_cambiar(etapa, detalle)

    def paso(self, nombre: str, parte: float, funciones: int = 0) -> None:
        """Un paso de la traducción va por aquí (0 a 1, nunca atrás; los anteriores ya acabaron): «#zax avance traducir»,
        en funciones (la app muestra «N / M funciones»), la parte de toda la traducción que ya está."""
        nombres = [n for n, _ in self.PASOS]
        if nombre not in nombres:
            return
        for anterior in nombres[:nombres.index(nombre)]:
            self.hecho[anterior] = 1.0
        self.hecho[nombre] = max(self.hecho.get(nombre, 0.0), min(1.0, parte))
        self.funciones = max(self.funciones, funciones)
        total = self.funciones or 1
        llevado = sum(peso * self.hecho.get(n, 0.0) for n, peso in self.PASOS)
        ahora = (min(total, round(llevado * total)), total)
        if ahora != self.dicho:
            self.dicho = ahora
            avisar("avance", "traducir", *ahora)


class Cola(io.TextIOBase):
    """Los errores pasan tal cual, y se guardan los últimos 64 KB (para saber, tras un fallo, qué dijo el compilador)."""

    def __init__(self):
        super().__init__()
        self.texto = ""

    def writable(self):
        return True

    def write(self, s):
        sys.__stderr__.write(s)
        self.texto = (self.texto + s)[-(64 << 10):]
        return len(s)

    def flush(self):
        sys.__stderr__.flush()


# ---- objetos a medias, y el avance de la compilación

def objeto_entero(ruta: str) -> bool:
    """Un ELF de 64 bits cuya tabla de secciones cabe en el archivo: uno cortado mientras se escribía no la tiene."""
    try:
        tam = os.path.getsize(ruta)
        with open(ruta, "rb") as f:
            cabecera = f.read(64)
        if len(cabecera) < 64 or cabecera[:4] != b"\x7fELF" or cabecera[4] != 2:
            return False
        secciones = struct.unpack_from("<Q", cabecera, 0x28)[0]
        tam_entrada, cuantas = struct.unpack_from("<HH", cabecera, 0x3A)
        return 0 < secciones and secciones + tam_entrada * cuantas <= tam
    except OSError:
        return False


def quitar_objetos_cortados(carpeta: str) -> int:
    quitados = 0
    for n in os.listdir(carpeta) if os.path.isdir(carpeta) else []:
        ruta = os.path.join(carpeta, n)
        if n.endswith(".o") and not objeto_entero(ruta):
            quitar(ruta)
            quitados += 1
    return quitados


class AvanceDeCompilar(threading.Thread):
    """Mientras compila: cuántos de los C ya tienen su objeto al día (el recompilador lo dice solo cada 20)."""

    def __init__(self, recomp: str):
        super().__init__(daemon=True)
        self.src, self.obj = os.path.join(recomp, "src"), os.path.join(recomp, "obj")
        self.parar = threading.Event()

    def contar(self) -> tuple[int, int]:
        fuentes = [n[:-2] for n in os.listdir(self.src) if n.endswith(".c")]
        objetos = {}
        for o in os.listdir(self.obj) if os.path.isdir(self.obj) else []:
            # (recomp/build.py los llama «<C>-<nivel>-<variante>.o», f00100000-O1-edffb57f.o: el C es lo de antes de
            # sus dos últimos guiones. Hasta 0.4.74 se quitaba uno solo, nada coincidía y el avance se quedaba en 0)
            partes = o[:-2].rsplit("-", 2) if o.endswith(".o") else []
            if len(partes) == 3:
                base = partes[0]
                objetos[base] = max(objetos.get(base, 0.0), os.path.getmtime(os.path.join(self.obj, o)))
        hechos = sum(1 for f in fuentes if objetos.get(f, -1.0) >= os.path.getmtime(os.path.join(self.src, f + ".c")))
        return hechos, len(fuentes) + 1  # (+1: el pegamento de la librería, rc_dll.c)

    def run(self):
        dicho = None
        while not self.parar.wait(3):
            try:
                ahora = self.contar()
            except OSError:
                continue
            if ahora != dicho:
                dicho = ahora
                avisar("avance", "compilar", *ahora)


# ---- menos memoria para la traducción (la misma C sale): un teléfono de 3 o 4 GB

def ahorrar_memoria() -> None:
    """La traducción guarda mucho más de lo que necesita a la vez; aquí suelta cada cosa cuando ya no se lee:
     - el primer análisis (sus funciones, y los conjuntos de lo que cubre su código) vive hasta que recompile() vuelve,
       aunque solo sirve para buscar código en los datos: se vacía en cuanto esa búsqueda acaba;
     - build_game.py conserva lo que devuelve recompile() hasta el final, con todas las funciones, y solo lee de ello el
       informe y los problemas: las funciones se sueltan al volver;
     - cada instrucción guarda su C como textos, y casi todos son los mismos pocos miles: una sola copia de cada uno;
     - el recolector de ciclos recorre todo lo que guarda el análisis (en un teléfono de 4 GB, mucho está en el swap y
       cada pasada lo trae de vuelta), y la traducción no hace ciclos que valga la pena recoger: apagado mientras dura;
     - la caché de instrucciones del analizador, con un número por clave en vez de una tupla;
     - las instrucciones con __slots__ en vez de un diccionario cada una (la misma clase de datos, con los mismos campos).
    """
    rc = build_game.recompile
    from recomp import analysis, arm, emit, insn, thumb

    primeros = []
    cubrir, punteros, traducir = rc.code_cover, rc.data_pointer_entries, rc.recompile

    def code_cover(funcs):
        primeros.append(funcs)
        return cubrir(funcs)

    def data_pointer_entries(img, an, segments, known, cover, fall_into, *resto, **kw):
        encontrados = punteros(img, an, segments, known, cover, fall_into, *resto, **kw)
        for conjuntos in (cover, fall_into):
            for s in conjuntos.values():
                s.clear()
        known.clear()
        for funcs in primeros:
            funcs.clear()
        primeros.clear()
        gc.collect()
        return encontrados

    def recompile(*a, **k):
        habia = gc.isenabled()
        gc.disable()
        try:
            resultado = traducir(*a, **k)
        finally:
            if habia:
                gc.enable()
        resultado.pop("funcs", None)
        gc.collect()
        return resultado

    rc.code_cover, rc.data_pointer_entries, rc.recompile = code_cover, data_pointer_entries, recompile

    def una_copia(decodificar):
        def decodifica(self, *a, **k):
            ins = decodificar(self, *a, **k)
            if ins.body:
                ins.body = [sys.intern(t) for t in ins.body]
            if ins.pcexpr:
                ins.pcexpr = sys.intern(ins.pcexpr)
            return ins
        return decodifica

    arm.ArmTranslator.decode = una_copia(arm.ArmTranslator.decode)
    thumb.ThumbTranslator.decode = una_copia(thumb.ThumbTranslator.decode)

    class CacheNumerada(dict):
        """(dirección, modo, vector) -> un número: dirección << 8 | vector << 1 | thumb; lo raro, con su tupla."""
        __slots__ = ()

        @staticmethod
        def clave(k):
            direccion, modo, vector = k
            return direccion << 8 | vector << 1 | (modo != "arm") if 0 <= vector < 128 else k

        def get(self, k, defecto=None):
            return dict.get(self, self.clave(k), defecto)

        def __setitem__(self, k, v):
            dict.__setitem__(self, self.clave(k), v)

    crear = analysis.Analyzer.__init__

    def analizador(self, *a, **k):
        crear(self, *a, **k)
        if type(getattr(self, "_cache", None)) is dict and not self._cache:
            self._cache = CacheNumerada()

    analysis.Analyzer.__init__ = analizador

    import dataclasses
    comun = insn.Insn
    if sys.version_info >= (3, 10) and dataclasses.is_dataclass(comun) and not hasattr(comun, "__slots__"):
        campos = []
        for c in dataclasses.fields(comun):
            if c.default is not dataclasses.MISSING:
                campos.append((c.name, c.type, dataclasses.field(default=c.default)))
            elif c.default_factory is not dataclasses.MISSING:
                campos.append((c.name, c.type, dataclasses.field(default_factory=c.default_factory)))
            else:
                campos.append((c.name, c.type))
        propias = {n: v for n, v in vars(comun).items() if isinstance(v, property)}
        ligera = dataclasses.make_dataclass("Insn", campos, slots=True, namespace=propias)
        ligera.__module__, ligera.__doc__ = comun.__module__, comun.__doc__
        for modulo in (insn, analysis, arm, thumb, emit, rc):
            if getattr(modulo, "Insn", None) is comun:
                modulo.Insn = ligera


# ---- cuánto va la traducción, desde dentro de recompile() (la misma C sale)

def contar_traduccion(etapas: Etapas) -> None:
    """recompile() solo decía algo en su segundo análisis («analysed N/M»): la pantalla se quedaba minutos quieta en el
    10 %. Aquí cada paso dice cuánto lleva cada ~2 s («#zax avance traducir»), y el registro tiene una línea por cada
    décimo de paso."""
    from recomp import analysis
    from recomp import emit as emisor
    rc = build_game.recompile
    analizar_todo, analizar = analysis.Analyzer.analyze_all, analysis.Analyzer.analyze
    cubrir, punteros, escribir, traducir = rc.code_cover, rc.data_pointer_entries, emisor.FunctionEmitter.function, rc.recompile
    va = {"paso": "", "hechos": 0, "de": 1, "funciones": 0, "cuando": 0.0, "decimo": -1}
    palabras = {"primero": "analizando el código", "cobertura": "dónde está el código", "punteros": "buscando código en los datos",
                "segundo": "analizándolo otra vez", "escribir": "escribiendo el C", "sombreadores": "los sombreadores de geometría"}

    def decir(ya=False):
        t = time.monotonic()
        if not ya and t - va["cuando"] < 2:
            return
        va["cuando"] = t
        parte = min(1.0, va["hechos"] / max(1, va["de"]))
        funciones = va["funciones"] or (va["de"] if va["paso"] in ("primero", "segundo") else 0)
        etapas.paso(va["paso"], parte, funciones)
        decimo = int(parte * 10)
        if decimo != va["decimo"]:
            va["decimo"] = decimo
            print(f"  traducción: {palabras.get(va['paso'], va['paso'])}, {va['hechos']} de {va['de']}", flush=True)

    def empezar(paso, de):
        va.update(paso=paso, hechos=0, de=max(1, de), decimo=-1)
        decir(True)

    def analyze_all(self, entries, progress=None):
        empezar("segundo" if progress else "primero", len(entries))
        funcs = analizar_todo(self, entries, progress)
        va["hechos"] = va["de"] = len(funcs)
        if progress:
            va["funciones"] = len(funcs)
        decir(True)
        return funcs

    def analyze(self, *a, **k):
        if va["paso"] in ("primero", "segundo"):
            va["hechos"] += 1
            decir()
        return analizar(self, *a, **k)

    class Contadas:
        """Las funciones del primer análisis, contadas mientras code_cover() las recorre; lo demás, al diccionario."""

        def __init__(self, funcs):
            self.funcs = funcs

        def values(self):
            for f in self.funcs.values():
                va["hechos"] += 1
                if va["hechos"] % 256 == 0:
                    decir()
                yield f

        def __getattr__(self, nombre):
            return getattr(self.funcs, nombre)

    def code_cover(funcs):
        empezar("cobertura", len(funcs))
        return cubrir(Contadas(funcs))

    def data_pointer_entries(img, an, segments, *resto, **kw):
        # (lee cada palabra de los segmentos de datos: esas lecturas se cuentan; las del análisis, no)
        tramos = [(inicio, inicio + tam) for inicio, tam in segments]
        empezar("punteros", sum(tam // 4 for _, tam in segments))
        leer = img.read32

        def contada(direccion):
            for desde, hasta in tramos:
                if desde <= direccion < hasta:
                    va["hechos"] += 1
                    if va["hechos"] % 4096 == 0:
                        decir()
                    break
            return leer(direccion)
        try:
            img.read32 = contada
        except AttributeError:  # (una imagen que no admite atributos propios: sin contar)
            pass
        try:
            return punteros(img, an, segments, *resto, **kw)
        finally:
            if img.__dict__.get("read32") is contada:
                del img.read32
            va["hechos"] = va["de"]
            decir(True)

    def function(self, f):
        if va["paso"] != "escribir":
            empezar("escribir", va["funciones"])
        va["hechos"] += 1
        decir()
        return escribir(self, f)

    def recompile(*a, **k):
        resultado = traducir(*a, **k)
        empezar("sombreadores", 1)  # (lo siguiente de build_game.py: la tabla de la versión y los sombreadores del juego)
        return resultado

    analysis.Analyzer.analyze_all, analysis.Analyzer.analyze = analyze_all, analyze
    emisor.FunctionEmitter.function = function
    rc.code_cover, rc.data_pointer_entries, rc.recompile = code_cover, data_pointer_entries, recompile


def lo_ultimo_que_dijo(texto: str) -> str:
    """De lo que una herramienta escribió en sus errores, la línea que más dice para el jugador: la última con «error»
    (la de un compilador: «archivo.c:12:3: error: ...»), o si no, la última que no esté vacía; cortada a 300 letras."""
    lineas = [l.strip() for l in texto.splitlines() if l.strip()]
    diagnosticos = [l for l in lineas if re.search(r"\berror:", l, re.I)]
    con_error = [l for l in lineas if "error" in l.lower() and not re.match(r"^\d+ errors? generated\.?$", l)]
    elegida = (diagnosticos or con_error or lineas or [""])[-1]
    return elegida if len(elegida) <= 300 else elegida[:299] + "…"


# ---- la librería a la carpeta del juego

def instalar(libreria: str, destino: str) -> str:
    """La librería y su .id, cada uno escrito al lado de su sitio y renombrado: un corte deja el par viejo o el nuevo,
    nunca medio."""
    pares = [(libreria, os.path.join(destino, LIBRERIA)),
             (build_game.id_path(libreria), os.path.join(destino, build_game.id_path(LIBRERIA)))]
    for de, a in pares:
        parte = a + ".parte"
        shutil.copyfile(de, parte)
        with open(parte, "rb+") as f:
            os.fsync(f.fileno())
        os.replace(parte, a)
    return pares[0][1]


def ocupa(carpeta: str) -> int:
    return sum(os.path.getsize(os.path.join(d, n)) for d, _, ns in os.walk(carpeta) for n in ns)


def principal(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--actualizacion", required=True, help="el .cia descifrado de la actualización")
    ap.add_argument("--juego", help="el .3ds/.cci descifrado del juego: sus sombreadores de geometría van a la librería")
    ap.add_argument("--mods", help="la carpeta mods/ del juego: sus mods de código van dentro (build_game.py --game-mods)")
    ap.add_argument("--trabajo", required=True, help="la carpeta de trabajo (se conserva para seguir donde se quedó)")
    ap.add_argument("--destino", required=True, help="la carpeta del juego, donde van la librería y su .id")
    ap.add_argument("--cc", required=True, help="el compilador de C (libzaxzig.so de la app)")
    ap.add_argument("--compiladores", type=int, default=os.cpu_count() or 2)
    ap.add_argument("--id", default="", help="el id que quiere la app: con otro, para antes de lo largo")
    ap.add_argument("--limpiar", action="store_true", help="con la librería en su sitio, borrar la carpeta de trabajo "
                    "(su C, sus objetos y la caché de Zig: ~600 MB; la próxima vez empieza de cero)")
    a = ap.parse_args(argv)

    empezo = time.time()
    etapas = Etapas()
    errores = Cola()
    avisar("proceso", os.getpid())
    mi_id = build_game.code_library_id(True, False)
    avisar("id", mi_id)
    if a.id and a.id != mi_id:
        avisar("fallo", "herramientas", f"estas herramientas hacen librerías con el id {mi_id}; la app quiere {a.id}")
        return 1
    try:
        os.makedirs(a.trabajo, exist_ok=True)
        salida = os.path.join(a.trabajo, "game")
        recomp = os.path.join(salida, "recomp")
        libre, ya = shutil.disk_usage(a.trabajo).free, ocupa(a.trabajo)
        if libre + ya < ESPACIO:
            avisar("fallo", "espacio", f"faltan {(ESPACIO - ya - libre) >> 20} MB libres")
            return 1
        cortados = quitar_objetos_cortados(os.path.join(recomp, "obj"))
        if cortados:
            print(f"{cortados} objetos que una vez anterior dejó a medias: se hacen de nuevo")
        if not os.access(a.destino, os.W_OK):
            avisar("fallo", "destino", f"no se puede escribir en {a.destino}")
            return 1

        # lo de antes de compilar: se conserva si salió de los mismos archivos y las mismas herramientas
        lineas = [f"herramientas {mi_id} {huella_herramientas()}", "python " + " ".join(sys.version.split()),
                  f"actualizacion {a.actualizacion} {huella_archivo(a.actualizacion)}",
                  f"juego {a.juego} {huella_archivo(a.juego) if a.juego and os.path.isfile(a.juego) else 'ninguno'}",
                  f"mods {a.mods} {huella_mods(a.mods)}"]
        entro = hashlib.sha256("\n".join(lineas).encode("utf-8", "surrogateescape")).hexdigest()
        antes_entro, antes_salio = leer_entradas(a.trabajo)
        sirve = antes_entro == entro and antes_salio != "nada" and antes_salio == lo_que_salio(salida)
        if sirve:
            print(f"lo mismo que la vez anterior ({time.time() - empezo:.1f} s en comprobarlo): su traducción sirve, a compilar")
        else:
            quitar(os.path.join(a.trabajo, ENTRADAS))
            if antes_entro:
                print("la traducción de la vez anterior no es de estos archivos (o su C ya no está): se traduce otra vez")

        orden = ["--dump", a.actualizacion, "--native", "--android", "--cc", a.cc, "--out", salida, "-j", str(a.compiladores)]
        if a.juego:
            orden += ["--romfs", a.juego]
        if a.mods:
            orden += ["--game-mods", a.mods]
            print(f"mods de código de {a.mods}")
        else:
            orden += ["--no-mods"]
        etapas.poner("leer")
        if sirve:
            orden += ["--compile-only"]
        else:
            ahorrar_memoria()
            contar_traduccion(etapas)
        avance = AvanceDeCompilar(recomp)

        def al_cambiar(etapa, detalle):
            if etapa != "compilar" or avance.is_alive():
                return
            if not sirve:  # (lo de antes de compilar ya acabó: lo que entró y el C que dejó)
                guardar_entradas(a.trabajo, entro, lo_que_salio(salida), lineas)
            print(f"compilando desde {time.time() - empezo:.1f} s tras empezar")
            avance.start()
        etapas.al_cambiar = al_cambiar
        antes = sys.stdout, sys.stderr
        sys.stdout, sys.stderr = etapas, errores
        try:
            try:
                build_game.main(orden)
            except SystemExit as e:
                # La caché de Zig con un objeto que ya no tiene pero que su registro todavía nombra: compilar el mismo C
                # falla con «cannot open .../zig-cache/o/.../X.o» (tras muchos cortes por calor). La caché solo ahorra
                # compilar dos veces lo mismo: vaciada, la compilación sigue una vez más
                cache = os.path.join(a.trabajo, "zig-cache")
                if e.code in (0, None) or etapas.etapa != "compilar" or "zig-cache" not in errores.texto or not os.path.isdir(cache):
                    raise
                print("la caché de Zig nombra un archivo que ya no tiene: vaciada, la compilación sigue")
                shutil.rmtree(cache, ignore_errors=True)
                build_game.main(orden if "--compile-only" in orden else orden + ["--compile-only"])
        finally:
            avance.parar.set()
            sys.stdout, sys.stderr = antes
        libreria = os.path.join(recomp, "android", SALIDA)
        etapas.poner("instalar")
        puesta = instalar(libreria, a.destino)
        if a.limpiar:
            shutil.rmtree(a.trabajo, ignore_errors=True)
        avisar("listo", puesta)
        return 0
    except SystemExit as e:
        if e.code in (0, None):
            return 0
        texto = str(e.code) if not isinstance(e.code, int) else lo_ultimo_que_dijo(errores.texto) or f"paró con el código {e.code}"
        avisar("fallo", etapas.etapa, " ".join(texto.split()))
        return 1
    except OSError as e:
        traceback.print_exc()
        avisar("fallo", "espacio" if e.errno == errno.ENOSPC else etapas.etapa, " ".join(str(e).split()))
        return 1
    except MemoryError:
        avisar("fallo", "memoria", etapas.etapa)
        return 1
    except Exception as e:  # noqa: BLE001 (cualquier otro fallo: la app lo muestra, el registro tiene el traceback)
        traceback.print_exc()
        avisar("fallo", etapas.etapa, f"{type(e).__name__}: {' '.join(str(e).split())}")
        return 1


if __name__ == "__main__":
    t = time.time()
    codigo = principal()
    print(f"({time.time() - t:.0f} s)")
    sys.exit(codigo)
