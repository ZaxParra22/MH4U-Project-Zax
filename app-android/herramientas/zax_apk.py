#!/usr/bin/env python3
"""MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): el APK, armado desde nuestras piezas (no desde un APK anterior).

    python3 zax_apk.py <salida sin firmar> --version 0.4.74-alpha --codigo 87 [--depurable] \
        --manifiesto base-apk/AndroidManifest.xml --icono base-apk/res/drawable/zax_app.png --dex classes.dex \
        --libs <carpeta con los .so> --assets <carpeta assets> [--asset ruta/en/assets=archivo ...]

Pone en el ZIP, en este orden: AndroidManifest.xml (de nuestro texto, herramientas/zax_axml.py), classes.dex,
resources.arsc (herramientas/zax_arsc.py: el icono y el nombre), res/drawable/zax_app.png, lib/arm64-v8a/*.so y
assets/. Sin comprimir y alineado a 4 bytes lo que ya va comprimido (PNG, WebP, ZIP...) y resources.arsc (Android lo
pide así desde la API 30); lo demás, deflate. Fechas fijas: el mismo contenido da el mismo APK. La firma va después
(apksigner, armar_074.sh).
"""
import argparse
import os
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import zax_arsc  # noqa: E402
import zax_axml  # noqa: E402

FECHA = (2026, 1, 1, 0, 0, 0)
SIN_COMPRIMIR = (".png", ".webp", ".jpg", ".jpeg", ".zip", ".ogg", ".mp3", ".ktx2", ".arsc")
LIBS = ("libmain.so", "libSDL3.so", "libzaxpy.so", "libzaxzig.so", "libhook_impl.so", "libmain_hook.so",
        "libfile_redirect_hook.so", "libgsl_alloc_hook.so")


def paquete_del(manifiesto):
    """(0.5.0, Zax: «nueva dirección») El paquete de la app, el del manifiesto: la tabla de recursos lleva el mismo (una
    búsqueda por nombre, getIdentifier, lo pide con getPackageName())."""
    import re
    m = re.search(r'\bpackage="([a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+)"', manifiesto)
    if not m:
        raise SystemExit("el manifiesto no dice su paquete")
    return m.group(1)


def principal():
    ap = argparse.ArgumentParser()
    ap.add_argument("salida")
    ap.add_argument("--version", required=True)
    ap.add_argument("--codigo", type=int, required=True)
    ap.add_argument("--depurable", action="store_true")
    ap.add_argument("--manifiesto", required=True)
    ap.add_argument("--icono", required=True)
    ap.add_argument("--dex", required=True)
    ap.add_argument("--libs", required=True)
    ap.add_argument("--assets", required=True)
    ap.add_argument("--asset", action="append", default=[], help="ruta/en/assets=archivo (encima de --assets)")
    a = ap.parse_args()

    plantilla = open(a.manifiesto, encoding="utf-8").read()
    for marca, valor in (("@VERSION_CODE@", str(a.codigo)), ("@VERSION_NAME@", a.version),
                         ("@DEPURABLE@", "true" if a.depurable else "false")):
        if marca not in plantilla:
            raise SystemExit("el manifiesto no tiene " + marca)
        plantilla = plantilla.replace(marca, valor)
    piezas = [("AndroidManifest.xml", zax_axml.hacer(plantilla)),
              ("classes.dex", open(a.dex, "rb").read()),
              ("resources.arsc", zax_arsc.tabla(paquete_del(plantilla), "MH4U-Project Zax")),
              ("res/drawable/zax_app.png", open(a.icono, "rb").read())]
    for n in LIBS:
        ruta = os.path.join(a.libs, n)
        if not os.path.isfile(ruta):
            raise SystemExit("falta " + ruta)
        piezas.append(("lib/arm64-v8a/" + n, open(ruta, "rb").read()))
    assets = {}
    for raiz, carpetas, nombres in os.walk(a.assets):
        carpetas.sort()
        for n in sorted(nombres):
            ruta = os.path.join(raiz, n)
            assets["assets/" + os.path.relpath(ruta, a.assets).replace(os.sep, "/")] = ruta
    for par in a.asset:
        destino, ruta = par.split("=", 1)
        assets["assets/" + destino] = ruta
    for n in sorted(assets):
        piezas.append((n, open(assets[n], "rb").read()))

    with open(a.salida, "wb") as f, zipfile.ZipFile(f, "w") as z:
        for nombre, datos in piezas:
            zi = zipfile.ZipInfo(nombre, date_time=FECHA)
            zi.external_attr = 0o644 << 16
            if nombre.lower().endswith(SIN_COMPRIMIR):
                zi.compress_type = zipfile.ZIP_STORED
                # (el relleno en el campo extra deja los datos alineados a 4 bytes, como zipalign)
                aqui = f.tell() + 30 + len(nombre.encode("utf-8"))
                zi.extra = b"\0" * ((-aqui) % 4)
                z.writestr(zi, datos)
            else:
                zi.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(zi, datos, compresslevel=9)
    print(len(piezas), "archivos en", a.salida)


if __name__ == "__main__":
    principal()
