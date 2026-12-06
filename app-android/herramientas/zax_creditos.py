#!/usr/bin/env python3
"""MH4U-Project Zax (0.5.0): assets/creditos.html, la página «Créditos y licencias», hecha desde assets/licenses.

Arriba, la versión y un párrafo de qué es de quién; después, los créditos completos (ZAX-CREDITS.txt) y cada licencia una
sola vez, por orden alfabético. Hasta 0.4.75 la página se editaba a mano: traía el texto de la edición de PC y tres
secciones repetidas.

    python3 zax_creditos.py <assets> <versión de la app> <versión del motor>
"""
import html
import os
import sys

ENTRADA = """<p><strong>MH4U-Project Zax {app} · Motor Zax {motor}</strong></p><p>La app y su Motor Zax son de Zax. El motor \
corre el juego sobre el runtime nativo y el recompilador estático de MH4UltimateDC (CompaLarios18 y colaboradores), que \
traen partes de Azahar y Citra. Lo que el motor necesita y MH4UltimateDC aún no tiene (las pantallas desde el renderer, \
la RomFS de tus archivos) es de Zax. Versión modificada, no oficial.</p>"""
CREDITOS = "ZAX-CREDITS.txt"


def seccion(titulo, texto):
    return "<details><summary>" + html.escape(titulo) + "</summary><pre>" + html.escape(texto) + "</pre></details>"


def pagina(assets, app, motor):
    actual = open(os.path.join(assets, "creditos.html"), encoding="utf-8").read()
    cabeza = actual[:actual.index("<h2 data-nombre-proyecto>")] + "<h2 data-nombre-proyecto></h2>"
    cola = actual[actual.rindex("</details>") + len("</details>"):]
    lic = os.path.join(assets, "licenses")
    leer = lambda n: open(os.path.join(lic, n), encoding="utf-8").read()
    nombres = sorted((n for n in os.listdir(lic) if n.endswith(".txt") and n != CREDITOS), key=str.lower)
    partes = [cabeza, ENTRADA.format(app=app, motor=motor), seccion("Créditos completos de MH4U-Project Zax", leer(CREDITOS))]
    partes += [seccion(n, leer(n)) for n in nombres]
    return "".join(partes) + cola


if __name__ == "__main__":
    assets, app, motor = sys.argv[1:4]
    texto = pagina(assets, app, motor)
    open(os.path.join(assets, "creditos.html"), "w", encoding="utf-8").write(texto)
    print("creditos.html:", texto.count("<details>"), "secciones,", len(texto.encode()), "bytes")
